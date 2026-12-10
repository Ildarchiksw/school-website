package com.ildar.schoolwidget;

/** Нечёткое сопоставление распознанного текста с предметами и днями недели. */
public class TextMatch {

    /** Ключ (начало слова без точек) → полное название. */
    private static final String[][] SUBJECTS = {
            {"русск", "Русский язык"}, {"русяз", "Русский язык"}, {"рус", "Русский язык"},
            {"литер", "Литература"}, {"англ", "Английский язык"}, {"анг", "Английский язык"},
            {"немец", "Немецкий язык"}, {"китай", "Китайский язык"},
            {"алгеб", "Алгебра"}, {"геомет", "Геометрия"}, {"геом", "Геометрия"},
            {"матем", "Математика"},
            {"вероят", "Вероятность и статистика"}, {"статист", "Вероятность и статистика"},
            {"информ", "Информатика"}, {"инф", "Информатика"},
            {"угфиз", "Углублённая физика"}, {"гфиз", "Углублённая физика"}, {"уфиз", "Углублённая физика"},
            {"физкульт", "Физкультура"}, {"физра", "Физкультура"},
            {"физик", "Физика"}, {"физ", "Физика"},
            {"хими", "Химия"}, {"биолог", "Биология"}, {"биол", "Биология"},
            {"геогр", "География"}, {"истор", "История"}, {"обществ", "Обществознание"},
            {"музык", "Музыка"}, {"изо", "ИЗО"}, {"технол", "Технология"}, {"труд", "Труд"},
            {"обзр", "ОБЗР"}, {"обж", "ОБЖ"}, {"клчас", "Классный час"},
            {"разгов", "Разговоры о важном"}, {"проект", "Проектная деятельность"},
            {"астроном", "Астрономия"}, {"черчен", "Черчение"},
    };

    public static final String[] DAYS = {"", "понедельник", "вторник", "среда", "четверг",
            "пятница", "суббота", "воскресенье"};

    /**
     * Нижний регистр, латинские «двойники» → кириллица, всё кроме букв (и цифр, если digits) выкидываем.
     */
    public static String norm(String s, boolean digits) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char ch : s.toLowerCase().toCharArray()) {
            if ((ch >= 'а' && ch <= 'я') || ch == 'ё') {
                b.append(ch == 'ё' ? 'е' : ch);
            } else if (ch >= '0' && ch <= '9') {
                if (digits) b.append(ch);
                else if (ch == '3') b.append('з');
                else if (ch == '6') b.append('б');
            } else {
                char c = latin(ch);
                if (c != 0) b.append(c);
            }
        }
        return b.toString();
    }

    private static char latin(char ch) {
        switch (ch) {
            case 'a': return 'а';
            case 'b': return 'в';
            case 'c': return 'с';
            case 'e': return 'е';
            case 'h': return 'н';
            case 'k': return 'к';
            case 'm': return 'м';
            case 'o': return 'о';
            case 'p': return 'р';
            case 'r': return 'г';
            case 't': return 'т';
            case 'u': return 'и';
            case 'x': return 'х';
            case 'y': return 'у';
            default: return 0;
        }
    }

    public static int lev(String a, String b) {
        int[] d = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) d[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int prev = d[0];
            d[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int tmp = d[j];
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[j] = Math.min(Math.min(d[j] + 1, d[j - 1] + 1), prev + cost);
                prev = tmp;
            }
        }
        return d[b.length()];
    }

    /** Ищет предмет в тексте ячейки. null — если не нашёл. */
    public static String subject(String text) {
        if (text == null) return null;
        String[] raw = text.trim().split("\\s+");
        java.util.List<String> toks = new java.util.ArrayList<>();
        for (String r : raw) {
            String n = norm(r, false);
            if (!n.isEmpty()) toks.add(n);
        }
        java.util.Set<String> cands = new java.util.HashSet<>(toks);
        for (int i = 0; i + 1 < toks.size(); i++) cands.add(toks.get(i) + toks.get(i + 1));

        int bestScore = Integer.MIN_VALUE;
        String best = null;
        for (String c : cands) {
            for (String[] s : SUBJECTS) {
                String key = s[0];
                String pref = c.length() > key.length() ? c.substring(0, key.length()) : c;
                if (pref.length() < Math.min(3, key.length())) continue;
                int dist = lev(pref, key);
                int tol = key.length() <= 3 ? 0 : (key.length() <= 6 ? 1 : 2);
                if (dist <= tol) {
                    int score = key.length() - dist * 2;
                    if (score > bestScore) {
                        bestScore = score;
                        best = s[1];
                    }
                }
            }
        }
        return best;
    }

    /** Нормализует то, что ввёл человек: «информатика» → «Информатика». */
    public static String canonical(String typed) {
        String s = subject(typed);
        return s != null ? s : (typed == null ? "" : typed.trim());
    }

    /** День недели по распознанному слову, 0 — не похоже ни на один день. */
    public static int day(String text) {
        String n = norm(text, false);
        if (n.length() < 3) return 0;
        int best = 0, bestDist = 99;
        for (int d = 1; d <= 7; d++) {
            int dist = lev(n, DAYS[d]);
            if (dist < bestDist) {
                bestDist = dist;
                best = d;
            }
        }
        int tol = Math.max(2, DAYS[best].length() / 3);
        return bestDist <= tol ? best : 0;
    }
}
