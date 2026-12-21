package br.eder.envios;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Dispara o envio no horário marcado e reagenda para o dia seguinte (também depois de reiniciar). */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Auto.schedule(c);
        if (!"br.eder.envios.AUTO".equals(i.getAction())) return;
        int t = Math.max(0, Math.min(2, i.getIntExtra("turno", 0)));
        if (SendService.inst != null) SendService.inst.autoRun(false, t);
    }
}
