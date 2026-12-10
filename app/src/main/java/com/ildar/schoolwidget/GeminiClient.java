package com.ildar.schoolwidget;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Распознаёт фото расписания через Gemini API. */
public class GeminiClient {

    /** Модели пробуются по очереди: если одну отключат, сработает следующая. */
    private static final String[] MODELS = {
            "gemini-flash-latest",
            "gemini-3.7-flash",
            "gemini-3.5-flash",
            "gemini-2.5-flash",
    };

    public static class Result {
        public int day;              // 1..7, 0 — не определён
        public List<Lesson> lessons = new ArrayList<>();
    }

    public static class GeminiException extends Exception {
        public GeminiException(String msg) {
            super(msg);
        }
    }

    public static String buildPrompt(String className, String rules) {
        return "На фото — школьное расписание на один день: таблица, где строки — уроки "
                + "(номер и время), а столбцы — классы. Фото может быть снято с экрана под углом.\n"
                + "Найди столбец класса «" + className + "» и перепиши его уроки.\n\n"
                + "Верни ТОЛЬКО JSON такого вида:\n"
                + "{\"day\": 5, \"lessons\": [{\"num\": 2, \"start\": \"08:50\", \"end\": \"09:30\", "
                + "\"subject\": \"Русский язык\", \"room\": \"322\"}]}\n\n"
                + "Правила:\n"
                + "- day — день недели из надписи на фото (1 = понедельник … 6 = суббота, 7 = воскресенье); "
                + "0, если дня на фото нет.\n"
                + "- Время бери из столбца «Время» в той же строке. Формат ЧЧ:ММ.\n"
                + "- Пустые ячейки класса пропускай.\n"
                + "- Название предмета пиши полностью, без сокращений и без цифры класса "
                + "(«Рус.яз8» → «Русский язык», «Геомет8» → «Геометрия», «Истор.8» → «История», "
                + "«Анг.яз.» → «Английский язык», «Кл.час» → «Классный час», "
                + "«Уг.физ» → «Углублённая физика», «Физ-ра» → «Физкультура»).\n"
                + "- Фамилии учителей не нужны.\n"
                + "- room — только номер кабинета (или «Спортзал № 1» и т. п.). "
                + "Число в скобках после кабинета, например «(1)», — НЕ кабинет, отбрось его.\n"
                + "- Если в ячейке несколько групп (через «/» или с пометками «:1», «:2»), "
                + "выбери группу по правилам ученика ниже; если правила о ней молчат — "
                + "укажи все кабинеты через « / ».\n"
                + "- Смотри внимательно, чтобы не перепутать столбцы соседних классов.\n\n"
                + "Правила ученика:\n" + rules;
    }

    public static Result recognize(String apiKey, byte[] jpeg, String className, String rules)
            throws GeminiException {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new GeminiException("Сначала вставь ключ Gemini в настройках внизу.");
        }
        String b64 = android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP);
        String body;
        try {
            JSONObject inline = new JSONObject()
                    .put("mime_type", "image/jpeg")
                    .put("data", b64);
            JSONArray parts = new JSONArray()
                    .put(new JSONObject().put("text", buildPrompt(className, rules)))
                    .put(new JSONObject().put("inline_data", inline));
            JSONObject req = new JSONObject()
                    .put("contents", new JSONArray().put(new JSONObject().put("parts", parts)))
                    .put("generationConfig", new JSONObject().put("responseMimeType", "application/json"));
            body = req.toString();
        } catch (Exception e) {
            throw new GeminiException("Не удалось подготовить запрос.");
        }

        GeminiException last = null;
        for (String model : MODELS) {
            try {
                String text = call(apiKey.trim(), model, body);
                return parse(text);
            } catch (ModelMissing m) {
                last = new GeminiException("Модель Gemini недоступна: " + model);
            }
        }
        throw last != null ? last : new GeminiException("Gemini не ответил.");
    }

    private static class ModelMissing extends Exception {
    }

    private static String call(String key, String model, String body) throws GeminiException, ModelMissing {
        HttpURLConnection c = null;
        try {
            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                    + model + ":generateContent");
            c = (HttpURLConnection) url.openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(180000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-goog-api-key", key);
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String resp = is == null ? "" : readAll(is);
            if (code == 404) throw new ModelMissing();
            if (code >= 400) throw new GeminiException(explainError(code, resp));

            JSONObject o = new JSONObject(resp);
            JSONArray cands = o.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) {
                throw new GeminiException("Gemini не смог прочитать фото. Попробуй другое фото.");
            }
            JSONArray parts = cands.getJSONObject(0).getJSONObject("content").getJSONArray("parts");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.getJSONObject(i);
                if (p.optBoolean("thought", false)) continue;
                sb.append(p.optString("text", ""));
            }
            return sb.toString();
        } catch (GeminiException | ModelMissing e) {
            throw e;
        } catch (java.net.UnknownHostException e) {
            throw new GeminiException("Нет интернета.");
        } catch (java.net.SocketTimeoutException e) {
            throw new GeminiException("Gemini слишком долго отвечает. Попробуй ещё раз.");
        } catch (Exception e) {
            throw new GeminiException("Ошибка связи с Gemini: " + e.getMessage());
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String explainError(int code, String resp) {
        String msg = "";
        try {
            msg = new JSONObject(resp).getJSONObject("error").optString("message", "");
        } catch (Exception ignored) {
        }
        String low = msg.toLowerCase();
        if (low.contains("api key") || low.contains("api_key")) return "Ключ Gemini неверный. Проверь его в настройках.";
        if (code == 429) return "Лимит бесплатных запросов исчерпан. Попробуй через минуту или завтра.";
        if (low.contains("location") || low.contains("region")) return "Gemini недоступен в этой стране без VPN.";
        if (code >= 500) return "У Gemini временный сбой. Попробуй через минуту.";
        return "Ошибка Gemini (" + code + "): " + msg;
    }

    static Result parse(String text) throws GeminiException {
        int a = text.indexOf('{');
        int b = text.lastIndexOf('}');
        if (a < 0 || b <= a) throw new GeminiException("Не удалось разобрать ответ Gemini.");
        try {
            JSONObject o = new JSONObject(text.substring(a, b + 1));
            Result r = new Result();
            r.day = o.optInt("day", 0);
            if (r.day < 0 || r.day > 7) r.day = 0;
            JSONArray arr = o.optJSONArray("lessons");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    Lesson l = Lesson.fromJson(arr.getJSONObject(i));
                    if (l != null && !l.subject.isEmpty()) r.lessons.add(l);
                }
            }
            Storage.sort(r.lessons);
            return r;
        } catch (Exception e) {
            throw new GeminiException("Не удалось разобрать ответ Gemini.");
        }
    }

    private static String readAll(InputStream is) throws java.io.IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toString("UTF-8");
    }
}
