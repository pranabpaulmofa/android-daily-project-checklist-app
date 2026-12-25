package com.mofawork.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Small choices kept on the phone, outside the backup file. */
class Settings {
    static final int BACKUP_DAYS = 7;
    private final SharedPreferences prefs;

    Settings(Context context) { prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    /** Minutes after midnight, or -1 when the reminder is off. */
    int reminder() { return prefs.getInt("reminder", -1); }

    void setReminder(int minute) { prefs.edit().putInt("reminder", minute).apply(); }

    LocalDate lastBackup() { return day("lastBackup"); }

    void backedUp(LocalDate today) {
        prefs.edit().putString("lastBackup", today.toString()).remove("snoozedUntil").apply();
    }

    void snoozeBackup(LocalDate until) { prefs.edit().putString("snoozedUntil", until.toString()).apply(); }

    /** True when the last backup, or the first use if there is none, is more than a week ago. */
    boolean backupDue(LocalDate today) {
        LocalDate since = lastBackup();
        if (since == null) since = day("firstUse");
        if (since == null) {
            prefs.edit().putString("firstUse", today.toString()).apply();
            return false;
        }
        LocalDate snoozed = day("snoozedUntil");
        return ChronoUnit.DAYS.between(since, today) > BACKUP_DAYS && (snoozed == null || !today.isBefore(snoozed));
    }

    private LocalDate day(String key) {
        String s = prefs.getString(key, null);
        return s == null ? null : LocalDate.parse(s);
    }
}
