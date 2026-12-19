package com.roconeo.discordtimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Scheduler.isEnabled(context)) return;

        // Primero reprogramar, para que nunca se rompa la cadena.
        Scheduler.scheduleNext(context);

        wakeScreen(context);

        Intent discord = context.getPackageManager().getLaunchIntentForPackage("com.discord");
        if (discord == null) return;
        discord.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(discord);
        } catch (Exception ignored) {
            // Sin permiso de "mostrar sobre otras apps" Android puede bloquearlo.
        }
    }

    /** Enciende la pantalla 90 s (cubre los 30 s de adelanto + el momento del token). */
    @SuppressWarnings("deprecation")
    private static void wakeScreen(Context context) {
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            PowerManager.WakeLock wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                            | PowerManager.ACQUIRE_CAUSES_WAKEUP
                            | PowerManager.ON_AFTER_RELEASE,
                    "discordtimer:wake");
            wl.acquire(90_000);
        } catch (Exception ignored) {
        }
    }
}
