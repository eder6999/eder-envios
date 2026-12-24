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
        // Modo leve: liga a acessibilidade só agora, na hora do envio.
        final PendingResult pr = goAsync();
        Guard.whenReady(c,
                () -> { SendService.inst.autoRun(false, t); pr.finish(); },
                () -> { Guard.Crash.note(c, Store.TURN[t] + ": não enviou porque a acessibilidade não ligou."); pr.finish(); });
    }
}
