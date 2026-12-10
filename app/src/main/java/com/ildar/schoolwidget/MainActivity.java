package com.ildar.schoolwidget;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 10;
    private static final String[] DAY_NAMES = {"", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};
    private static final String[] DAY_FULL = {"", "понедельник", "вторник", "среду", "четверг",
            "пятницу", "субботу", "воскресенье"};

    private Storage storage;
    private RadioGroup days;
    private LinearLayout rows;
    private TextView tvEmpty, tvStatus;
    private View progressBox;
    private EditText etClass, etRules, etKey;
    private int currentDay = 1;
    private boolean switching = false;
    private boolean dirty = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        storage = new Storage(this);

        days = findViewById(R.id.days);
        rows = findViewById(R.id.rows);
        tvEmpty = findViewById(R.id.tv_empty);
        tvStatus = findViewById(R.id.tv_status);
        progressBox = findViewById(R.id.progress_box);
        etClass = findViewById(R.id.et_class);
        etRules = findViewById(R.id.et_rules);
        etKey = findViewById(R.id.et_key);

        etClass.setText(storage.getClassName());
        etRules.setText(storage.getRules());
        etKey.setText(storage.getApiKey());

        for (int d = 1; d <= 7; d++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(1000 + d);
            rb.setText(DAY_NAMES[d]);
            rb.setTextSize(15);
            RadioGroup.LayoutParams lp = new RadioGroup.LayoutParams(0,
                    RadioGroup.LayoutParams.WRAP_CONTENT, 1f);
            days.addView(rb, lp);
        }
        days.setOnCheckedChangeListener((g, id) -> {
            if (switching || id < 1001) return;
            currentDay = id - 1000;
            showLessons(storage.getDay(currentDay));
            dirty = false;
            hideStatus();
        });

        int today = LocalDate.now().getDayOfWeek().getValue();
        selectDay(today);
        showLessons(storage.getDay(today));

        findViewById(R.id.btn_photo).setOnClickListener(v -> pickPhoto());
        findViewById(R.id.btn_add).setOnClickListener(v -> {
            addRow(new Lesson(8 * 60, 8 * 60 + 40, "", ""));
            updateEmpty();
        });
        findViewById(R.id.btn_save).setOnClickListener(v -> saveDay());
        findViewById(R.id.btn_settings).setOnClickListener(v -> {
            saveSettings();
            Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.btn_key_help).setOnClickListener(v -> startActivity(
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey"))));
        findViewById(R.id.btn_battery).setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        });

        handleShare(getIntent());
        LessonWidget.updateAll(this);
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
            if (uri != null) recognize(uri);
        }
    }

    // ---------- Дни и строки уроков ----------

    private void selectDay(int d) {
        switching = true;
        days.check(1000 + d);
        switching = false;
        currentDay = d;
    }

    private void showLessons(List<Lesson> lessons) {
        rows.removeAllViews();
        for (Lesson l : lessons) addRow(l);
        updateEmpty();
    }

    private void updateEmpty() {
        tvEmpty.setVisibility(rows.getChildCount() == 0 ? View.VISIBLE : View.GONE);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private EditText field(String text, String hint, int inputType) {
        EditText e = new EditText(this);
        e.setText(text);
        e.setHint(hint);
        e.setInputType(inputType);
        e.setMaxLines(1);
        e.setTextSize(16);
        return e;
    }

    private void addRow(Lesson l) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(10), dp(6), dp(6), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), Color.parseColor("#E8D5C4"));
        card.setBackground(bg);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);

        LinearLayout line1 = new LinearLayout(this);
        line1.setGravity(Gravity.CENTER_VERTICAL);
        TextView emoji = new TextView(this);
        emoji.setText(Emoji.of(l.subject));
        emoji.setTextSize(20);
        EditText subject = field(l.subject, "Предмет",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        Button del = new Button(this);
        del.setText("✕");
        del.setOnClickListener(v -> {
            rows.removeView(card);
            updateEmpty();
        });
        line1.addView(emoji, new LinearLayout.LayoutParams(dp(34), LinearLayout.LayoutParams.WRAP_CONTENT));
        line1.addView(subject, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        line1.addView(del, new LinearLayout.LayoutParams(dp(52), dp(48)));

        LinearLayout line2 = new LinearLayout(this);
        line2.setGravity(Gravity.CENTER_VERTICAL);
        int timeType = InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME;
        EditText start = field(Lesson.fmt(l.start), "08:00", timeType);
        EditText end = field(Lesson.fmt(l.end), "08:40", timeType);
        TextView dash = new TextView(this);
        dash.setText(" – ");
        TextView cab = new TextView(this);
        cab.setText("   каб.");
        EditText room = field(l.room, "№", InputType.TYPE_CLASS_TEXT);
        line2.addView(start, new LinearLayout.LayoutParams(dp(78), LinearLayout.LayoutParams.WRAP_CONTENT));
        line2.addView(dash);
        line2.addView(end, new LinearLayout.LayoutParams(dp(78), LinearLayout.LayoutParams.WRAP_CONTENT));
        line2.addView(cab);
        line2.addView(room, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        card.addView(line1);
        card.addView(line2);
        card.setTag(new EditText[]{subject, start, end, room});
        rows.addView(card, clp);
    }

    private void saveDay() {
        List<Lesson> list = new ArrayList<>();
        for (int i = 0; i < rows.getChildCount(); i++) {
            EditText[] f = (EditText[]) rows.getChildAt(i).getTag();
            String subj = f[0].getText().toString().trim();
            if (subj.isEmpty()) continue;
            int s = Lesson.parseTime(f[1].getText().toString());
            int e = Lesson.parseTime(f[2].getText().toString());
            if (s < 0 || e < 0) {
                Toast.makeText(this, "Проверь время у урока «" + subj + "» (формат 08:50)",
                        Toast.LENGTH_LONG).show();
                return;
            }
            if (e <= s) e = s + 40;
            list.add(new Lesson(s, e, subj, f[3].getText().toString()));
        }
        storage.setDay(currentDay, list);
        showLessons(storage.getDay(currentDay));
        dirty = false;
        LessonWidget.updateAll(this);
        showStatus("✅ Сохранено на " + DAY_FULL[currentDay] + ". Виджет обновлён.", "#2E7D32");
    }

    private void saveSettings() {
        String cls = etClass.getText().toString().trim();
        if (cls.isEmpty()) cls = Storage.DEFAULT_CLASS;
        storage.saveSettings(cls, etRules.getText().toString(), etKey.getText().toString());
    }

    private void showStatus(String text, String color) {
        tvStatus.setText(text);
        tvStatus.setTextColor(Color.parseColor(color));
        tvStatus.setVisibility(View.VISIBLE);
    }

    private void hideStatus() {
        tvStatus.setVisibility(View.GONE);
    }

    // ---------- Фото и распознавание ----------

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "Выбери фото расписания"), REQ_PICK);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null && data.getData() != null) {
            recognize(data.getData());
        }
    }

    private void recognize(Uri uri) {
        saveSettings();
        final String key = storage.getApiKey();
        if (key.isEmpty()) {
            showStatus("Сначала вставь ключ Gemini в настройках внизу и нажми «Сохранить настройки».", "#C62828");
            return;
        }
        final String cls = storage.getClassName();
        final String rules = storage.getRules();
        progressBox.setVisibility(View.VISIBLE);
        hideStatus();
        findViewById(R.id.btn_photo).setEnabled(false);

        new Thread(() -> {
            String error = null;
            GeminiClient.Result result = null;
            try {
                byte[] jpeg = loadJpeg(uri);
                result = GeminiClient.recognize(key, jpeg, cls, rules);
            } catch (GeminiClient.GeminiException e) {
                error = e.getMessage();
            } catch (Throwable t) {
                error = "Не удалось открыть фото: " + t.getMessage();
            }
            final String err = error;
            final GeminiClient.Result res = result;
            runOnUiThread(() -> {
                progressBox.setVisibility(View.GONE);
                findViewById(R.id.btn_photo).setEnabled(true);
                if (err != null) {
                    showStatus("❌ " + err, "#C62828");
                } else {
                    applyResult(res);
                }
            });
        }).start();
    }

    private void applyResult(GeminiClient.Result r) {
        if (r.lessons.isEmpty()) {
            showStatus("❌ Не нашёл уроков класса «" + storage.getClassName()
                    + "». Проверь класс в настройках или сделай фото чётче.", "#C62828");
            return;
        }
        String dayNote;
        if (r.day >= 1 && r.day <= 7) {
            selectDay(r.day);
            dayNote = "на " + DAY_FULL[r.day];
        } else {
            dayNote = "— день не понял, выбери его сверху";
        }
        showLessons(r.lessons);
        dirty = true;
        showStatus("Распознано " + r.lessons.size() + " ур. " + dayNote
                + ".\n👀 Проверь предметы, время и кабинеты, исправь если нужно, и нажми «Сохранить».",
                "#8E3B16");
    }

    private byte[] loadJpeg(Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(is, null, bounds);
        }
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        if (longest <= 0) throw new Exception("это не картинка");
        int sample = 1;
        while (longest / (sample * 2) >= 2048) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(is, null, opts);
        }
        if (bmp == null) throw new Exception("это не картинка");
        int max = Math.max(bmp.getWidth(), bmp.getHeight());
        if (max > 2560) {
            float k = 2560f / max;
            bmp = Bitmap.createScaledBitmap(bmp, Math.round(bmp.getWidth() * k),
                    Math.round(bmp.getHeight() * k), true);
        }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, bo);
        return bo.toByteArray();
    }

    @Override
    public void onBackPressed() {
        if (dirty) {
            Toast.makeText(this, "Распознанное расписание не сохранено — нажми «Сохранить»",
                    Toast.LENGTH_LONG).show();
            dirty = false;
            return;
        }
        super.onBackPressed();
    }
}
