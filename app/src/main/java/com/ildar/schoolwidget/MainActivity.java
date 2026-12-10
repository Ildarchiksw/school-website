package com.ildar.schoolwidget;

import android.app.Activity;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 10;
    private static final String[] DAY_NAMES = {"", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};
    private static final String[] DAY_TO = {"", "понедельник", "вторник", "среду", "четверг",
            "пятницу", "субботу", "воскресенье"};

    private Storage storage;
    private LinearLayout content, heroBox, reviewBox, dayRow, lessonList;
    private TextView headerSub;
    private FrameLayout overlay;
    private TextView overlayText;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private int selectedDay;
    // Режим проверки после распознавания
    private List<Lesson> review = null;
    private List<Lesson> reviewRaw = null;
    private boolean reviewDayGuessed = false;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            renderHero();
            ui.postDelayed(this, 30_000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.darkWindow(this);
        storage = new Storage(this);
        selectedDay = LocalDate.now().getDayOfWeek().getValue();
        if (selectedDay == 7) selectedDay = 1;
        buildLayout();
        handleShare(getIntent());
    }

    @Override
    protected void onResume() {
        super.onResume();
        headerSub.setText((storage.getClassName() + " · " + storage.getGroup() + " группа").toUpperCase());
        renderAll();
        ui.post(ticker);
        LessonWidget.updateAll(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(ticker);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShare(intent);
    }

    private void handleShare(Intent intent) {
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            intent.setAction(Intent.ACTION_MAIN);
            if (uri != null) recognize(uri);
        }
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    // ---------- Разметка ----------

    private void buildLayout() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = Ui.column(this);
        content.setPadding(dp(20), dp(18), dp(20), dp(40));
        scroll.addView(content);
        root.addView(scroll);

        // Шапка
        LinearLayout header = Ui.row(this);
        LinearLayout titles = Ui.column(this);
        headerSub = Ui.caps(this, "", Ui.ACCENT);
        titles.addView(headerSub);
        titles.addView(Ui.title(this, "Расписание", 34));
        header.addView(titles, Ui.weight(1));
        TextView gear = Ui.text(this, "⚙", 22, Ui.TEXT, Ui.REGULAR);
        gear.setGravity(Gravity.CENTER);
        gear.setBackground(Ui.round(this, Ui.CARD, 24, Ui.CARD_STROKE));
        Ui.pressable(gear, 0x22FFFFFF);
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(gear, Ui.lp(dp(48), dp(48)));
        content.addView(header);

        heroBox = Ui.column(this);
        content.addView(heroBox, Ui.lpTop(this, -1, -2, 20));

        TextView upload = Ui.primary(this, "Загрузить фото расписания");
        upload.setOnClickListener(v -> pickPhoto());
        content.addView(upload, Ui.lpTop(this, -1, -2, 16));
        TextView hint = Ui.text(this, "или в чате: фото → «Поделиться» → «Школьный виджет»", 13, Ui.SUB, Ui.REGULAR);
        hint.setGravity(Gravity.CENTER);
        content.addView(hint, Ui.lpTop(this, -1, -2, 8));

        reviewBox = Ui.column(this);
        content.addView(reviewBox, Ui.lpTop(this, -1, -2, 18));

        dayRow = Ui.row(this);
        content.addView(dayRow, Ui.lpTop(this, -1, -2, 22));

        lessonList = Ui.column(this);
        content.addView(lessonList, Ui.lpTop(this, -1, -2, 6));

        // Затемнение во время распознавания
        overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xD9000000);
        overlay.setClickable(true);
        overlay.setVisibility(View.GONE);
        LinearLayout card = Ui.column(this);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(Ui.round(this, 0xFF101217, 26, Ui.CARD_STROKE));
        card.setPadding(dp(28), dp(28), dp(28), dp(24));
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
        card.addView(pb, Ui.lp(dp(44), dp(44)));
        overlayText = Ui.text(this, "", 15.5f, Ui.TEXT, Ui.MEDIUM);
        overlayText.setGravity(Gravity.CENTER);
        card.addView(overlayText, Ui.lpTop(this, -2, -2, 16));
        TextView offline = Ui.text(this, "Без интернета · на телефоне", 12.5f, Ui.SUB, Ui.REGULAR);
        card.addView(offline, Ui.lpTop(this, -2, -2, 6));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(280), -2, Gravity.CENTER);
        overlay.addView(card, clp);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
    }

    private void renderAll() {
        renderHero();
        renderReview();
        renderDays();
        renderLessons();
    }

    private void renderHero() {
        heroBox.removeAllViews();
        LocalDateTime now = LocalDateTime.now();
        LessonWidget.Now info = LessonWidget.compute(this, now);

        LinearLayout card = Ui.column(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0x2EA9C8FF, 0x0FA9C8FF, 0x08FFFFFF});
        bg.setCornerRadius(dp(26));
        bg.setStroke(dp(1), 0x33A9C8FF);
        card.setBackground(bg);
        card.setPadding(dp(20), dp(18), dp(20), dp(20));

        if (info.main == null) {
            card.addView(Ui.caps(this, "Следующий урок", Ui.ACCENT));
            card.addView(Ui.title(this, "Пока пусто", 24), Ui.lpTop(this, -2, -2, 6));
            card.addView(Ui.text(this, "Загрузи фото расписания — уроки появятся здесь и на виджете.",
                    14.5f, Ui.SUB, Ui.REGULAR), Ui.lpTop(this, -1, -2, 4));
        } else {
            Lesson l = info.main.lesson;
            card.addView(Ui.caps(this, info.isNow ? "Сейчас идёт" : "Следующий урок", Ui.ACCENT));
            TextView subj = Ui.title(this, Emoji.of(l.subject) + "  " + l.subject, 25);
            subj.setSingleLine(true);
            subj.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(subj, Ui.lpTop(this, -1, -2, 6));
            String meta = l.timeRange() + (l.roomText().isEmpty() ? "" : "  ·  " + l.roomText());
            card.addView(Ui.text(this, meta, 15.5f, 0xFFC9CDD6, Ui.MEDIUM), Ui.lpTop(this, -2, -2, 4));
            long mins = Math.max(0, Duration.between(now, info.target).toMinutes() + 1);
            String left = info.isNow ? "До конца " + fmtDur(mins)
                    : info.whenText(now.toLocalDate()) + " · через " + fmtDur(mins);
            TextView when = Ui.text(this, left, 14, Ui.ACCENT, Ui.MEDIUM);
            card.addView(when, Ui.lpTop(this, -2, -2, 10));

            if (!info.rest.isEmpty()) {
                View div = new View(this);
                div.setBackgroundColor(0x1AFFFFFF);
                card.addView(div, Ui.lpTop(this, -1, dp(1), 14));
                card.addView(Ui.caps(this, "Дальше", Ui.SUB), Ui.lpTop(this, -2, -2, 12));
                for (LessonWidget.Slot s : info.rest) {
                    LinearLayout r = Ui.row(this);
                    TextView n = Ui.text(this, Emoji.of(s.lesson.subject) + "  " + s.lesson.subject,
                            15, Ui.TEXT, Ui.MEDIUM);
                    n.setSingleLine(true);
                    n.setEllipsize(TextUtils.TruncateAt.END);
                    r.addView(n, Ui.weight(1));
                    r.addView(Ui.text(this, LessonWidget.slotInfo(s, info.main.date), 13, Ui.SUB, Ui.REGULAR));
                    card.addView(r, Ui.lpTop(this, -1, -2, 8));
                }
            }
        }
        heroBox.addView(card);
    }

    private static String fmtDur(long mins) {
        long h = mins / 60, m = mins % 60;
        if (h == 0) return m + " мин";
        if (h >= 24) {
            long d = h / 24;
            return d + " д " + (h % 24) + " ч";
        }
        return h + " ч " + m + " мин";
    }

    private void renderReview() {
        reviewBox.removeAllViews();
        if (review == null) {
            reviewBox.setVisibility(View.GONE);
            return;
        }
        reviewBox.setVisibility(View.VISIBLE);
        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.round(this, 0x14FFC27A, 24, 0x55FFC27A));
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.addView(Ui.caps(this, "Проверь перед сохранением", Ui.WARN));
        int unsure = 0;
        for (Lesson l : review) if (l.unsure()) unsure++;
        String msg = "Нашёл " + review.size() + " " + lessonsWord(review.size()) + " на " + DAY_TO[selectedDay] + ".";
        if (reviewDayGuessed) msg += " День на фото не прочитался — если не " + DAY_TO[selectedDay] + ", выбери ниже.";
        if (unsure > 0) msg += " Поля с ⚠ проверь — нажми на урок, чтобы исправить.";
        else msg += " Сверь с фото и сохраняй.";
        card.addView(Ui.text(this, msg, 14.5f, Ui.TEXT, Ui.REGULAR), Ui.lpTop(this, -1, -2, 6));

        LinearLayout btns = Ui.row(this);
        TextView save = Ui.primary(this, "Сохранить");
        save.setOnClickListener(v -> saveReview());
        TextView cancel = Ui.ghost(this, "Отмена", Ui.TEXT);
        cancel.setOnClickListener(v -> {
            review = null;
            reviewRaw = null;
            renderAll();
        });
        LinearLayout.LayoutParams p1 = Ui.weight(1);
        LinearLayout.LayoutParams p2 = Ui.weight(0.7f);
        p2.leftMargin = dp(10);
        btns.addView(save, p1);
        btns.addView(cancel, p2);
        card.addView(btns, Ui.lpTop(this, -1, -2, 14));
        reviewBox.addView(card);
    }

    private static String lessonsWord(int n) {
        int a = n % 100, b = n % 10;
        if (a >= 11 && a <= 14) return "уроков";
        if (b == 1) return "урок";
        if (b >= 2 && b <= 4) return "урока";
        return "уроков";
    }

    private void renderDays() {
        dayRow.removeAllViews();
        int today = LocalDate.now().getDayOfWeek().getValue();
        int lastDay = storage.getDay(7).isEmpty() && selectedDay != 7 ? 6 : 7;
        for (int d = 1; d <= lastDay; d++) {
            final int day = d;
            TextView c = Ui.chip(this, DAY_NAMES[d], d == selectedDay);
            if (d == today && d != selectedDay) c.setTextColor(Ui.ACCENT);
            c.setOnClickListener(v -> {
                selectedDay = day;
                if (review != null) {
                    review = storage.applyRules(copyAll(reviewRaw), day);
                    reviewDayGuessed = false;
                }
                renderAll();
            });
            LinearLayout.LayoutParams p = Ui.weight(1);
            if (d > 1) p.leftMargin = dp(6);
            dayRow.addView(c, p);
        }
    }

    private void renderLessons() {
        lessonList.removeAllViews();
        List<Lesson> list = review != null ? review : storage.getDay(selectedDay);
        if (list.isEmpty()) {
            TextView e = Ui.text(this, "На " + DAY_TO[selectedDay] + " уроков нет.", 15, Ui.SUB, Ui.REGULAR);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, dp(26), 0, dp(10));
            lessonList.addView(e, Ui.lp(-1, -2));
        }
        for (int i = 0; i < list.size(); i++) {
            final int index = i;
            lessonList.addView(lessonCard(list.get(i), v -> openEditor(index)), Ui.lpTop(this, -1, -2, 10));
        }
        TextView add = Ui.ghost(this, "+  Добавить урок", Ui.ACCENT);
        add.setOnClickListener(v -> openEditor(-1));
        lessonList.addView(add, Ui.lpTop(this, -1, -2, 12));
    }

    private View lessonCard(Lesson l, View.OnClickListener click) {
        LinearLayout card = Ui.row(this);
        card.setBackground(Ui.glass(this));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        Ui.pressable(card, 0x22FFFFFF);
        card.setOnClickListener(click);

        LinearLayout times = Ui.column(this);
        times.addView(Ui.text(this, Lesson.fmt(l.start), 16, l.unsureTime ? Ui.WARN : Ui.TEXT, Ui.BOLD));
        times.addView(Ui.text(this, Lesson.fmt(l.end), 13.5f, l.unsureTime ? Ui.WARN : Ui.SUB, Ui.REGULAR));
        card.addView(times, Ui.lp(dp(58), -2));

        View bar = new View(this);
        bar.setBackground(Ui.round(this, l.unsure() ? Ui.WARN : Ui.ACCENT, 2, 0));
        LinearLayout.LayoutParams bp = Ui.lp(dp(3), dp(38));
        bp.rightMargin = dp(14);
        card.addView(bar, bp);

        LinearLayout info = Ui.column(this);
        String subj = l.subject.isEmpty() || l.subject.equals("?") ? "⚠ Предмет не прочитан" : Emoji.of(l.subject) + "  " + l.subject;
        TextView s = Ui.text(this, subj, 16.5f, l.unsureSubject ? Ui.WARN : Ui.TEXT, Ui.BOLD);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(s);
        String room = l.roomText().isEmpty() ? "Кабинет не указан" : l.roomText();
        if (l.unsureRoom) room = "⚠ " + room;
        info.addView(Ui.text(this, room, 14, l.unsureRoom ? Ui.WARN : Ui.SUB, Ui.REGULAR), Ui.lpTop(this, -2, -2, 2));
        card.addView(info, Ui.weight(1));

        card.addView(Ui.text(this, "›", 22, 0xFF4A4A50, Ui.REGULAR));
        return card;
    }

    private static List<Lesson> copyAll(List<Lesson> src) {
        List<Lesson> res = new ArrayList<>();
        for (Lesson l : src) res.add(l.copy());
        return res;
    }

    // ---------- Редактор урока ----------

    private void openEditor(int index) {
        final boolean inReview = review != null;
        final List<Lesson> list = inReview ? review : storage.getDay(selectedDay);
        final boolean isNew = index < 0;
        final Lesson l = isNew ? defaultNew(list) : list.get(index).copy();

        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(this);
        box.setBackground(Ui.round(this, 0xFF101217, 28, Ui.CARD_STROKE));
        box.setPadding(dp(22), dp(22), dp(22), dp(18));

        box.addView(Ui.caps(this, isNew ? "Новый урок" : "Урок", Ui.ACCENT));
        EditText subj = Ui.field(this, l.subject.equals("?") ? "" : l.subject, "Предмет, например «Химия»");
        box.addView(subj, Ui.lpTop(this, -1, -2, 12));
        if (!l.hint.isEmpty() && l.unsureSubject) {
            TextView h = Ui.text(this, "На фото: «" + l.hint + "»", 12.5f, Ui.SUB, Ui.REGULAR);
            box.addView(h, Ui.lpTop(this, -1, -2, 6));
        }

        final int[] t = {l.start, l.end};
        LinearLayout timeRow = Ui.row(this);
        TextView startB = Ui.ghost(this, "Начало  " + Lesson.fmt(t[0]), l.unsureTime ? Ui.WARN : Ui.TEXT);
        TextView endB = Ui.ghost(this, "Конец  " + Lesson.fmt(t[1]), l.unsureTime ? Ui.WARN : Ui.TEXT);
        startB.setOnClickListener(v -> new TimePickerDialog(this, android.R.style.Theme_Material_Dialog_Alert,
                (tp, h, m) -> {
                    int dur = t[1] - t[0];
                    t[0] = h * 60 + m;
                    t[1] = t[0] + (dur > 0 ? dur : 40);
                    startB.setText("Начало  " + Lesson.fmt(t[0]));
                    endB.setText("Конец  " + Lesson.fmt(t[1]));
                }, t[0] / 60, t[0] % 60, true).show());
        endB.setOnClickListener(v -> new TimePickerDialog(this, android.R.style.Theme_Material_Dialog_Alert,
                (tp, h, m) -> {
                    t[1] = h * 60 + m;
                    endB.setText("Конец  " + Lesson.fmt(t[1]));
                }, t[1] / 60, t[1] % 60, true).show());
        LinearLayout.LayoutParams sp = Ui.weight(1);
        LinearLayout.LayoutParams ep = Ui.weight(1);
        ep.leftMargin = dp(8);
        timeRow.addView(startB, sp);
        timeRow.addView(endB, ep);
        box.addView(timeRow, Ui.lpTop(this, -1, -2, 10));

        EditText room = Ui.field(this, l.room, "Кабинет, например 322");
        box.addView(room, Ui.lpTop(this, -1, -2, 10));

        LinearLayout btns = Ui.row(this);
        if (!isNew) {
            TextView del = Ui.ghost(this, "Удалить", Ui.DANGER);
            del.setOnClickListener(v -> {
                list.remove(index);
                if (!inReview) commitDay(list);
                d.dismiss();
                renderAll();
            });
            btns.addView(del, Ui.weight(0.8f));
        }
        TextView ok = Ui.primary(this, "Готово");
        ok.setOnClickListener(v -> {
            String s = subj.getText().toString().trim();
            if (s.isEmpty()) {
                Toast.makeText(this, "Впиши предмет", Toast.LENGTH_SHORT).show();
                return;
            }
            Lesson n = new Lesson(t[0], t[1] > t[0] ? t[1] : t[0] + 40,
                    TextMatch.canonical(s), room.getText().toString());
            if (isNew) list.add(n);
            else list.set(index, n);
            Storage.sort(list);
            if (!inReview) commitDay(list);
            d.dismiss();
            renderAll();
        });
        LinearLayout.LayoutParams okp = Ui.weight(1);
        if (!isNew) okp.leftMargin = dp(10);
        btns.addView(ok, okp);
        box.addView(btns, Ui.lpTop(this, -1, -2, 18));

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(getResources().getDisplayMetrics().widthPixels - dp(32), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.getAttributes().y = dp(16);
            w.setDimAmount(0.7f);
        }
        d.show();
    }

    private Lesson defaultNew(List<Lesson> list) {
        if (list.isEmpty()) return new Lesson(8 * 60 + 50, 9 * 60 + 30, "", "");
        Lesson last = list.get(list.size() - 1);
        for (int[] b : storage.getBells()) {
            if (b[0] > last.end) return new Lesson(b[0], b[1], "", "");
        }
        return new Lesson(last.end + 10, last.end + 50, "", "");
    }

    private void commitDay(List<Lesson> list) {
        storage.setDay(selectedDay, list);
        LessonWidget.updateAll(this);
    }

    private void saveReview() {
        if (review == null) return;
        for (Lesson l : review) {
            if (l.subject.isEmpty() || l.subject.equals("?")) {
                Toast.makeText(this, "Впиши предмет там, где ⚠ — или удали этот урок", Toast.LENGTH_LONG).show();
                return;
            }
        }
        storage.setDay(selectedDay, review);
        review = null;
        reviewRaw = null;
        LessonWidget.updateAll(this);
        Toast.makeText(this, "Сохранено на " + DAY_TO[selectedDay] + " ✓", Toast.LENGTH_SHORT).show();
        renderAll();
    }

    // ---------- Фото ----------

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "Фото расписания"), REQ_PICK);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null && data.getData() != null) {
            recognize(data.getData());
        }
    }

    private void recognize(Uri uri) {
        overlayText.setText("Открываю фото…");
        overlay.setVisibility(View.VISIBLE);
        final String cls = storage.getClassName();
        final int group = storage.getGroup();
        final List<int[]> bells = storage.getBells();
        new Thread(() -> {
            ScheduleOcr.Result r;
            try {
                Bitmap bmp = loadBitmap(uri);
                ScheduleOcr ocr = new ScheduleOcr(this, cls, group, bells,
                        msg -> ui.post(() -> overlayText.setText(msg)));
                r = ocr.run(bmp);
                bmp.recycle();
            } catch (Throwable t) {
                r = new ScheduleOcr.Result();
                r.error = "Не получилось открыть фото: " + t.getMessage();
            }
            final ScheduleOcr.Result res = r;
            ui.post(() -> {
                overlay.setVisibility(View.GONE);
                if (res.error != null) {
                    showError(res.error);
                } else {
                    applyResult(res);
                }
            });
        }).start();
    }

    private void applyResult(ScheduleOcr.Result r) {
        int day = r.day;
        reviewDayGuessed = day < 1 || day > 7;
        if (reviewDayGuessed) {
            LocalDateTime now = LocalDateTime.now();
            day = now.getDayOfWeek().getValue();
            if (now.getHour() >= 12) day = day % 7 + 1;    // вечером обычно присылают на завтра
            if (day == 7) day = 1;
        }
        selectedDay = day;
        reviewRaw = copyAll(r.lessons);
        review = storage.applyRules(copyAll(r.lessons), day);
        renderAll();
    }

    private void showError(String msg) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(this);
        box.setBackground(Ui.round(this, 0xFF101217, 28, Ui.CARD_STROKE));
        box.setPadding(dp(22), dp(22), dp(22), dp(18));
        box.addView(Ui.caps(this, "Не получилось", Ui.DANGER));
        box.addView(Ui.text(this, msg, 15.5f, Ui.TEXT, Ui.REGULAR), Ui.lpTop(this, -1, -2, 10));
        box.addView(Ui.text(this, "Советы: фото всей таблицы целиком, без бликов, не под сильным углом.",
                13, Ui.SUB, Ui.REGULAR), Ui.lpTop(this, -1, -2, 10));
        TextView ok = Ui.primary(this, "Понятно");
        ok.setOnClickListener(v -> d.dismiss());
        box.addView(ok, Ui.lpTop(this, -1, -2, 18));
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(getResources().getDisplayMetrics().widthPixels - dp(32), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.7f);
        }
        d.show();
    }

    private Bitmap loadBitmap(Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(is, null, bounds);
        }
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        if (longest <= 0) throw new Exception("это не картинка");
        int sample = 1;
        while (longest / (sample * 2) >= 2000) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap b;
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            b = BitmapFactory.decodeStream(is, null, o);
        }
        if (b == null) throw new Exception("это не картинка");
        return b;
    }

    @Override
    public void onBackPressed() {
        if (review != null) {
            Toast.makeText(this, "Сначала сохрани или отмени распознанное расписание", Toast.LENGTH_SHORT).show();
            return;
        }
        super.onBackPressed();
    }
}
