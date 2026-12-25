package com.mofawork.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;

/** The morning notification. Also woken after a restart, an app update or a clock change to set the alarm again. */
public class Reminder extends BroadcastReceiver {
    static final String REMIND = "com.mofawork.app.REMIND";
    private static final String CHANNEL = "morning";

    @Override public void onReceive(Context context, Intent intent) {
        if (new Settings(context).reminder() < 0) return;
        if (REMIND.equals(intent.getAction())) notifyToday(context);
        schedule(context);
    }

    /** Sets the next alarm, or clears it when the reminder is off. Safe to call at any time. */
    static void schedule(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent fire = PendingIntent.getBroadcast(context, 0,
                new Intent(context, Reminder.class).setAction(REMIND),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        int minute = new Settings(context).reminder();
        if (minute < 0) {
            alarms.cancel(fire);
            return;
        }
        // Not an exact alarm: that needs a special permission, and a few minutes do not matter here.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                next(ZonedDateTime.now(), minute).toInstant().toEpochMilli(), fire);
    }

    static ZonedDateTime next(ZonedDateTime now, int minute) {
        ZonedDateTime at = now.toLocalDate().atTime(minute / 60, minute % 60).atZone(now.getZone());
        return at.isAfter(now) ? at : now.toLocalDate().plusDays(1).atTime(minute / 60, minute % 60).atZone(now.getZone());
    }

    static boolean allowed(Context context) {
        return context.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    /** Counts only, no names: notifications can be read on a locked phone. Null when there is nothing to do. */
    static String summary(List<Project> all, LocalDate today) {
        int due = 0, late = 0, urgent = 0;
        for (Project p : all) {
            if (p.isDone() || !p.day(today).equals(today)) continue;
            due++;
            if (p.daysLate(today) > 0) late++;
            if (p.urgent) urgent++;
        }
        if (due == 0) return null;
        return due + (due == 1 ? " entry" : " entries") + " for today"
                + (urgent > 0 ? ", " + urgent + " urgent" : "") + (late > 0 ? ", " + late + " late" : "");
    }

    private static void notifyToday(Context context) {
        String text;
        try (Store store = new Store(context)) {
            text = summary(store.all(), MainActivity.now());
        }
        if (text == null) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(
                new NotificationChannel(CHANNEL, "Morning reminder", NotificationManager.IMPORTANCE_DEFAULT));
        manager.notify(1, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setColor(context.getColor(R.color.icon_bg))
                .setContentTitle("Today's checklist")
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
                .build());
    }
}
