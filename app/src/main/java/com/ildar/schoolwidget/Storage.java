package com.ildar.schoolwidget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Расписание по дням недели (1 = понедельник … 7 = воскресенье) и настройки. */
public class Storage {
    public static final String DEFAULT_CLASS = "8с";

    /** Правило: предмет бывает только в эти дни. */
    public static class DayRule {
        public String subject;
        public boolean[] days = new boolean[8];

        public DayRule(String subject) {
            this.subject = subject;
        }
    }

    private final SharedPreferences prefs;

    public Storage(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("school", Context.MODE_PRIVATE);
    }

    // ---------- Расписание ----------

    public List<Lesson> getDay(int day) {
        return parseLessons(prefs.getString("day_" + day, null));
    }

    public void setDay(int day, List<Lesson> lessons) {
        prefs.edit().putString("day_" + day, lessonsJson(lessons)).apply();
        rememberBells(lessons);
    }

    static List<Lesson> parseLessons(String raw) {
        List<Lesson> list = new ArrayList<>();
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

    static String lessonsJson(List<Lesson> lessons) {
        sort(lessons);
        JSONArray arr = new JSONArray();
        try {
            for (Lesson l : lessons) arr.put(l.toJson());
        } catch (JSONException ignored) {
        }
        return arr.toString();
    }

    public static void sort(List<Lesson> list) {
        Collections.sort(list, (a, b) -> Integer.compare(a.start, b.start));
    }

    // ---------- Звонки (запоминаются, чтобы подставлять время, если его не прочитали) ----------

    public List<int[]> getBells() {
        List<int[]> res = new ArrayList<>();
        String raw = prefs.getString("bells", null);
        if (raw == null) {
            int[][] def = {{530, 570}, {585, 625}, {640, 680}, {690, 730}, {740, 780}, {795, 835}, {855, 895}};
            for (int[] d : def) res.add(d);
            return res;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONArray p = arr.getJSONArray(i);
                res.add(new int[]{p.getInt(0), p.getInt(1)});
            }
        } catch (JSONException ignored) {
        }
        return res;
    }

    private void rememberBells(List<Lesson> lessons) {
        List<int[]> bells = getBells();
        for (Lesson l : lessons) {
            boolean found = false;
            for (int[] b : bells) {
                if (b[0] == l.start) {
                    b[1] = l.end;
                    found = true;
                }
            }
            if (!found) bells.add(new int[]{l.start, l.end});
        }
        Collections.sort(bells, (a, b) -> Integer.compare(a[0], b[0]));
        JSONArray arr = new JSONArray();
        for (int[] b : bells) arr.put(new JSONArray().put(b[0]).put(b[1]));
        prefs.edit().putString("bells", arr.toString()).apply();
    }

    // ---------- Настройки ----------

    public String getClassName() {
        return prefs.getString("class", DEFAULT_CLASS);
    }

    public void setClassName(String c) {
        prefs.edit().putString("class", c.trim().isEmpty() ? DEFAULT_CLASS : c.trim()).apply();
    }

    /** Группа на уроках, где класс делится (английский и т. п.): 1 или 2. */
    public int getGroup() {
        return prefs.getInt("group", 1);
    }

    public void setGroup(int g) {
        prefs.edit().putInt("group", g).apply();
    }

    /** "orange" — как в ТикТоке, "nuvora" — чёрный с голубым. */
    public String getTheme() {
        return prefs.getString("theme", "orange");
    }

    public void setTheme(String t) {
        prefs.edit().putString("theme", t).apply();
    }

    public List<DayRule> getRules() {
        List<DayRule> res = new ArrayList<>();
        String raw = prefs.getString("rules_v2", null);
        if (raw == null) {
            DayRule r = new DayRule("Информатика");
            r.days[1] = true;
            res.add(r);
            return res;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                DayRule r = new DayRule(o.getString("subject"));
                JSONArray d = o.getJSONArray("days");
                for (int j = 0; j < d.length(); j++) {
                    int v = d.getInt(j);
                    if (v >= 1 && v <= 7) r.days[v] = true;
                }
                res.add(r);
            }
        } catch (JSONException ignored) {
        }
        return res;
    }

    public void setRules(List<DayRule> rules) {
        JSONArray arr = new JSONArray();
        try {
            for (DayRule r : rules) {
                if (r.subject == null || r.subject.trim().isEmpty()) continue;
                JSONArray d = new JSONArray();
                for (int i = 1; i <= 7; i++) if (r.days[i]) d.put(i);
                arr.put(new JSONObject().put("subject", r.subject.trim()).put("days", d));
            }
        } catch (JSONException ignored) {
        }
        prefs.edit().putString("rules_v2", arr.toString()).apply();
    }

    /** Убирает уроки, которых по правилам не бывает в этот день. */
    public List<Lesson> applyRules(List<Lesson> lessons, int day) {
        List<Lesson> res = new ArrayList<>();
        List<DayRule> rules = getRules();
        for (Lesson l : lessons) {
            boolean keep = true;
            for (DayRule r : rules) {
                if (TextMatch.canonical(r.subject).equalsIgnoreCase(TextMatch.canonical(l.subject))
                        && day >= 1 && day <= 7 && !r.days[day]) {
                    keep = false;
                }
            }
            if (keep) res.add(l);
        }
        return res;
    }
}
