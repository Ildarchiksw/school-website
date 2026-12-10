package com.ildar.schoolwidget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Обновляет виджет после перезагрузки, смены времени и обновления приложения. */
public class UpdateReceiver extends BroadcastReceiver {
    public static final String ACTION_TICK = "com.ildar.schoolwidget.TICK";

    @Override
    public void onReceive(Context context, Intent intent) {
        LessonWidget.updateAll(context);
    }
}
