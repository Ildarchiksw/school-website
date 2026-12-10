package com.ildar.schoolwidget;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public class SettingsActivity extends Activity {

    private static final String[] DAY_NAMES = {"", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};

    private Storage storage;
    private LinearLayout content;
    private EditText classField;
    private List<Storage.DayRule> rules;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.darkWindow(this);
        storage = new Storage(this);
        rules = storage.getRules();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        content = Ui.column(this);
        content.setPadding(dp(20), dp(18), dp(20), dp(40));
        scroll.addView(content);
        setContentView(scroll);
        render();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    @Override
    protected void onPause() {
        super.onPause();
        save();
    }

    private void save() {
        if (classField != null) storage.setClassName(classField.getText().toString());
        storage.setRules(rules);
        LessonWidget.updateAll(this);
    }

    private void section(String title, String sub) {
        content.addView(Ui.caps(this, title, Ui.ACCENT), Ui.lpTop(this, -2, -2, 28));
        if (sub != null) {
            content.addView(Ui.text(this, sub, 13.5f, Ui.SUB, Ui.REGULAR), Ui.lpTop(this, -1, -2, 4));
        }
    }

    private void render() {
        String cls = classField != null ? classField.getText().toString() : storage.getClassName();
        content.removeAllViews();

        LinearLayout header = Ui.row(this);
        TextView back = Ui.text(this, "‹", 30, Ui.TEXT, Ui.REGULAR);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Ui.round(this, Ui.CARD, 24, Ui.CARD_STROKE));
        Ui.pressable(back, 0x22FFFFFF);
        back.setOnClickListener(v -> finish());
        header.addView(back, Ui.lp(dp(48), dp(48)));
        TextView title = Ui.title(this, "Настройки", 30);
        LinearLayout.LayoutParams tp = Ui.weight(1);
        tp.leftMargin = dp(14);
        header.addView(title, tp);
        content.addView(header);

        // Класс
        section("Класс", "Столбец, который читать на фото");
        classField = Ui.field(this, cls, "Например 8с");
        content.addView(classField, Ui.lpTop(this, -1, -2, 10));

        // Группа
        section("Группа", "На уроках, где класс делится (английский и др.)");
        LinearLayout groups = Ui.row(this);
        for (int g = 1; g <= 2; g++) {
            final int gg = g;
            TextView c = Ui.chip(this, g + " группа", storage.getGroup() == g);
            c.setOnClickListener(v -> {
                storage.setGroup(gg);
                render();
            });
            LinearLayout.LayoutParams p = Ui.weight(1);
            if (g == 2) p.leftMargin = dp(8);
            groups.addView(c, p);
        }
        content.addView(groups, Ui.lpTop(this, -1, -2, 10));

        // Правила по дням
        section("Предметы по дням", "Если предмет есть на фото, но ходить на него только в отмеченные дни");
        for (int i = 0; i < rules.size(); i++) content.addView(ruleCard(i), Ui.lpTop(this, -1, -2, 10));
        TextView addRule = Ui.ghost(this, "+  Добавить правило", Ui.ACCENT);
        addRule.setOnClickListener(v -> {
            rules.add(new Storage.DayRule(""));
            render();
        });
        content.addView(addRule, Ui.lpTop(this, -1, -2, 10));

        // Тема виджета
        section("Цвет виджета", null);
        LinearLayout themes = Ui.row(this);
        themes.addView(themeCard("orange", "Оранжевый", 0xFFA9521B, 0xFF6A2812), Ui.weight(1));
        LinearLayout.LayoutParams tp2 = Ui.weight(1);
        tp2.leftMargin = dp(10);
        themes.addView(themeCard("nuvora", "Nuvora", 0xFF141A26, 0xFF050507), tp2);
        content.addView(themes, Ui.lpTop(this, -1, -2, 10));

        // Фон
        section("Работа в фоне", "Чтобы виджет вовремя переключал уроки: включи «Автозапуск», а в «Использование батареи» разреши фоновую активность.");
        TextView bat = Ui.ghost(this, "Открыть настройки приложения", Ui.TEXT);
        bat.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        content.addView(bat, Ui.lpTop(this, -1, -2, 10));

        section("Как добавить виджет", "Зажми пустое место на рабочем столе → «Виджеты» → «Школьный виджет».");

        TextView about = Ui.text(this, "Распознавание работает без интернета, прямо на телефоне.",
                12.5f, 0xFF55555C, Ui.REGULAR);
        about.setGravity(Gravity.CENTER);
        content.addView(about, Ui.lpTop(this, -1, -2, 36));
    }

    private View ruleCard(int i) {
        Storage.DayRule r = rules.get(i);
        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.glass(this));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout top = Ui.row(this);
        EditText subj = Ui.field(this, r.subject, "Предмет");
        subj.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(android.text.Editable s) {
                r.subject = s.toString();
            }
        });
        top.addView(subj, Ui.weight(1));
        TextView del = Ui.text(this, "✕", 18, Ui.SUB, Ui.REGULAR);
        del.setGravity(Gravity.CENTER);
        del.setOnClickListener(v -> {
            rules.remove(i);
            render();
        });
        LinearLayout.LayoutParams dlp = Ui.lp(dp(44), dp(44));
        dlp.leftMargin = dp(6);
        top.addView(del, dlp);
        card.addView(top);

        LinearLayout days = Ui.row(this);
        for (int d = 1; d <= 6; d++) {
            final int day = d;
            TextView c = Ui.chip(this, DAY_NAMES[d], r.days[d]);
            c.setTextSize(13);
            c.setMinHeight(dp(36));
            c.setOnClickListener(v -> {
                r.days[day] = !r.days[day];
                render();
            });
            LinearLayout.LayoutParams p = Ui.weight(1);
            if (d > 1) p.leftMargin = dp(5);
            days.addView(c, p);
        }
        card.addView(days, Ui.lpTop(this, -1, -2, 10));
        return card;
    }

    private View themeCard(String id, String name, int c1, int c2) {
        boolean sel = id.equals(storage.getTheme());
        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.round(this, Ui.CARD, 20, sel ? Ui.ACCENT : Ui.CARD_STROKE));
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        View sw = new View(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), 0x22FFFFFF);
        sw.setBackground(g);
        card.addView(sw, Ui.lp(-1, dp(54)));
        TextView t = Ui.text(this, (sel ? "✓  " : "") + name, 14.5f, sel ? Ui.ACCENT : Ui.TEXT, Ui.MEDIUM);
        card.addView(t, Ui.lpTop(this, -2, -2, 8));
        Ui.pressable(card, 0x22FFFFFF);
        card.setOnClickListener(v -> {
            storage.setTheme(id);
            LessonWidget.updateAll(this);
            render();
        });
        return card;
    }
}
