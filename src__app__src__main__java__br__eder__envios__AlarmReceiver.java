package br.eder.envios;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Dispara o envio no horário marcado e reagenda para o dia seguinte (também depois de reiniciar). */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Guard.Crash.install(c);
        Auto.schedule(c);
        Guard.start(c);
        if (!"br.eder.envios.AUTO".equals(i.getAction())) return;
        int t = Math.max(0, Math.min(2, i.getIntExtra("turno", 0)));
        if (SendService.inst != null) { SendService.inst.autoRun(false, t); return; }
        // A acessibilidade travou: tenta religar e espera ela voltar antes de enviar.
        Guard.heal(c);
        final PendingResult pr = goAsync();
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final int[] tries = {0};
        h.postDelayed(new Runnable() {
            @Override public void run() {
                if (SendService.inst != null) { SendService.inst.autoRun(false, t); pr.finish(); return; }
                if (++tries[0] >= 6) { Guard.Crash.note(c, Store.TURN[t] + ": não enviou porque a acessibilidade estava desligada."); pr.finish(); return; }
                h.postDelayed(this, 1500);
            }
        }, 1500);
    }
}
