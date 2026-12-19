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
import java.util.Random;
import java.util.regex.Pattern;

/**
 * Lee la pantalla de Discord. Cuando aparece un token nuevo ("Disappears en 5 minutos")
 * espera un tiempo al azar (5 a 120 s) y despues pulsa su boton Claim.
 */
public class ClaimService extends AccessibilityService {

    static volatile ClaimService instance;

    private static final String DISCORD = "com.discord";

    private static final long MIN_DELAY_MS = 5_000;
    private static final long MAX_DELAY_MS = 120_000;

    // Texto que parece una cuenta atras ("Disappears en 2 minutos", "en 30 segundos"...)
    private static final Pattern COUNTDOWN = Pattern.compile(
            "(?is)(disappears|desaparece|\\b(en|in)\\s+\\d+\\s+(minutos?|minutes?|segundos?|seconds?))");
    // Token recien aparecido: faltan 5 minutos
    private static final Pattern FRESH = Pattern.compile(
            "(?is)(\\b(en|in)\\s+5\\s+(minutos?|minutes?))");
    // Token que todavia no ha desaparecido (quedan 1-5 minutos o segundos)
    private static final Pattern ALIVE = Pattern.compile(
            "(?is)(\\b(en|in)\\s+[1-5]\\s+(minutos?|minutes?)|\\b(en|in)\\s+\\d+\\s+(segundos?|seconds?))");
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
    private final Random rnd = new Random();
    private boolean scanPending;
    private boolean pending;      // hay un clic programado
    private boolean awaiting;     // ya pulse y espero la respuesta del bot
    private int attempts;
    private int lossBase, winBase;
    private long cooldownUntil, lastClickAt, lastDumpAt, pendingDeadline;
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

    private final Runnable fireRunnable = new Runnable() {
        @Override public void run() {
            try {
                fire();
            } catch (Exception e) {
                pending = false;
                Store.log(ClaimService.this, hhmmss() + " Error al pulsar: " + e);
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
        handler.removeCallbacks(fireRunnable);
        pending = false;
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

    /** Lee Discord; si ve un token nuevo, programa el clic con retraso al azar. */
    private void scan() {
        List<N> nodes = readDiscord();
        if (nodes == null) return;

        long now = SystemClock.elapsedRealtime();
        String all = joinLower(nodes);

        if (awaiting) checkResult(all, now);

        if (!Store.bool(this, "claim", true) || pending || awaiting || now < cooldownUntil) return;

        List<N> buttons = findButtons(nodes);
        if (buttons.isEmpty()) return;

        if (now - lastDumpAt > 20_000) {
            lastDumpAt = now;
            Store.setDump(this, dump(nodes));
        }

        for (N b : buttons) {
            N cd = nearestCountdownAbove(nodes, b);
            if (cd != null && FRESH.matcher(cd.text).find()) {
                scheduleClick(now);
                return;
            }
        }
    }

    private void scheduleClick(long now) {
        long delay = MIN_DELAY_MS + (long) (rnd.nextDouble() * (MAX_DELAY_MS - MIN_DELAY_MS));
        pending = true;
        attempts = 0;
        pendingDeadline = now + delay + 90_000;
        Store.log(this, hhmmss() + " Token nuevo detectado: pulsare en " + (delay / 1000) + " s");
        handler.postDelayed(fireRunnable, delay);
    }

    /** Llega la hora elegida: busca el Claim del token mas reciente y lo pulsa. */
    private void fire() {
        long now = SystemClock.elapsedRealtime();
        List<N> nodes = readDiscord();
        N target = null;
        String all = "";
        if (nodes != null) {
            all = joinLower(nodes);
            for (N b : findButtons(nodes)) {
                N cd = nearestCountdownAbove(nodes, b);
                if (cd == null || !ALIVE.matcher(cd.text).find()) continue;
                // El token mas nuevo es el boton que esta mas abajo.
                if (target == null || b.r.top > target.r.top) target = b;
            }
        }
        if (target != null) {
            pending = false;
            click(target, all, now);
            return;
        }
        if (now < pendingDeadline) {
            // Discord no esta en primer plano o aun no se ve el boton: reintenta en 5 s.
            handler.postDelayed(fireRunnable, 5_000);
            return;
        }
        pending = false;
        awaiting = false;
        cooldownUntil = now + 100_000;
        Store.log(this, hhmmss() + " No encontre el boton Claim a tiempo");
    }

    private void click(N button, String all, long now) {
        lossBase = countOf(all, LOSS);
        winBase = countOf(all, WIN);
        boolean ok = button.info.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        attempts++;
        lastClickAt = now;
        awaiting = true;
        cooldownUntil = now + 100_000;
        Store.log(this, hhmmss() + " Claim pulsado (intento " + attempts + (ok ? ")" : ", el clic fallo)"));
    }

    private void checkResult(String all, long now) {
        if (now - lastClickAt > 60_000) {
            awaiting = false;
            attempts = 0;
            cooldownUntil = now + 100_000;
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
            // Sin respuesta tras 25 s: el clic pudo no registrarse; reintenta (maximo 3 veces).
            if (now - lastClickAt > 25_000 && attempts < 3 && !pending) {
                pending = true;
                pendingDeadline = now + 30_000;
                handler.postDelayed(fireRunnable, 1_000);
            }
        }
    }

    // ---------------------------------------------------------------- utilidades

    /** Nodos de texto de la ventana activa si es Discord; si no, null. */
    private List<N> readDiscord() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;
        CharSequence pkg = root.getPackageName();
        if (pkg == null || !DISCORD.contentEquals(pkg)) return null;
        List<N> nodes = new ArrayList<>();
        flatten(root, nodes, 0);
        return nodes;
    }

    private static String joinLower(List<N> nodes) {
        StringBuilder sb = new StringBuilder();
        for (N n : nodes) sb.append(n.text.toLowerCase(Locale.ROOT)).append('\n');
        return sb.toString();
    }

    private static List<N> findButtons(List<N> nodes) {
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
        return buttons;
    }

    /** Cuenta atras mas cercana POR ENCIMA del boton = la de su propio mensaje. */
    private static N nearestCountdownAbove(List<N> nodes, N button) {
        N nearest = null;
        for (N n : nodes) {
            if (n.text.length() > 600 && !FRESH.matcher(n.text).find()) continue;
            if (!COUNTDOWN.matcher(n.text).find()) continue;
            if (n.r.top > button.r.top) continue;
            if (nearest == null || n.r.top > nearest.r.top) nearest = n;
        }
        return nearest;
    }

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
