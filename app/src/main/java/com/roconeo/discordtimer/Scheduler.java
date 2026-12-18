package com.roconeo.discordtimer;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

final class Scheduler {

    private static final long INTERVAL_MS = 5 * 60 * 1000L;
    private static final String PREFS = "prefs";
    private static final String KEY_ENABLED = "enabled";

    private Scheduler() {}

    /** Proximo multiplo de 5 minutos del reloj (12:05, 12:10, 12:15...). */
    static long nextTick(long nowMs) {
        return (nowMs / INTERVAL_MS + 1) * INTERVAL_MS;
    }

    private static PendingIntent tickIntent(Context c) {
        Intent i = new Intent(c, AlarmReceiver.class);
        return PendingIntent.getBroadcast(
                c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * Usa setAlarmClock: es exacta, no la frena Doze y no requiere el permiso
     * SCHEDULE_EXACT_ALARM. Como contrapartida, Android muestra el icono de
     * alarma en la barra de estado.
     */
    static void scheduleNext(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent show = PendingIntent.getActivity(
                c, 1, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long when = nextTick(System.currentTimeMillis());
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(when, show), tickIntent(c));
    }

    static void cancel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(tickIntent(c));
    }

    static boolean isEnabled(Context c) {
        return prefs(c).getBoolean(KEY_ENABLED, false);
    }

    static void setEnabled(Context c, boolean enabled) {
        prefs(c).edit().putBoolean(KEY_ENABLED, enabled).apply();
        if (enabled) scheduleNext(c); else cancel(c);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
