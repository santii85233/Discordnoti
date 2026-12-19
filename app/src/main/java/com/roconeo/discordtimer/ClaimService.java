package com.roconeo.discordtimer;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Lee la pantalla de Discord y, cuando aparece un token nuevo
 * ("Disappears en 5 minutos"), pulsa su boton Claim.
 */
public class ClaimService extends AccessibilityService {

    static volatile ClaimService instance;

    private static final String DISCORD = "com.discord";

    // Texto que parece una cuenta atras ("Disappears en 2 minutos", "en 30 segundos"...)
    private static final Pattern COUNTDOWN = Pattern.compile(
            "(?is)(disappears|desaparece|\\b(en|in)\\s+\\d+\\s+(minutos?|minutes?|segundos?|seconds?))");
    // Token recien aparecido: faltan 5 minutos
    private static final Pattern FRESH = Pattern.compile(
            "(?is)(\\b(en|in)\\s+5\\s+(minutos?|minutes?))");
    private static final Pattern CLAIM = Pattern.compile("(?i)\\b(claim|reclamar)\\b");

    private static final String[] LOSS = {"not this time", "stay in the chat"};
    private static final String[] WIN = {"congrat", "you won", "you win", "winner", "ganaste", "felicit"};

    private static final class N {
        final AccessibilityNodeInfo info;
        final String text;
        final Rect r = new Rect();
        N(AccessibilityNodeInfo info, String text) { this.info = info; this.text = text; }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean scanPending;
    private boolean awaiting;
    private int attempts;
    private int lossBase, winBase;
    private long cooldownUntil, lastClickAt, lastDumpAt;
    private PowerManager.WakeLock nightLock;

    private final Runnable scanRunnable = new Runnable() {
        @Override public void run() {
            scanPending = false;
            try {
                scan();
            } catch (Exception e) {
                Store.log(ClaimService.this, hhmmss() + " Error: " + e);
            }
        }
    };

    // ---------------------------------------------------------------- ciclo de vida

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Store.log(this, hhmmss() + " Servicio de accesibilidad conectado");
        applyNightMode();
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        instance = null;
        releaseNightLock();
        return super.onUnbind(intent);
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Agrupa avisos: como mucho un escaneo cada 250 ms.
        if (!scanPending) {
            scanPending = true;
            handler.postDelayed(scanRunnable, 250);
        }
    }

    // ---------------------------------------------------------------- modo noche

    /** Mantiene la pantalla encendida (tenue) mientras el modo noche este activo. Maximo 10 h. */
    @SuppressWarnings("deprecation")
    void applyNightMode() {
        if (Store.bool(this, "night", false)) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (nightLock == null) {
                nightLock = pm.newWakeLock(
                        PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                        "discordtimer:night");
                nightLock.setReferenceCounted(false);
            }
            nightLock.acquire(10L * 60 * 60 * 1000);
        } else {
            releaseNightLock();
        }
    }

    private void releaseNightLock() {
        if (nightLock != null && nightLock.isHeld()) nightLock.release();
    }

    // ---------------------------------------------------------------- escaneo

    private void scan() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        CharSequence pkg = root.getPackageName();
        if (pkg == null || !DISCORD.contentEquals(pkg)) return;

        long now = SystemClock.elapsedRealtime();
        List<N> nodes = new ArrayList<>();
        flatten(root, nodes, 0);

        StringBuilder sb = new StringBuilder();
        for (N n : nodes) sb.append(n.text.toLowerCase(Locale.ROOT)).append('\n');
        String all = sb.toString();

        if (awaiting) checkResult(all, now);

        if (!Store.bool(this, "claim", true) || now < cooldownUntil) return;

        // Botones Claim
        List<N> buttons = new ArrayList<>();
        List<AccessibilityNodeInfo> seen = new ArrayList<>();
        for (N n : nodes) {
            if (n.text.length() <= 24 && CLAIM.matcher(n.text).find()) {
                AccessibilityNodeInfo c = clickableSelfOrAncestor(n.info);
                if (c != null && !seen.contains(c)) {
                    seen.add(c);
                    N b = new N(c, n.text);
                    c.getBoundsInScreen(b.r);
                    buttons.add(b);
                }
            }
        }
        if (buttons.isEmpty()) return;

        if (now - lastDumpAt > 20_000) {
            lastDumpAt = now;
            Store.setDump(this, dump(nodes));
        }

        for (N b : buttons) {
            // Cuenta atras mas cercana POR ENCIMA de este boton = la de su propio mensaje.
            N nearest = null;
            for (N n : nodes) {
                if (n.text.length() > 600 && !FRESH.matcher(n.text).find()) continue;
                if (!COUNTDOWN.matcher(n.text).find()) continue;
                if (n.r.top > b.r.top) continue;
                if (nearest == null || n.r.top > nearest.r.top) nearest = n;
            }
            if (nearest != null && FRESH.matcher(nearest.text).find()) {
                click(b, all, now);
                return;
            }
        }
    }

    private void click(N button, String all, long now) {
        lossBase = countOf(all, LOSS);
        winBase = countOf(all, WIN);
        boolean ok = button.info.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        attempts++;
        lastClickAt = now;
        awaiting = true;
        cooldownUntil = now + 12_000;
        Store.log(this, hhmmss() + " Claim pulsado (intento " + attempts + (ok ? ")" : ", el clic fallo)"));
        if (attempts >= 3) {
            attempts = 0;
            cooldownUntil = now + 120_000;
        }
    }

    private void checkResult(String all, long now) {
        if (now - lastClickAt > 60_000) {
            awaiting = false;
            Store.log(this, hhmmss() + " Sin respuesta visible del bot");
            return;
        }
        int loss = countOf(all, LOSS);
        int win = countOf(all, WIN);
        if (win > winBase) {
            awaiting = false;
            attempts = 0;
            cooldownUntil = now + 100_000;
            Store.log(this, hhmmss() + " *** POSIBLE PREMIO *** revisa Discord");
            Notifier.win(this, "Posible premio en Discord",
                    "Respuesta del bot distinta a 'Not this time'. Abre Discord y revisalo.");
        } else if (loss > lossBase) {
            awaiting = false;
            attempts = 0;
            cooldownUntil = now + 100_000;
            Store.log(this, hhmmss() + " Intentado: sin suerte (Not this time)");
        } else {
            if (loss < lossBase) lossBase = loss;
            if (win < winBase) winBase = win;
        }
    }

    // ---------------------------------------------------------------- utilidades

    private void flatten(AccessibilityNodeInfo n, List<N> out, int depth) {
        if (n == null || depth > 60 || out.size() > 2500) return;
        StringBuilder sb = new StringBuilder();
        if (n.getText() != null) sb.append(n.getText());
        if (n.getContentDescription() != null) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(n.getContentDescription());
        }
        if (sb.length() > 0) {
            N x = new N(n, sb.toString());
            n.getBoundsInScreen(x.r);
            out.add(x);
        }
        int count = n.getChildCount();
        for (int i = 0; i < count; i++) flatten(n.getChild(i), out, depth + 1);
    }

    private static AccessibilityNodeInfo clickableSelfOrAncestor(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo cur = n;
        for (int i = 0; i < 4 && cur != null; i++) {
            if (cur.isClickable() && cur.isEnabled()) return cur;
            cur = cur.getParent();
        }
        return null;
    }

    private static int countOf(String hay, String[] needles) {
        int c = 0;
        for (String needle : needles) {
            int i = 0;
            while ((i = hay.indexOf(needle, i)) >= 0) {
                c++;
                i += needle.length();
            }
        }
        return c;
    }

    private static String dump(List<N> nodes) {
        StringBuilder sb = new StringBuilder();
        for (N n : nodes) {
            String t = n.text.replace('\n', ' ');
            if (t.length() > 140) t = t.substring(0, 140) + "...";
            sb.append('[').append(n.r.top).append("] ")
                    .append(n.info.isClickable() ? "CLICK " : "")
                    .append(n.info.getClassName()).append(": ").append(t).append('\n');
            if (sb.length() > 9000) break;
        }
        return sb.toString();
    }

    private static String hhmmss() {
        return new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
    }
}
