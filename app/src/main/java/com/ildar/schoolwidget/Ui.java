package com.ildar.schoolwidget;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Стиль Nuvora: чёрный фон, стеклянные карточки, пастельно-голубой акцент. */
public final class Ui {
    public static final int BG = 0xFF000000;
    public static final int CARD = 0x14FFFFFF;
    public static final int CARD_STROKE = 0x1FFFFFFF;
    public static final int FIELD = 0xFF15171C;
    public static final int TEXT = 0xFFFFFFFF;
    public static final int SUB = 0xFF8E8E93;
    public static final int ACCENT = 0xFFA9C8FF;
    public static final int ON_ACCENT = 0xFF06080D;
    public static final int WARN = 0xFFFFC27A;
    public static final int DANGER = 0xFFFF7A7A;
    public static final int OK = 0xFF8BE3B0;

    public static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    public static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    public static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private Ui() {
    }

    public static void darkWindow(Activity a) {
        Window w = a.getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
        w.getDecorView().setBackgroundColor(BG);
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable round(Context c, int color, float radiusDp, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) d.setStroke(dp(c, 1), stroke);
        return d;
    }

    public static GradientDrawable glass(Context c) {
        return round(c, CARD, 22, CARD_STROKE);
    }

    /** Добавляет «рябь» при нажатии. */
    public static void pressable(View v, int rippleColor) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), v.getBackground(), null));
        v.setClickable(true);
        v.setFocusable(true);
    }

    public static TextView text(Context c, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(true);
        return t;
    }

    /** Маленькая надпись капсом с разрядкой. */
    public static TextView caps(Context c, String s, int color) {
        TextView t = text(c, s.toUpperCase(), 11.5f, color, BOLD);
        t.setLetterSpacing(0.12f);
        return t;
    }

    public static TextView title(Context c, String s, float sp) {
        TextView t = text(c, s, sp, TEXT, BOLD);
        t.setLetterSpacing(-0.02f);
        return t;
    }

    /** Большая кнопка-«пилюля» с акцентом. */
    public static TextView primary(Context c, String s) {
        TextView b = text(c, s, 16.5f, ON_ACCENT, BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 20), 0, dp(c, 20), 0);
        b.setBackground(round(c, ACCENT, 30, 0));
        pressable(b, 0x33000000);
        b.setMinHeight(dp(c, 58));
        return b;
    }

    /** Прозрачная кнопка с рамкой. */
    public static TextView ghost(Context c, String s, int color) {
        TextView b = text(c, s, 15.5f, color, MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        b.setBackground(round(c, 0x0AFFFFFF, 30, CARD_STROKE));
        pressable(b, 0x22FFFFFF);
        b.setMinHeight(dp(c, 52));
        return b;
    }

    /** Таблетка выбора (дни недели, группа…). */
    public static TextView chip(Context c, String s, boolean selected) {
        TextView t = text(c, s, 14.5f, selected ? ON_ACCENT : TEXT, selected ? BOLD : MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setBackground(selected ? round(c, ACCENT, 20, 0) : round(c, CARD, 20, CARD_STROKE));
        pressable(t, 0x22FFFFFF);
        t.setMinHeight(dp(c, 42));
        return t;
    }

    public static EditText field(Context c, String value, String hint) {
        EditText e = new EditText(c);
        e.setText(value);
        e.setHint(hint);
        e.setTextColor(TEXT);
        e.setHintTextColor(0xFF5C5C63);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        e.setTypeface(MEDIUM);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setBackground(round(c, FIELD, 16, CARD_STROKE));
        e.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        return e;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lpTop(Context c, int w, int h, float topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(c, topDp);
        return p;
    }

    public static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, w);
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }
}
