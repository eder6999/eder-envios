package br.eder.envios;

import android.accessibilityservice.AccessibilityService;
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
    private String pkg, msg;
    private int minS, maxS;
    private PowerManager.WakeLock wl;
    private String lastStatus = "Parado";
    private String why = "";
    private final List<String> failed = new ArrayList<>();

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!awaiting) return;
            tryClick();
            if (awaiting) h.postDelayed(this, 1500);
        }
    };

    @Override protected void onServiceConnected() { inst = this; }

    @Override public boolean onUnbind(Intent intent) { stopSending("Serviço desligado"); inst = null; return super.onUnbind(intent); }

    @Override public void onInterrupt() { }

    boolean isRunning() { return running; }
    String lastStatus() { return lastStatus; }

    void startSending(List<String[]> q, String message, int min, int max, String whatsappPkg) {
        if (running) return;
        queue = new ArrayList<>(q);
        msg = message == null ? "" : message;
        minS = Math.max(20, min);
        maxS = Math.max(minS + 5, max);
        pkg = whatsappPkg;
        idx = ok = fail = sinceBreak = 0;
        failed.clear();
        running = true;
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        try {
            //noinspection deprecation
            wl = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "envios:tela");
            wl.acquire(4 * 60 * 60 * 1000L);
        } catch (Exception ignored) { wl = null; }
        next();
    }

    void stopSending(String why) {
        running = false;
        awaiting = false;
        h.removeCallbacksAndMessages(null);
        if (wl != null && wl.isHeld()) wl.release();
        wl = null;
        report(why);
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
            Intent back = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            h.postDelayed(() -> { try { startActivity(back); } catch (Exception ignored) { } }, 1500);
            return;
        }
        String[] c = queue.get(idx);
        String text = msg.replace("{nome}", firstName(c[0])).trim();
        Uri img = ImgProvider.uri();
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("image/jpeg");
        i.setPackage(pkg);
        i.putExtra(Intent.EXTRA_STREAM, img);
        if (!text.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, text);
        i.putExtra("jid", c[1] + "@s.whatsapp.net");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        grantUriPermission(pkg, img, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        report("Enviando para " + c[0] + " (" + (idx + 1) + " de " + queue.size() + ")");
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
        if (awaiting) tryClick();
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
            st.markSent(queue.get(idx)[1]);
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
