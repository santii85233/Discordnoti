package com.roconeo.discordtimer;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private TextView status, log;
    private Button btnOpen, btnClaim, btnNight;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        status = new TextView(this);
        status.setTextSize(15);
        root.addView(status);

        btnClaim = button(v -> {
            Store.setBool(this, "claim", !Store.bool(this, "claim", true));
            refresh();
        });
        root.addView(btnClaim);

        btnNight = button(v -> {
            Store.setBool(this, "night", !Store.bool(this, "night", false));
            if (ClaimService.instance != null) {
                ClaimService.instance.applyNightMode();
            } else if (Store.bool(this, "night", false)) {
                toast("Primero activa el servicio en Accesibilidad");
            }
            refresh();
        });
        root.addView(btnNight);

        btnOpen = button(v -> {
            Scheduler.setEnabled(this, !Scheduler.isEnabled(this));
            refresh();
        });
        root.addView(btnOpen);

        root.addView(button("A) Abrir ajustes de Accesibilidad", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        root.addView(button("B) Permitir mostrar sobre otras apps", v -> startActivity(
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())))));
        root.addView(button("C) Sin restricciones de bateria", v -> startActivity(
                new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())))));
        root.addView(button("Copiar diagnostico (pantalla de Discord)", v -> {
            String d = Store.dump(this);
            if (d.isEmpty()) {
                toast("Aun no hay diagnostico: deja Discord abierto en el canal del bot");
                return;
            }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("diagnostico", d));
            toast("Diagnostico copiado");
        }));

        TextView title = new TextView(this);
        title.setText("\nRegistro (lo mas nuevo arriba):");
        title.setTextSize(14);
        root.addView(title);

        log = new TextView(this);
        log.setTextSize(13);
        log.setTypeface(android.graphics.Typeface.MONOSPACE);
        root.addView(log);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        handler.post(tick);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    private Button button(View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = button(l);
        b.setText(text);
        return b;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private static String yn(boolean b) { return b ? "SI" : "NO"; }

    private void refresh() {
        boolean service = ClaimService.instance != null;
        boolean overlay = Settings.canDrawOverlays(this);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean battery = pm.isIgnoringBatteryOptimizations(getPackageName());
        boolean discord = getPackageManager().getLaunchIntentForPackage("com.discord") != null;

        status.setText(
                "Pulsa Claim solo cuando el token dice \"Disappears en 5 minutos\".\n\n"
                + "Servicio de accesibilidad activo: " + (service ? "SI" : "NO  -> paso A") + "\n"
                + "Discord instalado: " + yn(discord) + "\n"
                + "Mostrar sobre otras apps: " + (overlay ? "SI" : "NO  -> paso B") + "\n"
                + "Bateria sin restricciones: " + (battery ? "SI" : "no  -> paso C (recomendado)") + "\n");

        btnClaim.setText("Auto-Claim: " + (Store.bool(this, "claim", true) ? "ENCENDIDO" : "apagado")
                + "  (toca para cambiar)");
        btnNight.setText("Modo noche (pantalla siempre encendida, max 10 h): "
                + (Store.bool(this, "night", false) ? "ENCENDIDO" : "apagado"));
        btnOpen.setText("Abrir Discord antes de cada :00/:05/:10...: "
                + (Scheduler.isEnabled(this) ? "ENCENDIDO" : "apagado"));

        log.setText(Store.logNewestFirst(this));
    }
}
