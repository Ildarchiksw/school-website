package com.ildar.schoolwidget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;

import com.googlecode.tesseract.android.ResultIterator;
import com.googlecode.tesseract.android.TessBaseAPI;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Офлайн-распознавание фото расписания (таблица: строки — уроки, столбцы — классы).
 * 1) находим заголовки классов и столбец «Время»;
 * 2) по линиям таблицы делим нужный столбец на ячейки;
 * 3) каждую ячейку читаем отдельно несколько раз и голосуем;
 * 4) день недели читаем из вертикальной надписи слева.
 */
public class ScheduleOcr {

    public interface Progress {
        void on(String message);
    }

    public static class Result {
        public int day;                       // 0 — не понял
        public List<Lesson> lessons = new ArrayList<>();
        public String error;                  // не null — распознать не удалось
    }

    /** Картинка в оттенках серого. */
    static class Gray {
        final int w, h;
        final int[] p;

        Gray(int w, int h) {
            this.w = w;
            this.h = h;
            p = new int[w * h];
        }

        int at(int x, int y) {
            return p[y * w + x];
        }

        static Gray of(Bitmap b) {
            Gray g = new Gray(b.getWidth(), b.getHeight());
            int[] px = new int[g.w * g.h];
            b.getPixels(px, 0, g.w, 0, 0, g.w, g.h);
            for (int i = 0; i < px.length; i++) {
                int c = px[i];
                g.p[i] = (((c >> 16) & 255) * 299 + ((c >> 8) & 255) * 587 + (c & 255) * 114) / 1000;
            }
            return g;
        }

        Bitmap bitmap() {
            int[] px = new int[w * h];
            for (int i = 0; i < px.length; i++) {
                int v = p[i];
                px[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        }

        Gray crop(int x0, int y0, int x1, int y1) {
            x0 = clamp(x0, 0, w - 1);
            x1 = clamp(x1, x0 + 1, w);
            y0 = clamp(y0, 0, h - 1);
            y1 = clamp(y1, y0 + 1, h);
            Gray g = new Gray(x1 - x0, y1 - y0);
            for (int y = 0; y < g.h; y++) System.arraycopy(p, (y0 + y) * w + x0, g.p, y * g.w, g.w);
            return g;
        }

        Gray scale(int up) {
            Bitmap b = bitmap();
            Bitmap s = Bitmap.createScaledBitmap(b, w * up, h * up, true);
            Gray g = of(s);
            b.recycle();
            s.recycle();
            return g;
        }

        Gray blur() {
            Gray g = new Gray(w, h);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int s = 0, n = 0;
                    for (int dy = -1; dy <= 1; dy++) {
                        int yy = y + dy;
                        if (yy < 0 || yy >= h) continue;
                        for (int dx = -1; dx <= 1; dx++) {
                            int xx = x + dx;
                            if (xx < 0 || xx >= w) continue;
                            s += p[yy * w + xx];
                            n++;
                        }
                    }
                    g.p[y * w + x] = s / n;
                }
            }
            return g;
        }

        int percentile(double q) {
            int[] hist = new int[256];
            for (int v : p) hist[v]++;
            long need = Math.round(q * p.length), acc = 0;
            for (int i = 0; i < 256; i++) {
                acc += hist[i];
                if (acc >= need) return i;
            }
            return 255;
        }

        Gray autocontrast() {
            int lo = percentile(0.02), hi = percentile(0.98);
            Gray g = new Gray(w, h);
            double k = 255.0 / Math.max(1, hi - lo);
            for (int i = 0; i < p.length; i++) g.p[i] = clamp((int) ((p[i] - lo) * k), 0, 255);
            return g;
        }

        Gray binarize() {
            int thr = (int) (percentile(0.5) * 0.75);
            Gray g = new Gray(w, h);
            for (int i = 0; i < p.length; i++) g.p[i] = p[i] > thr ? 255 : 0;
            return g;
        }
    }

    static class Word {
        final String text;
        final Rect r;

        Word(String t, Rect r) {
            text = t;
            this.r = r;
        }

        float cx() {
            return (r.left + r.right) / 2f;
        }

        float cy() {
            return (r.top + r.bottom) / 2f;
        }
    }

    private final Context ctx;
    private final String className;
    private final int group;
    private final List<int[]> bells;
    private final Progress progress;

    public ScheduleOcr(Context ctx, String className, int group, List<int[]> bells, Progress progress) {
        this.ctx = ctx.getApplicationContext();
        this.className = className;
        this.group = group;
        this.bells = bells;
        this.progress = progress;
    }

    // ---------- Языковые файлы ----------

    private String dataPath() throws Exception {
        File dir = new File(ctx.getFilesDir(), "tessdata");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("нет места на телефоне");
        for (String lang : new String[]{"rus", "eng"}) {
            String name = lang + ".traineddata";
            File f = new File(dir, name);
            long assetSize;
            try (android.content.res.AssetFileDescriptor fd = ctx.getAssets().openFd("tessdata/" + name)) {
                assetSize = fd.getLength();
            } catch (Exception e) {
                assetSize = -1;
            }
            if (f.exists() && (assetSize < 0 || f.length() == assetSize)) continue;
            try (InputStream in = ctx.getAssets().open("tessdata/" + name);
                 OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
        return ctx.getFilesDir().getAbsolutePath();
    }

    private TessBaseAPI open(String path, String lang) throws Exception {
        TessBaseAPI api = new TessBaseAPI();
        if (!api.init(path, lang)) {
            api.recycle();
            throw new Exception("не удалось запустить распознавание");
        }
        return api;
    }

    private static List<Word> words(TessBaseAPI api, Bitmap b, int psm) {
        api.setPageSegMode(psm);
        api.setImage(b);
        api.getUTF8Text();
        List<Word> res = new ArrayList<>();
        ResultIterator it = api.getResultIterator();
        if (it == null) return res;
        int level = TessBaseAPI.PageIteratorLevel.RIL_WORD;
        it.begin();
        do {
            String t = it.getUTF8Text(level);
            Rect r = it.getBoundingRect(level);
            if (t != null && !t.trim().isEmpty() && r != null) res.add(new Word(t.trim(), r));
        } while (it.next(level));
        it.delete();
        api.clear();
        return res;
    }

    private static String text(TessBaseAPI api, Bitmap b, int psm) {
        api.setPageSegMode(psm);
        api.setImage(b);
        String t = api.getUTF8Text();
        api.clear();
        return t == null ? "" : t;
    }

    // ---------- Главное ----------

    public Result run(Bitmap photo) {
        Result res = new Result();
        TessBaseAPI full = null, rus = null, eng = null;
        try {
            progress.on("Готовлю распознавание…");
            String path = dataPath();

            Bitmap work = photo;
            int max = Math.max(photo.getWidth(), photo.getHeight());
            if (max > 2200) {
                float k = 2000f / max;
                work = Bitmap.createScaledBitmap(photo, Math.round(photo.getWidth() * k),
                        Math.round(photo.getHeight() * k), true);
            }
            Gray g = Gray.of(work);

            // 1. Заголовки классов и столбец «Время».
            progress.on("Ищу столбец " + className + "…");
            full = open(path, "rus+eng");
            List<Word> all = words(full, work, TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
            full.recycle();
            full = null;

            String target = TextMatch.norm(className, true);
            String grade = target.replaceAll("[^0-9]", "");
            List<Word> heads = new ArrayList<>();
            for (Word w : all) {
                String n = TextMatch.norm(w.text, true);
                if (n.matches("\\d{1,2}[а-я]") && n.replaceAll("[^0-9]", "").equals(grade)) heads.add(w);
            }
            if (heads.isEmpty()) {
                res.error = "Не нашёл на фото заголовки классов. Сфотографируй таблицу целиком и ровнее.";
                return res;
            }
            List<Float> ys = new ArrayList<>();
            for (Word w : heads) ys.add((float) w.r.top);
            Collections.sort(ys);
            float hy = ys.get(ys.size() / 2);
            List<Word> row = new ArrayList<>();
            for (Word w : heads) if (Math.abs(w.r.top - hy) < 40) row.add(w);
            Collections.sort(row, (a, b) -> Float.compare(a.cx(), b.cx()));
            int idx = -1;
            StringBuilder found = new StringBuilder();
            for (int i = 0; i < row.size(); i++) {
                String n = TextMatch.norm(row.get(i).text, true);
                if (found.length() > 0) found.append(", ");
                found.append(n);
                if (n.equals(target)) idx = i;
            }
            if (idx < 0) {
                res.error = "Не нашёл столбец «" + className + "». На фото есть: " + found
                        + ". Проверь класс в настройках.";
                return res;
            }
            float step = row.size() > 1
                    ? (row.get(row.size() - 1).cx() - row.get(0).cx()) / (row.size() - 1)
                    : g.w / 4f;
            float cx = row.get(idx).cx();
            int left = (int) (idx > 0 ? (row.get(idx - 1).cx() + cx) / 2 : cx - step / 2);
            int right = (int) (idx < row.size() - 1 ? (row.get(idx + 1).cx() + cx) / 2 : cx + step / 2);
            left = clamp(left, 0, g.w - 20);
            right = clamp(right, left + 20, g.w);
            int headerBottom = (int) hy + 10;

            Float tcx = null;
            List<Float> timeXs = new ArrayList<>();
            for (Word w : all) {
                if (TextMatch.norm(w.text, false).equals("время")) tcx = w.cx();
                if (w.text.matches(".*\\d{1,2}[:.\\-]\\d{2}.*") && w.cx() < left) timeXs.add(w.cx());
            }
            if (tcx == null && !timeXs.isEmpty()) {
                Collections.sort(timeXs);
                tcx = timeXs.get(timeXs.size() / 2);
            }

            // 2. Линии таблицы в нужном столбце → строки.
            List<int[]> rows = findRows(g, left, right, headerBottom);
            if (rows.isEmpty()) {
                res.error = "Не вижу линий таблицы. Попробуй фото почётче и без бликов.";
                return res;
            }

            rus = open(path, "rus");
            eng = open(path, "eng");

            // 3. Ячейки.
            for (int i = 0; i < rows.size(); i++) {
                progress.on("Читаю урок " + (i + 1) + " из " + rows.size() + "…");
                int a = rows.get(i)[0], b = rows.get(i)[1];
                Lesson l = readCell(g, rus, eng, left, right, a, b);
                int[] t = tcx == null ? null : readTime(g, eng, tcx, step, left, a, b);
                if (t != null) {
                    l.start = t[0];
                    l.end = t[1];
                } else {
                    l.start = -1;
                    l.end = -1;
                    l.unsureTime = true;
                }
                if (l.subject.isEmpty() && l.room.isEmpty()) continue; // пустая ячейка
                res.lessons.add(l);
            }
            fillMissingTimes(res.lessons);

            // 4. День недели.
            progress.on("Определяю день недели…");
            if (tcx != null && !rows.isEmpty()) {
                res.day = readDay(g, rus, (int) (tcx - 0.45f * step), rows.get(0)[0],
                        rows.get(rows.size() - 1)[1]);
            }
            Storage.sort(res.lessons);
            if (res.lessons.isEmpty()) {
                res.error = "Столбец " + className + " нашёл, но уроков в нём прочитать не смог. "
                        + "Попробуй фото почётче.";
            }
            if (work != photo) work.recycle();
            return res;
        } catch (Throwable t) {
            res.error = "Ошибка распознавания: " + t.getMessage();
            return res;
        } finally {
            if (full != null) full.recycle();
            if (rus != null) rus.recycle();
            if (eng != null) eng.recycle();
        }
    }

    // ---------- Линии ----------

    static List<int[]> findRows(Gray g, int left, int right, int fromY) {
        int xa = left + 10, xb = right - 10;
        if (xb - xa < 20) {
            xa = left;
            xb = right;
        }
        Gray band = g.crop(xa, 0, xb, g.h);
        int bg = band.percentile(0.5);
        List<int[]> groups = new ArrayList<>();
        for (int y = Math.max(0, fromY); y < g.h; y++) {
            int dark = 0;
            for (int x = xa; x < xb; x++) if (g.at(x, y) < bg - 45) dark++;
            if (dark > 0.6 * (xb - xa)) {
                if (!groups.isEmpty() && y - groups.get(groups.size() - 1)[1] <= 2) {
                    groups.get(groups.size() - 1)[1] = y;
                } else {
                    groups.add(new int[]{y, y});
                }
            }
        }
        List<Integer> lines = new ArrayList<>();
        for (int[] gr : groups) if (gr[1] - gr[0] <= 8) lines.add((gr[0] + gr[1]) / 2);

        List<int[]> rows = new ArrayList<>();
        if (lines.size() < 2) return rows;
        List<Integer> gaps = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) gaps.add(lines.get(i) - lines.get(i - 1));
        List<Integer> sorted = new ArrayList<>(gaps);
        Collections.sort(sorted);
        int med = sorted.get(sorted.size() / 2);

        int top = lines.get(0);
        for (int i = 1; i < lines.size(); i++) {
            int gap = lines.get(i) - top;
            if (gap < med * 0.5) continue;           // двойная линия — пропускаем
            if (gap > med * 1.6) break;              // таблица кончилась
            rows.add(new int[]{top, lines.get(i)});
            top = lines.get(i);
        }
        return rows;
    }

    // ---------- Ячейка ----------

    private static final Pattern ROOM = Pattern.compile("(?<![\\d(\\[])(\\d{3})(?!\\d)");

    private Lesson readCell(Gray g, TessBaseAPI rus, TessBaseAPI eng, int left, int right, int a, int b) {
        Gray cell = g.crop(left + 6, a + 4, right - 6, b - 3);
        Map<String, Integer> roomVotes = new HashMap<>();
        Map<String, Float> roomX = new HashMap<>();
        Map<String, Integer> subjVotes = new HashMap<>();
        String rawText = "";

        int[][] variants = {{2, 1}, {3, 1}, {3, 0}};
        for (int vi = 0; vi < variants.length; vi++) {
            int up = variants[vi][0];
            boolean blur = variants[vi][1] == 1;
            if (vi == 2) {
                // третий проход — только если кабинет спорный
                int best = 0, ties = 0;
                for (int v : roomVotes.values()) {
                    if (v > best) {
                        best = v;
                        ties = 1;
                    } else if (v == best) ties++;
                }
                if (!(best == 1 && ties > 1)) break;
            }
            Gray p = cell.scale(up);
            if (blur) p = p.blur();
            p = p.autocontrast().binarize();
            Bitmap bmp = p.bitmap();

            eng.setVariable("tessedit_char_whitelist", "0123456789()[]/");
            for (Word w : words(eng, bmp, TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)) {
                if (w.cy() / p.h < 0.4f) continue;   // кабинет внизу ячейки
                Matcher m = ROOM.matcher(w.text);
                while (m.find()) {
                    String r = m.group(1);
                    roomVotes.put(r, roomVotes.getOrDefault(r, 0) + 1);
                    roomX.put(r, w.r.left / (float) p.w);
                }
            }
            if (up == 3 && blur) {
                String t6 = text(rus, bmp, TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK);
                String t11 = text(rus, bmp, TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
                rawText = t6;
                for (String t : new String[]{t6, t11}) {
                    String s = TextMatch.subject(t);
                    if (s != null) subjVotes.put(s, subjVotes.getOrDefault(s, 0) + 1);
                }
                if (isGym(t6)) roomVotes.put("Спортзал", 5);
            }
            bmp.recycle();
        }

        String subject = "";
        int sv = 0;
        for (Map.Entry<String, Integer> e : subjVotes.entrySet()) {
            if (e.getValue() > sv) {
                sv = e.getValue();
                subject = e.getKey();
            }
        }

        int best = 0;
        for (int v : roomVotes.values()) best = Math.max(best, v);
        List<String> rooms = new ArrayList<>();
        for (Map.Entry<String, Integer> e : roomVotes.entrySet()) if (e.getValue() == best) rooms.add(e.getKey());
        Collections.sort(rooms, (x, y) -> Float.compare(
                roomX.getOrDefault(x, 0f), roomX.getOrDefault(y, 0f)));

        String room;
        boolean unsureRoom = false;
        if (rooms.isEmpty()) {
            room = "";
            unsureRoom = !subject.isEmpty() || !rawText.trim().isEmpty();
        } else if (rooms.size() == 1) {
            room = rooms.get(0);
            unsureRoom = best < 2 && !room.equals("Спортзал");
        } else if (rooms.size() == 2) {
            room = rooms.get(Math.min(group, 2) - 1);   // ячейка поделена на группы
        } else {
            room = String.join(" / ", rooms);
            unsureRoom = true;
        }

        Lesson l = new Lesson(0, 0, subject, room);
        l.unsureSubject = subject.isEmpty();
        l.unsureRoom = unsureRoom;
        l.hint = rawText.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        if (subject.isEmpty() && room.isEmpty()) {
            // проверим, не пустая ли ячейка вообще
            String letters = TextMatch.norm(rawText, false);
            if (letters.length() >= 4) l.subject = "?";
        }
        return l;
    }

    /** «Спортзал», «с/з», отдельное слово «зал» (но не «Мазалова»). */
    static boolean isGym(String text) {
        String low = text.toLowerCase(Locale.ROOT);
        if (low.contains("спорт") || low.contains("с/з")) return true;
        for (String w : low.split("[^а-яё]+")) if (w.equals("зал")) return true;
        return false;
    }

    // ---------- Время ----------

    private static final Pattern TIME = Pattern.compile("(\\d{1,2})\\s*[:.\\-]\\s*(\\d{2})");

    private int[] readTime(Gray g, TessBaseAPI eng, float tcx, float step, int left, int a, int b) {
        int x0 = (int) (tcx - step * 0.35f);
        int x1 = Math.min((int) (tcx + step * 0.35f), left - 2);
        if (x1 - x0 < 20) return null;
        Gray p = g.crop(x0, a + 3, x1, b - 3).scale(3).blur();
        Bitmap bmp = p.bitmap();
        eng.setVariable("tessedit_char_whitelist", "0123456789:.-");
        String t = text(eng, bmp, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE);
        bmp.recycle();
        List<Integer> times = new ArrayList<>();
        Matcher m = TIME.matcher(t);
        while (m.find()) {
            int h = Integer.parseInt(m.group(1)), mi = Integer.parseInt(m.group(2));
            if (h >= 6 && h <= 20 && mi < 60) times.add(h * 60 + mi);
        }
        if (times.size() < 2) {
            String d = t.replaceAll("[^0-9]", "");
            if (d.length() >= 8) {
                times.clear();
                times.add(Integer.parseInt(d.substring(0, 2)) * 60 + Integer.parseInt(d.substring(2, 4)));
                times.add(Integer.parseInt(d.substring(4, 6)) * 60 + Integer.parseInt(d.substring(6, 8)));
            }
        }
        if (times.size() < 2) return null;
        int s = times.get(0), e = times.get(1);
        if (e <= s || e - s > 120) return null;
        return new int[]{s, e};
    }

    /** Время, которое не прочиталось, берём из запомненных звонков между соседними уроками. */
    private void fillMissingTimes(List<Lesson> list) {
        for (int i = 0; i < list.size(); i++) {
            Lesson l = list.get(i);
            if (l.start >= 0) continue;
            int after = -1, before = 24 * 60;
            for (int j = i - 1; j >= 0; j--) if (list.get(j).start >= 0) {
                after = list.get(j).end;
                break;
            }
            for (int j = i + 1; j < list.size(); j++) if (list.get(j).start >= 0) {
                before = list.get(j).start;
                break;
            }
            for (int[] bell : bells) {
                if (bell[0] >= after && bell[1] <= before) {
                    l.start = bell[0];
                    l.end = bell[1];
                    break;
                }
            }
            if (l.start < 0) {
                l.start = after >= 0 ? after + 10 : 8 * 60;
                l.end = l.start + 40;
            }
        }
    }

    // ---------- День недели (буквы столбиком: П я т н и ц а) ----------

    private int readDay(Gray g, TessBaseAPI rus, int xRight, int y0, int y1) {
        if (xRight < 30 || y1 - y0 < 30) return 0;
        Gray strip = g.crop(0, y0, xRight, y1);
        int bg = strip.percentile(0.5);
        int W = strip.w, H = strip.h;
        boolean[] dk = new boolean[W * H];
        for (int i = 0; i < dk.length; i++) dk[i] = strip.p[i] < bg - 60;

        int rowH = Math.max(20, (y1 - y0) / 7);
        int minH = Math.max(6, rowH / 10), maxH = (int) (rowH * 0.8);
        int[] label = new int[W * H];
        int[] queue = new int[W * H];
        List<int[]> comps = new ArrayList<>();   // x0,y0,x1,y1,n
        for (int start = 0; start < dk.length; start++) {
            if (!dk[start] || label[start] != 0) continue;
            int id = comps.size() + 1;
            int qh = 0, qt = 0;
            queue[qt++] = start;
            label[start] = id;
            int mnx = W, mny = H, mxx = 0, mxy = 0, n = 0;
            while (qh < qt) {
                int cur = queue[qh++];
                int cx = cur % W, cy = cur / W;
                n++;
                mnx = Math.min(mnx, cx);
                mxx = Math.max(mxx, cx);
                mny = Math.min(mny, cy);
                mxy = Math.max(mxy, cy);
                int[] nb = {cur - 1, cur + 1, cur - W, cur + W};
                for (int k = 0; k < 4; k++) {
                    int q = nb[k];
                    if (q < 0 || q >= dk.length) continue;
                    if ((k == 0 && cx == 0) || (k == 1 && cx == W - 1)) continue;
                    if (dk[q] && label[q] == 0) {
                        label[q] = id;
                        queue[qt++] = q;
                    }
                }
            }
            comps.add(new int[]{mnx, mny, mxx, mxy, n});
        }
        List<int[]> glyphs = new ArrayList<>();
        for (int[] c : comps) {
            int h = c[3] - c[1], w = c[2] - c[0];
            if (h >= minH && h <= maxH && w >= 4 && w <= maxH && c[4] >= 15) glyphs.add(c);
        }
        Collections.sort(glyphs, (a, b) -> Float.compare((a[0] + a[2]) / 2f, (b[0] + b[2]) / 2f));
        List<List<int[]>> chains = new ArrayList<>();
        float tol = Math.max(12, rowH * 0.26f);
        for (int[] c : glyphs) {
            float ccx = (c[0] + c[2]) / 2f;
            if (!chains.isEmpty()) {
                List<int[]> last = chains.get(chains.size() - 1);
                int[] lc = last.get(last.size() - 1);
                if (Math.abs(ccx - (lc[0] + lc[2]) / 2f) <= tol) {
                    last.add(c);
                    continue;
                }
            }
            List<int[]> ch = new ArrayList<>();
            ch.add(c);
            chains.add(ch);
        }
        List<int[]> chain = null;
        for (List<int[]> ch : chains) if (ch.size() >= 4) {
            chain = ch;
            break;
        }
        if (chain == null) return 0;
        Collections.sort(chain, (a, b) -> Integer.compare(a[1], b[1]));

        // Выкладываем буквы в одну строку и читаем как слово.
        int hmax = 0, totalW = 20;
        for (int[] c : chain) {
            hmax = Math.max(hmax, c[3] - c[1]);
            totalW += c[2] - c[0] + 12;
        }
        Gray canvas = new Gray(totalW, hmax + 20);
        java.util.Arrays.fill(canvas.p, 255);
        int x = 10;
        for (int[] c : chain) {
            int ch = c[3] - c[1];
            int base = ch > hmax * 0.9 ? 10 : 10 + hmax - ch;
            for (int yy = c[1]; yy <= c[3]; yy++) {
                for (int xx = c[0]; xx <= c[2]; xx++) {
                    int v = strip.p[yy * W + xx];
                    int tx = x + xx - c[0], ty = base + yy - c[1];
                    if (tx < canvas.w && ty < canvas.h) canvas.p[ty * canvas.w + tx] = v;
                }
            }
            x += c[2] - c[0] + 12;
        }
        Gray big = canvas.scale(3).autocontrast();
        Bitmap bmp = big.bitmap();
        String t = text(rus, bmp, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE);
        bmp.recycle();
        return TextMatch.day(t);
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
