package com.roconeo.discordtimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Scheduler.isEnabled(context)) return;

        // Primero reprogramar, para que nunca se rompa la cadena.
        Scheduler.scheduleNext(context);

        Intent discord = context.getPackageManager().getLaunchIntentForPackage("com.discord");
        if (discord == null) return;
        discord.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(discord);
        } catch (Exception ignored) {
            // Sin permiso de "mostrar sobre otras apps" Android puede bloquearlo.
        }
    }
}
