package com.ildar.schoolwidget;

import org.json.JSONException;
import org.json.JSONObject;

/** Один урок: время начала/конца в минутах от полуночи. */
public class Lesson {
    public int start;   // минуты от 00:00
    public int end;
    public String subject;
    public String room;

    // Только для экрана проверки после распознавания (не сохраняются).
    public boolean unsureSubject, unsureTime, unsureRoom;
    public String hint = "";

    public boolean unsure() {
        return unsureSubject || unsureTime || unsureRoom;
    }

    public Lesson copy() {
        Lesson l = new Lesson(start, end, subject, room);
        l.unsureSubject = unsureSubject;
        l.unsureTime = unsureTime;
        l.unsureRoom = unsureRoom;
        l.hint = hint;
        return l;
    }

    public Lesson(int start, int end, String subject, String room) {
        this.start = start;
        this.end = end;
        this.subject = subject == null ? "" : subject.trim();
        this.room = room == null ? "" : room.trim();
    }

    public String timeRange() {
        return fmt(start) + "–" + fmt(end);
    }

    public String roomText() {
        if (room.isEmpty()) return "";
        String low = room.toLowerCase();
        if (low.contains("зал") || low.contains("каб")) return room;
        return "Каб. " + room;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("start", fmt(start));
        o.put("end", fmt(end));
        o.put("subject", subject);
        o.put("room", room);
        return o;
    }

    public static Lesson fromJson(JSONObject o) {
        int s = parseTime(o.optString("start"));
        int e = parseTime(o.optString("end"));
        if (s < 0 || e < 0) return null;
        if (e <= s) e = s + 40;
        return new Lesson(s, e, o.optString("subject"), o.optString("room"));
    }

    public static String fmt(int minutes) {
        return String.format(java.util.Locale.US, "%02d:%02d", minutes / 60, minutes % 60);
    }

    /** "8:50", "08.50", "08 50" → минуты; -1 если не время. */
    public static int parseTime(String s) {
        if (s == null) return -1;
        String t = s.trim().replace('.', ':').replace(' ', ':').replace('-', ':');
        String[] p = t.split(":");
        if (p.length < 2) return -1;
        try {
            int h = Integer.parseInt(p[0].trim());
            int m = Integer.parseInt(p[1].trim());
            if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
