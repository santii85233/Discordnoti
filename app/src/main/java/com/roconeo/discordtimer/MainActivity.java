package com.roconeo.discordtimer;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {

    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(pad, pad, pad, pad);

        status = new TextView(this);
        status.setTextSize(16);
        root.addView(status);

        root.addView(button("Activar", v -> {
            Scheduler.setEnabled(this, true);
            refresh();
        }));
        root.addView(button("Desactivar", v -> {
            Scheduler.setEnabled(this, false);
            refresh();
        }));
        root.addView(button("1) Permitir mostrar sobre otras apps", v -> startActivity(
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())))));
        root.addView(button("2) Sin restricciones de bateria", v -> startActivity(
                new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())))));

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private Button button(String text, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(l);
        return b;
    }

    private void refresh() {
        boolean overlay = Settings.canDrawOverlays(this);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean battery = pm.isIgnoringBatteryOptimizations(getPackageName());
        boolean discord = getPackageManager().getLaunchIntentForPackage("com.discord") != null;

        status.setText(
                "Abre Discord en cada multiplo de 5 minutos (:00, :05, :10...)\n\n"
                + "Estado: " + (Scheduler.isEnabled(this) ? "ACTIVO" : "apagado") + "\n"
                + "Discord instalado: " + (discord ? "si" : "NO") + "\n"
                + "Mostrar sobre otras apps: " + (overlay ? "si" : "NO (necesario)") + "\n"
                + "Bateria sin restricciones: " + (battery ? "si" : "no (recomendado)") + "\n");
    }
}
