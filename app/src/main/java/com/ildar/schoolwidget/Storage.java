package com.ildar.schoolwidget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Хранит расписание по дням недели (1 = понедельник … 7 = воскресенье) и настройки. */
public class Storage {
    public static final String DEFAULT_CLASS = "8с";
    public static final String DEFAULT_RULES =
            "Английский язык — 1-я группа (учитель с пометкой :1, первый кабинет в ячейке).\n"
                    + "Информатику включать только в понедельник, в другие дни её пропускать.";

    private final SharedPreferences prefs;

    public Storage(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("school", Context.MODE_PRIVATE);
    }

    public List<Lesson> getDay(int day) {
        List<Lesson> list = new ArrayList<>();
        String raw = prefs.getString("day_" + day, null);
        if (raw == null) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                Lesson l = Lesson.fromJson(arr.getJSONObject(i));
                if (l != null) list.add(l);
            }
        } catch (JSONException ignored) {
        }
        sort(list);
        return list;
    }

    public void setDay(int day, List<Lesson> lessons) {
        sort(lessons);
        JSONArray arr = new JSONArray();
        try {
            for (Lesson l : lessons) arr.put(l.toJson());
        } catch (JSONException ignored) {
        }
        prefs.edit().putString("day_" + day, arr.toString()).apply();
    }

    public static void sort(List<Lesson> list) {
        Collections.sort(list, (a, b) -> Integer.compare(a.start, b.start));
    }

    public String getClassName() {
        return prefs.getString("class", DEFAULT_CLASS);
    }

    public String getRules() {
        return prefs.getString("rules", DEFAULT_RULES);
    }

    public String getApiKey() {
        return prefs.getString("api_key", "");
    }

    public void saveSettings(String cls, String rules, String key) {
        prefs.edit()
                .putString("class", cls.trim())
                .putString("rules", rules.trim())
                .putString("api_key", key.trim())
                .apply();
    }
}
