package com.roconeo.discordtimer;

import android.content.Context;
import android.content.SharedPreferences;

/** Ajustes, registro de eventos y ultimo diagnostico. */
final class Store {

    private static final int MAX_LOG_LINES = 60;

    private Store() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("prefs", Context.MODE_PRIVATE);
    }

    static boolean bool(Context c, String key, boolean def) {
        return p(c).getBoolean(key, def);
    }

    static void setBool(Context c, String key, boolean v) {
        p(c).edit().putBoolean(key, v).apply();
    }

    static synchronized void log(Context c, String line) {
        String cur = p(c).getString("log", "");
        String[] old = cur.isEmpty() ? new String[0] : cur.split("\n");
        StringBuilder sb = new StringBuilder();
        int from = Math.max(0, old.length - (MAX_LOG_LINES - 1));
        for (int i = from; i < old.length; i++) sb.append(old[i]).append('\n');
        sb.append(line);
        p(c).edit().putString("log", sb.toString()).apply();
    }

    /** Registro con lo mas nuevo arriba. */
    static String logNewestFirst(Context c) {
        String cur = p(c).getString("log", "");
        if (cur.isEmpty()) return "(sin eventos todavia)";
        String[] a = cur.split("\n");
        StringBuilder sb = new StringBuilder();
        for (int i = a.length - 1; i >= 0; i--) sb.append(a[i]).append('\n');
        return sb.toString();
    }

    static void setDump(Context c, String dump) {
        p(c).edit().putString("dump", dump).apply();
    }

    static String dump(Context c) {
        return p(c).getString("dump", "");
    }
}
