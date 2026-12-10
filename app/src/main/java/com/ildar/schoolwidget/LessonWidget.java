package com.ildar.schoolwidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public class LessonWidget extends AppWidgetProvider {

    static final String[] DAY_ACC = {"", "в понедельник", "во вторник", "в среду",
            "в четверг", "в пятницу", "в субботу", "в воскресенье"};
    static final String[] DAY_SHORT = {"", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};

    /** Урок, привязанный к дате. */
    public static class Slot {
        public final Lesson lesson;
        public final LocalDate date;

        Slot(Lesson l, LocalDate d) {
            lesson = l;
            date = d;
        }

        public LocalDateTime start() {
            return date.atStartOfDay().plusMinutes(lesson.start);
        }

        public LocalDateTime end() {
            return date.atStartOfDay().plusMinutes(lesson.end);
        }
    }

    /** Что показывать сейчас. */
    public static class Now {
        public Slot main;          // null — расписания нет
        public boolean isNow;      // урок идёт прямо сейчас
        public List<Slot> rest = new ArrayList<>();
        public LocalDateTime target;

        public String whenText(LocalDate today) {
            if (main == null) return "";
            return isNow ? "Идёт сейчас" : dayWord(today, main.date);
        }
    }

    public static Now compute(Context c, LocalDateTime now) {
        Storage st = new Storage(c);
        Now res = new Now();
        Slot current = null;
        List<Slot> upcoming = new ArrayList<>();
        LocalDate today = now.toLocalDate();
        for (int offset = 0; offset <= 7 && upcoming.size() < 3; offset++) {
            LocalDate d = today.plusDays(offset);
            for (Lesson l : st.getDay(d.getDayOfWeek().getValue())) {
                Slot s = new Slot(l, d);
                if (offset == 0 && !s.start().isAfter(now) && s.end().isAfter(now)) {
                    current = s;
                } else if (s.start().isAfter(now) && upcoming.size() < 3) {
                    upcoming.add(s);
                }
            }
        }
        if (current != null) {
            res.main = current;
            res.isNow = true;
            res.rest.addAll(upcoming.subList(0, Math.min(2, upcoming.size())));
            res.target = current.end();
        } else if (!upcoming.isEmpty()) {
            res.main = upcoming.get(0);
            res.rest.addAll(upcoming.subList(1, upcoming.size()));
            res.target = res.main.start();
        }
        return res;
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] ids) {
        updateAll(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (UpdateReceiver.ACTION_TICK.equals(intent.getAction())) updateAll(context);
    }

    @Override
    public void onDisabled(Context context) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am != null) am.cancel(tickIntent(context));
    }

    public static void updateAll(Context context) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(context);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(context, LessonWidget.class));
        if (ids == null || ids.length == 0) return;

        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        Now info = compute(context, now);
        boolean nuvora = "nuvora".equals(new Storage(context).getTheme());
        int accent = nuvora ? 0xFFA9C8FF : 0xFFF5D3A8;
        int muted = nuvora ? 0xFF9A9AA2 : 0xFFF5D3A8;

        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_lesson);
        v.setInt(R.id.root, "setBackgroundResource", nuvora ? R.drawable.bg_widget_nuvora : R.drawable.bg_widget);
        v.setInt(R.id.right, "setBackgroundResource", nuvora ? R.drawable.bg_inner_nuvora : R.drawable.bg_inner);
        v.setTextColor(R.id.tv_label, accent);
        v.setTextColor(R.id.tv_next_label, accent);
        for (int id : new int[]{R.id.tv_room, R.id.tv_when, R.id.chrono, R.id.tv_n1_info, R.id.tv_n2_info}) {
            v.setTextColor(id, muted);
        }

        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        if (info.main == null) {
            v.setTextViewText(R.id.tv_label, "ШКОЛЬНЫЙ ВИДЖЕТ");
            v.setTextViewText(R.id.tv_subject, "Нет расписания");
            v.setTextViewText(R.id.tv_room, "Нажми, чтобы добавить фото");
            v.setViewVisibility(R.id.tv_room, View.VISIBLE);
            v.setTextViewText(R.id.tv_time, "");
            v.setTextViewText(R.id.tv_when, "");
            v.setViewVisibility(R.id.chrono, View.GONE);
            v.setViewVisibility(R.id.right, View.GONE);
        } else {
            Slot main = info.main;
            v.setTextViewText(R.id.tv_label, info.isNow ? "СЕЙЧАС ИДЁТ" : "СЛЕДУЮЩИЙ УРОК");
            v.setTextViewText(R.id.tv_subject, Emoji.of(main.lesson.subject) + " " + main.lesson.subject);
            String room = main.lesson.roomText();
            v.setTextViewText(R.id.tv_room, room);
            v.setViewVisibility(R.id.tv_room, room.isEmpty() ? View.GONE : View.VISIBLE);
            v.setTextViewText(R.id.tv_time, main.lesson.timeRange());

            long millisLeft = java.time.Duration.between(now, info.target).toMillis();
            v.setTextViewText(R.id.tv_when, info.isNow ? "До конца " : dayWord(today, main.date) + " · через ");
            v.setViewVisibility(R.id.chrono, View.VISIBLE);
            v.setChronometer(R.id.chrono, SystemClock.elapsedRealtime() + millisLeft, null, true);
            v.setChronometerCountDown(R.id.chrono, true);

            if (info.rest.isEmpty()) {
                v.setViewVisibility(R.id.right, View.GONE);
            } else {
                v.setViewVisibility(R.id.right, View.VISIBLE);
                fillNext(v, info.rest.get(0), main.date, R.id.tv_n1_subject, R.id.tv_n1_info);
                if (info.rest.size() > 1) {
                    fillNext(v, info.rest.get(1), main.date, R.id.tv_n2_subject, R.id.tv_n2_info);
                } else {
                    v.setTextViewText(R.id.tv_n2_subject, "");
                    v.setTextViewText(R.id.tv_n2_info, "");
                }
            }
        }
        mgr.updateAppWidget(ids, v);

        LocalDateTime next = today.plusDays(1).atStartOfDay();
        if (info.target != null && info.target.isBefore(next)) next = info.target;
        scheduleTick(context, next.plusSeconds(1));
    }

    private static void fillNext(RemoteViews v, Slot s, LocalDate mainDate, int subjId, int infoId) {
        v.setTextViewText(subjId, Emoji.of(s.lesson.subject) + " " + s.lesson.subject);
        v.setTextViewText(infoId, slotInfo(s, mainDate));
    }

    public static String slotInfo(Slot s, LocalDate refDate) {
        String info = s.lesson.timeRange();
        if (!s.date.equals(refDate)) info = DAY_SHORT[s.date.getDayOfWeek().getValue()] + " " + info;
        String room = s.lesson.roomText();
        if (!room.isEmpty()) info += " · " + room;
        return info;
    }

    public static String dayWord(LocalDate today, LocalDate d) {
        if (d.equals(today)) return "Сегодня";
        if (d.equals(today.plusDays(1))) return "Завтра";
        String w = DAY_ACC[d.getDayOfWeek().getValue()];
        return Character.toUpperCase(w.charAt(0)) + w.substring(1);
    }

    private static PendingIntent tickIntent(Context c) {
        Intent i = new Intent(c, LessonWidget.class);
        i.setAction(UpdateReceiver.ACTION_TICK);
        return PendingIntent.getBroadcast(c, 1, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void scheduleTick(Context c, LocalDateTime when) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        long at = when.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        PendingIntent pi = tickIntent(c);
        boolean exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms();
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }
}
