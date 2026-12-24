package br.eder.envios;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityWindowInfo;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Abre a conversa de cada contato com a imagem pronta e toca em "Enviar".
 * Só age enquanto um envio iniciado pelo usuário está em andamento.
 */
public class SendService extends AccessibilityService {

    public interface Listener { void onStatus(String status, int done, int total, boolean running); }

    static SendService inst;
    static Listener listener;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random();
    private List<String[]> queue = new ArrayList<>();
    private int idx, ok, fail, sinceBreak;
    private boolean running, awaiting;
    private String pkg, msg, msg2;
    private int minS, maxS;
    private PowerManager.WakeLock wl;
    private String lastStatus = "Parado";
    private String why = "";
    private boolean autoMode;
    private int turn;
    private final List<String> failed = new ArrayList<>();

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!awaiting) return;
            try { tryClick(); } catch (Throwable ignored) { }
            if (awaiting) h.postDelayed(this, 1500);
        }
    };

    @Override protected void onServiceConnected() {
        inst = this;
        Guard.Crash.install(this);
        Guard.start(this);
        listen(false);
    }

    /**
     * Fora do envio o serviço fica "dormindo": não recebe nenhum evento das outras telas,
     * para não pesar no celular. Só escuta quando está enviando.
     */
    void listen(boolean on) {
        try {
            android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) return;
            info.eventTypes = on ? (android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    | android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) : 0;
            info.notificationTimeout = on ? 200 : 1000;
            setServiceInfo(info);
        } catch (Throwable ignored) { }
    }

    @Override public boolean onUnbind(Intent intent) { stopSending("Serviço desligado"); inst = null; return super.onUnbind(intent); }

    @Override public void onInterrupt() { }

    boolean isRunning() { return running; }
    String lastStatus() { return lastStatus; }
    int turn() { return turn; }

    void startSending(int t, List<String[]> q, String message, String message2, int min, int max, String whatsappPkg) {
        if (running) return;
        turn = t;
        queue = new ArrayList<>(q);
        msg = message == null ? "" : message;
        msg2 = message2 == null ? "" : message2;
        minS = Math.max(20, min);
        maxS = Math.max(minS + 5, max);
        pkg = whatsappPkg;
        idx = ok = fail = sinceBreak = 0;
        failed.clear();
        running = true;
        listen(true);
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        try {
            //noinspection deprecation
            wl = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "envios:tela");
            wl.acquire(6 * 60 * 60 * 1000L);
        } catch (Exception ignored) { wl = null; }
        next();
    }

    void stopSending(String why) {
        running = false;
        listen(false);
        awaiting = false;
        h.removeCallbacksAndMessages(null);
        if (wl != null && wl.isHeld()) wl.release();
        wl = null;
        report(why);
        sleepLater();
    }

    /** No modo leve, desliga a acessibilidade alguns segundos depois de terminar. */
    private void sleepLater() {
        if (!Guard.light(this)) return;
        final Context app = getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> Guard.turnOff(app), 12000);
    }

    private void report(String s) {
        lastStatus = s;
        if (listener != null) listener.onStatus(s, idx, queue.size(), running);
    }

    private static String firstName(String full) {
        String t = full == null ? "" : full.trim();
        int sp = t.indexOf(' ');
        return sp > 0 ? t.substring(0, sp) : t;
    }

    private final Runnable timeout = () -> {
        if (!awaiting) return;
        awaiting = false;
        fail++;
        failed.add(queue.get(idx)[0] + " (" + (why.isEmpty() ? "o WhatsApp não abriu a conversa" : why) + ")");
        performGlobalAction(GLOBAL_ACTION_BACK);
        after(false);
    };

    private void next() {
        if (!running) return;
        if (idx >= queue.size()) {
            String s = "Concluído: " + ok + " enviados" + (fail > 0 ? ", " + fail + " com falha:\n" + android.text.TextUtils.join("\n", failed) : "");
            stopSending(s);
            if (autoMode) {
                autoMode = false;
                h.postDelayed(() -> { performGlobalAction(GLOBAL_ACTION_HOME); }, 2000);
                h.postDelayed(this::lockNow, 4000);
                return;
            }
            Intent back = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            h.postDelayed(() -> { try { startActivity(back); } catch (Exception ignored) { } }, 1500);
            return;
        }
        // Durante as pausas a tela pode apagar e bloquear: desbloqueia antes de seguir.
        if (needsUnlock()) {
            report("A tela bloqueou durante a pausa. Desbloqueando...");
            wakeScreen();
            h.postDelayed(() -> unlockThen(this::open, 0), 1500);
            return;
        }
        open();
    }

    private boolean needsUnlock() {
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return km.isKeyguardLocked() || !pm.isInteractive();
    }

    /** Abre a conversa do contato atual com a imagem certa. */
    private void open() {
        if (!running || idx >= queue.size()) return;
        String[] c = queue.get(idx);
        boolean isSpecial = c.length > 2 && "1".equals(c[2]);
        boolean specialImg = isSpecial && ImgProvider.special(this, turn).exists();
        boolean special = isSpecial;
        String text = (isSpecial ? msg2 : msg).replace("{nome}", firstName(c[0])).trim();
        Uri img = specialImg ? ImgProvider.specialUri(turn) : ImgProvider.uri(turn);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("image/jpeg");
        i.setPackage(pkg);
        i.putExtra(Intent.EXTRA_STREAM, img);
        if (!text.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, text);
        i.putExtra("jid", c[1] + "@s.whatsapp.net");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        grantUriPermission(pkg, img, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        report("Enviando para " + c[0] + (special ? " ⭐" : "") + " (" + (idx + 1) + " de " + queue.size() + ")");
        awaiting = true;
        why = "";
        try {
            startActivity(i);
        } catch (Exception e) {
            awaiting = false;
            stopSending("Não consegui abrir o WhatsApp: " + e.getMessage());
            return;
        }
        h.postDelayed(timeout, 35000);
        h.postDelayed(poll, 2500);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (!awaiting) return;
        try { tryClick(); } catch (Throwable ignored) { }
    }

    private void tryClick() {
        if (!awaiting) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        CharSequence rp = root.getPackageName();
        if (rp == null || !rp.toString().startsWith("com.whatsapp")) { why = "o WhatsApp não ficou na tela"; return; }
        AccessibilityNodeInfo btn = findSend(root);
        if (btn == null) { why = explain(root); return; }
        AccessibilityNodeInfo target = btn;
        while (target != null && !target.isClickable()) target = target.getParent();
        if (target == null) return;
        if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            awaiting = false;
            h.removeCallbacks(timeout);
            h.removeCallbacks(poll);
            ok++;
            Store st = new Store(this);
            st.markSent(turn, queue.get(idx)[1]);
            h.postDelayed(() -> {
                performGlobalAction(GLOBAL_ACTION_BACK);
                after(true);
            }, 2500);
        }
    }

    /** Tenta dizer em palavras por que o botão Enviar não apareceu. */
    private String explain(AccessibilityNodeInfo root) {
        String[] hints = {"não está no WhatsApp", "isn't on WhatsApp", "não usa o WhatsApp", "Convidar", "Invite"};
        for (String hnt : hints) {
            List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByText(hnt);
            if (l != null && !l.isEmpty()) return "esse número não tem WhatsApp";
        }
        List<AccessibilityNodeInfo> search = root.findAccessibilityNodeInfosByViewId(pkg + ":id/menuitem_search");
        if (search != null && !search.isEmpty()) return "o WhatsApp abriu a lista de conversas em vez do contato";
        return "não achei o botão Enviar";
    }

    private AccessibilityNodeInfo findSend(AccessibilityNodeInfo root) {
        String[] ids = {":id/send", ":id/send_btn", ":id/send_button"};
        for (String id : ids) {
            List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId(pkg + id);
            if (l != null && !l.isEmpty()) return l.get(0);
        }
        String[] labels = {"Enviar", "Send"};
        for (String lb : labels) {
            List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByText(lb);
            if (l == null) continue;
            for (AccessibilityNodeInfo n : l) {
                CharSequence d = n.getContentDescription();
                CharSequence t = n.getText();
                if ((d != null && lb.equalsIgnoreCase(d.toString().trim())) || (t != null && lb.equalsIgnoreCase(t.toString().trim()))) return n;
            }
        }
        return null;
    }

    /* ---------------- envio automático ---------------- */

    private void lockNow() {
        if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    private PowerManager.WakeLock wake;

    private void wakeScreen() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            //noinspection deprecation
            wake = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "envios:acordar");
            wake.acquire(60 * 1000L);
        } catch (Exception ignored) { }
    }

    /** No horário marcado (ou no teste): acende a tela, desbloqueia com o desenho e começa o envio. */
    void autoRun(boolean test, int t) {
        if (running) {
            // Outro turno ainda está enviando: tenta de novo daqui a 15 minutos.
            if (!test) h.postDelayed(() -> autoRun(false, t), 15 * 60 * 1000L);
            return;
        }
        Store st = new Store(this);
        List<String[]> q = st.queueToday(t);
        if (!test) {
            if (q.isEmpty()) { report(Store.TURN[t] + ": ninguém para enviar."); return; }
            if (!ImgProvider.file(this, t).exists()) { report(Store.TURN[t] + ": falta a imagem desse turno."); return; }
        }
        if (test) {
            report("Teste: bloqueando a tela. Não toque no celular...");
            lockNow();
        }
        h.postDelayed(() -> {
            wakeScreen();
            h.postDelayed(() -> unlockThen(() -> {
                if (test) {
                    report("Teste: desbloqueio funcionou!");
                    sleepLater();
                    Intent back = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { startActivity(back); } catch (Exception ignored) { }
                } else {
                    autoMode = true;
                    startSending(t, q, st.msg(t), st.msg2(t), st.minS(), st.maxS(), st.pkg());
                }
            }, 0), 1500);
        }, test ? 5000 : 500);
    }

    private void unlockThen(Runnable go, int attempt) {
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (!km.isKeyguardLocked()) { go.run(); return; }
        if (attempt >= 2) { unlockFailed("Não consegui desbloquear com o desenho. Envio parado."); return; }
        int[] seq = Auto.loadPattern(this);
        if (seq == null || seq.length < 4) { unlockFailed("A tela bloqueou e não há desenho nem PIN gravado. Envio parado."); return; }
        boolean pin = Auto.isPin(this);
        DisplayMetrics dm = new DisplayMetrics();
        ((WindowManager) getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        Path sw = new Path();
        sw.moveTo(dm.widthPixels / 2f, dm.heightPixels * 0.88f);
        sw.lineTo(dm.widthPixels / 2f, dm.heightPixels * 0.30f);
        gesture(sw, 350);
        if (pin) {
            h.postDelayed(() -> typePin(seq, 0, () -> h.postDelayed(() -> unlockThen(go, attempt + 1), 2500)), 1300);
            return;
        }
        h.postDelayed(() -> {
            Rect r = findPatternArea();
            if (r == null) { unlockFailed("Não achei a área do desenho na tela de bloqueio."); return; }
            Path p = new Path();
            for (int i = 0; i < seq.length; i++) {
                float x = r.left + r.width() * (seq[i] % 3 * 2 + 1) / 6f;
                float y = r.top + r.height() * (seq[i] / 3 * 2 + 1) / 6f;
                if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
            }
            gesture(p, 180L * seq.length + 200);
            h.postDelayed(() -> unlockThen(go, attempt + 1), 2500);
        }, 1300);
    }

    /** Toca nos números do teclado do PIN, um de cada vez, e depois no botão de confirmar (se existir). */
    private void typePin(int[] seq, int i, Runnable done) {
        if (i >= seq.length) {
            h.postDelayed(() -> {
                Rect ok = findKey(new String[]{"enter", "ok", "confirm", "done"}, new String[]{"OK", "Enter", "Entrar", "Confirmar", "Concluído", "Done"});
                if (ok != null) tap(ok);
                h.postDelayed(done, 600);
            }, 400);
            return;
        }
        String d = String.valueOf(seq[i]);
        Rect r = findKey(new String[]{"key" + d, "digit" + d, "num" + d, "number" + d, "_" + d}, new String[]{d});
        if (r == null) { unlockFailed("Não achei o teclado do PIN na tela de bloqueio."); return; }
        tap(r);
        h.postDelayed(() -> typePin(seq, i + 1, done), 280);
    }

    private void tap(Rect r) {
        Path p = new Path();
        p.moveTo(r.exactCenterX(), r.exactCenterY());
        gesture(p, 60);
    }

    /** Procura uma tecla do teclado de PIN pelo id (terminando com um dos ids) ou pelo texto exato. */
    private Rect findKey(String[] idEnds, String[] texts) {
        for (AccessibilityWindowInfo w : getWindows()) {
            Rect r = keyScan(w.getRoot(), idEnds, texts, 0);
            if (r != null) return r;
        }
        return null;
    }

    private Rect keyScan(AccessibilityNodeInfo n, String[] idEnds, String[] texts, int depth) {
        if (n == null || depth > 30) return null;
        String id = n.getViewIdResourceName();
        String idl = id == null ? "" : id.toLowerCase();
        boolean match = false;
        for (String e : idEnds) if (!idl.isEmpty() && idl.endsWith(e)) { match = true; break; }
        if (!match) {
            CharSequence t = n.getText(), cd = n.getContentDescription();
            String tt = t == null ? "" : t.toString().trim();
            String cc = cd == null ? "" : cd.toString().trim();
            for (String x : texts) if (x.equalsIgnoreCase(tt) || x.equalsIgnoreCase(cc)) { match = true; break; }
        }
        if (match) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (r.width() > 20 && r.height() > 20) return r;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            Rect r = keyScan(n.getChild(i), idEnds, texts, depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    private void unlockFailed(String m) {
        if (running) stopSending(m); else report(m);
    }

    private void gesture(Path p, long ms) {
        GestureDescription.Builder b = new GestureDescription.Builder();
        b.addStroke(new GestureDescription.StrokeDescription(p, 0, ms));
        dispatchGesture(b.build(), null, null);
    }

    /** Procura o quadro do desenho (os 9 pontos) na tela de bloqueio. */
    private Rect findPatternArea() {
        List<AccessibilityWindowInfo> ws = getWindows();
        for (AccessibilityWindowInfo w : ws) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null) continue;
            Rect r = scan(root, 0);
            if (r != null) return r;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        return root == null ? null : scan(root, 0);
    }

    private Rect scan(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 30) return null;
        String id = n.getViewIdResourceName();
        CharSequence cls = n.getClassName();
        if ((id != null && id.toLowerCase().contains("lockpattern")) || (cls != null && cls.toString().contains("LockPatternView"))) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (r.width() > 100 && r.height() > 100) return r;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            Rect r = scan(n.getChild(i), depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    /** Espera um tempo aleatório antes do próximo contato, com pausa longa a cada 10. */
    private void after(boolean sent) {
        idx++;
        sinceBreak++;
        if (!running) return;
        if (idx >= queue.size()) { next(); return; }
        int wait = minS + rnd.nextInt(maxS - minS + 1);
        if (sinceBreak >= 10) { wait += 240 + rnd.nextInt(121); sinceBreak = 0; }
        report((sent ? "Enviado. " : "Não confirmou o envio, pulando. ") + "Próximo em " + wait + " s (" + idx + " de " + queue.size() + ")");
        h.postDelayed(this::next, wait * 1000L);
    }
}
