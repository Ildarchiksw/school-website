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

    private static final String[] DAY_ACC = {"", "в понедельник", "во вторник", "в среду",
            "в четверг", "в пятницу", "в субботу", "в воскресенье"};
    private static final String[] DAY_SHORT = {"", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};

    /** Урок, привязанный к конкретной дате. */
    static class Slot {
        final Lesson lesson;
        final LocalDate date;

        Slot(Lesson l, LocalDate d) {
            lesson = l;
            date = d;
        }

        LocalDateTime start() {
            return date.atStartOfDay().plusMinutes(lesson.start);
        }

        LocalDateTime end() {
            return date.atStartOfDay().plusMinutes(lesson.end);
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] ids) {
        updateAll(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (UpdateReceiver.ACTION_TICK.equals(intent.getAction())) {
            updateAll(context);
        }
    }

    @Override
    public void onDisabled(Context context) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am != null) am.cancel(tickIntent(context));
    }

    public static void updateAll(Context context) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(context);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(context, LessonWidget.class));
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nextChange = null;

        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_lesson);
        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.root, pi);

        Storage st = new Storage(context);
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

        Slot main;
        List<Slot> rest = new ArrayList<>();
        if (current != null) {
            main = current;
            rest.addAll(upcoming);
        } else if (!upcoming.isEmpty()) {
            main = upcoming.get(0);
            rest.addAll(upcoming.subList(1, upcoming.size()));
        } else {
            main = null;
        }

        if (main == null) {
            v.setTextViewText(R.id.tv_label, "ШКОЛЬНЫЙ ВИДЖЕТ");
            v.setTextViewText(R.id.tv_subject, "Нет расписания");
            v.setTextViewText(R.id.tv_room, "Нажми, чтобы добавить фото");
            v.setTextViewText(R.id.tv_time, "");
            v.setTextViewText(R.id.tv_when, "");
            v.setViewVisibility(R.id.chrono, View.GONE);
            v.setViewVisibility(R.id.right, View.GONE);
        } else {
            boolean isNow = (main == current);
            v.setTextViewText(R.id.tv_label, isNow ? "СЕЙЧАС ИДЁТ" : "СЛЕДУЮЩИЙ УРОК");
            v.setTextViewText(R.id.tv_subject, Emoji.of(main.lesson.subject) + " " + main.lesson.subject);
            String room = main.lesson.roomText();
            v.setTextViewText(R.id.tv_room, room);
            v.setViewVisibility(R.id.tv_room, room.isEmpty() ? View.GONE : View.VISIBLE);
            v.setTextViewText(R.id.tv_time, main.lesson.timeRange());

            LocalDateTime target = isNow ? main.end() : main.start();
            long millisLeft = java.time.Duration.between(now, target).toMillis();
            v.setTextViewText(R.id.tv_when, isNow ? "До конца " : dayWord(today, main.date) + " · через ");
            v.setViewVisibility(R.id.chrono, View.VISIBLE);
            v.setChronometer(R.id.chrono, SystemClock.elapsedRealtime() + millisLeft, null, true);
            v.setChronometerCountDown(R.id.chrono, true);
            nextChange = target;

            if (rest.isEmpty()) {
                v.setViewVisibility(R.id.right, View.GONE);
            } else {
                v.setViewVisibility(R.id.right, View.VISIBLE);
                fillNext(v, rest.get(0), main.date, R.id.tv_n1_subject, R.id.tv_n1_info);
                if (rest.size() > 1) {
                    fillNext(v, rest.get(1), main.date, R.id.tv_n2_subject, R.id.tv_n2_info);
                } else {
                    v.setTextViewText(R.id.tv_n2_subject, "");
                    v.setTextViewText(R.id.tv_n2_info, "");
                }
            }
        }

        if (ids != null && ids.length > 0) {
            mgr.updateAppWidget(ids, v);
            // Обновиться в момент смены урока и в полночь (чтобы «Завтра» стало «Сегодня»).
            LocalDateTime midnight = today.plusDays(1).atStartOfDay();
            if (nextChange == null || midnight.isBefore(nextChange)) nextChange = midnight;
            scheduleTick(context, nextChange.plusSeconds(1));
        }
    }

    private static void fillNext(RemoteViews v, Slot s, LocalDate mainDate, int subjId, int infoId) {
        v.setTextViewText(subjId, Emoji.of(s.lesson.subject) + " " + s.lesson.subject);
        String info = s.lesson.timeRange();
        if (!s.date.equals(mainDate)) info = DAY_SHORT[s.date.getDayOfWeek().getValue()] + " " + info;
        String room = s.lesson.roomText();
        if (!room.isEmpty()) info += " · " + room;
        v.setTextViewText(infoId, info);
    }

    private static String dayWord(LocalDate today, LocalDate d) {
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
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }
}
