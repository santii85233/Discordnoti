package com.roconeo.discordtimer;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class Scheduler {

    private static final long STEP_MS = 5 * 60 * 1000L;
    /** Se despierta 30 s ANTES de cada :00, :05, :10... para que Discord ya este cargado cuando salga el token. */
    private static final long LEAD_MS = 30 * 1000L;

    private Scheduler() {}

    /** Proxima alarma: 30 s antes del siguiente multiplo de 5 minutos del reloj. */
    static long nextWake(long nowMs) {
        long t = (nowMs / STEP_MS + 1) * STEP_MS - LEAD_MS;
        if (t <= nowMs + 500) t += STEP_MS;
        return t;
    }

    private static PendingIntent tickIntent(Context c) {
        Intent i = new Intent(c, AlarmReceiver.class);
        return PendingIntent.getBroadcast(
                c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * setAlarmClock: exacta, no la frena Doze y no requiere SCHEDULE_EXACT_ALARM.
     * Android muestra el icono de alarma en la barra de estado mientras este activa.
     */
    static void scheduleNext(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent show = PendingIntent.getActivity(
                c, 1, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long when = nextWake(System.currentTimeMillis());
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(when, show), tickIntent(c));
    }

    static void cancel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(tickIntent(c));
    }

    static boolean isEnabled(Context c) {
        return Store.bool(c, "enabled", false);
    }

    static void setEnabled(Context c, boolean enabled) {
        Store.setBool(c, "enabled", enabled);
        if (enabled) scheduleNext(c); else cancel(c);
    }
}
