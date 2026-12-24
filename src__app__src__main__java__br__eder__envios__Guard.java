package br.eder.envios;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Mantém o app vivo com uma notificação fixa (o Xiaomi quase não fecha apps assim)
 * e, se o usuário liberou pelo computador, religa sozinho a acessibilidade quando ela trava.
 */
public class Guard extends Service {

    static final String CH = "ativo";
    static final String ME = "br.eder.envios/br.eder.envios.SendService";
    static final String ME_SHORT = "br.eder.envios/.SendService";

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable check = new Runnable() {
        @Override public void run() {
            try { heal(Guard.this); } catch (Throwable ignored) { }
            h.postDelayed(this, 10 * 60 * 1000L);
        }
    };

    /* ---------------- notificação fixa ---------------- */

    static void start(Context c) {
        try {
            Intent i = new Intent(c, Guard.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Throwable ignored) { }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Crash.install(this);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null) {
            NotificationChannel ch = new NotificationChannel(CH, "Eder Envios ativo", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        Notification n = b.setSmallIcon(android.R.drawable.ic_menu_send)
                .setContentTitle("Eder Envios ativo")
                .setContentText("Pronto para os envios automáticos.")
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(1, n);
        } catch (Throwable e) {
            stopSelf();
            return;
        }
        // Sem verificação periódica: no modo leve a acessibilidade fica desligada de propósito.
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override public void onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy(); }

    @Override public IBinder onBind(Intent intent) { return null; }

    /* ---------------- acessibilidade ---------------- */

    /** A chave do Eder Envios está ligada nas configurações de Acessibilidade? */
    static boolean switchedOn(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && (s.contains(ME) || s.contains(ME_SHORT));
    }

    /** Ligada nas configurações, mas o serviço não está rodando: é o "está com problemas". */
    static boolean stuck(Context c) { return switchedOn(c) && SendService.inst == null; }

    /** O usuário rodou o comando no computador que libera o reparo automático? */
    static boolean canHeal(Context c) {
        return c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }

    /* ---------------- modo leve ---------------- */

    /** Modo leve: com a permissão do computador, a acessibilidade só fica ligada durante os envios. */
    static boolean light(Context c) { return canHeal(c); }

    private static String others(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        StringBuilder o = new StringBuilder();
        if (s != null) for (String part : s.split(":")) {
            if (part.isEmpty() || part.equals(ME) || part.equals(ME_SHORT)) continue;
            if (o.length() > 0) o.append(':');
            o.append(part);
        }
        return o.toString();
    }

    /** Liga a acessibilidade do app (desligando antes, caso esteja "com problemas"). */
    static void turnOn(Context c) {
        if (!canHeal(c) || SendService.inst != null) return;
        try {
            String without = others(c);
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, without);
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, without.isEmpty() ? ME : without + ":" + ME);
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, "1");
        } catch (Throwable ignored) { }
    }

    /** Desliga a acessibilidade do app, deixando o celular leve até o próximo envio. */
    static void turnOff(Context c) {
        if (!canHeal(c) || !switchedOn(c)) return;
        if (SendService.inst != null && SendService.inst.isRunning()) return;
        try {
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, others(c));
        } catch (Throwable ignored) { }
    }

    /** Garante a acessibilidade ligada e então roda a tarefa (espera até 15 segundos). */
    static void whenReady(Context c, Runnable task, Runnable failed) {
        if (SendService.inst != null) { task.run(); return; }
        if (!canHeal(c)) { failed.run(); return; }
        turnOn(c);
        final Handler hh = new Handler(Looper.getMainLooper());
        final int[] n = {0};
        hh.postDelayed(new Runnable() {
            @Override public void run() {
                if (SendService.inst != null) { task.run(); return; }
                if (++n[0] >= 15) { failed.run(); return; }
                hh.postDelayed(this, 1000);
            }
        }, 1000);
    }

    /** Desliga e liga a acessibilidade do app, como o usuário faria na mão. */
    static long lastHeal;
    static int healsThisHour;
    static long hourStart;

    static boolean heal(Context c) {
        if (!stuck(c) || !canHeal(c)) return false;
        // Limite: no máximo 1 reparo a cada 10 minutos e 3 por hora, para nunca ficar ligando e desligando sem parar.
        long now = System.currentTimeMillis();
        if (now - hourStart > 60 * 60 * 1000L) { hourStart = now; healsThisHour = 0; }
        if (now - lastHeal < 10 * 60 * 1000L || healsThisHour >= 3) return false;
        lastHeal = now;
        healsThisHour++;
        try {
            String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            StringBuilder others = new StringBuilder();
            if (s != null) for (String part : s.split(":")) {
                if (part.isEmpty() || part.equals(ME) || part.equals(ME_SHORT)) continue;
                if (others.length() > 0) others.append(':');
                others.append(part);
            }
            String without = others.toString();
            String with = without.isEmpty() ? ME : without + ":" + ME;
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, without);
            Thread.sleep(800);
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, with);
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, "1");
            Crash.note(c, "Acessibilidade religada automaticamente.");
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /* ---------------- registro de erros ---------------- */

    /** Guarda o último erro do app num arquivo, para mostrar na tela e descobrir a causa. */
    static class Crash {
        static boolean installed;

        static File file(Context c) { return new File(c.getFilesDir(), "erros.txt"); }

        static void install(Context c) {
            if (installed) return;
            installed = true;
            final Context app = c.getApplicationContext();
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                try (PrintWriter w = new PrintWriter(new FileWriter(file(app), false))) {
                    w.println(new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date()) + " – o app travou:");
                    e.printStackTrace(w);
                } catch (Throwable ignored) { }
                if (prev != null) prev.uncaughtException(t, e);
            });
        }

        static void note(Context c, String msg) {
            try (PrintWriter w = new PrintWriter(new FileWriter(new File(c.getFilesDir(), "avisos.txt"), false))) {
                w.println(new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date()) + " – " + msg);
            } catch (Throwable ignored) { }
        }

        static String read(Context c, String name) {
            File f = new File(c.getFilesDir(), name);
            if (!f.exists()) return "";
            try {
                byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
                String s = new String(b, java.nio.charset.StandardCharsets.UTF_8);
                return s.length() > 900 ? s.substring(0, 900) + "…" : s;
            } catch (Throwable e) {
                return "";
            }
        }
    }
}
