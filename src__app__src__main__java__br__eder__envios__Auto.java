package br.eder.envios;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Calendar;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Horário do envio automático e o desenho de desbloqueio, guardado cifrado no cofre do Android. */
public class Auto {
    static final String ALIAS = "envios_desenho";

    static final int[] DEF_H = {6, 13, 19};

    static boolean on(Context c, int t) { return new Store(c).p.getBoolean(Store.k("autoOn", t), false); }
    static int hour(Context c, int t) { return new Store(c).p.getInt(Store.k("autoH", t), DEF_H[t]); }
    static int minute(Context c, int t) { return new Store(c).p.getInt(Store.k("autoM", t), 0); }

    static boolean anyOn(Context c) { return on(c, 0) || on(c, 1) || on(c, 2); }

    static void set(Context c, int t, boolean on, int h, int m) {
        new Store(c).p.edit().putBoolean(Store.k("autoOn", t), on).putInt(Store.k("autoH", t), h).putInt(Store.k("autoM", t), m).apply();
        schedule(c);
    }

    static void schedule(Context c) {
        for (int t = 0; t < 3; t++) schedule(c, t);
    }

    private static void schedule(Context c, int t) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(c, AlarmReceiver.class).setAction("br.eder.envios.AUTO").putExtra("turno", t);
        PendingIntent pi = PendingIntent.getBroadcast(c, 7 + t * 10, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        if (!on(c, t)) return;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour(c, t));
        cal.set(Calendar.MINUTE, minute(c, t));
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis() + 5000) cal.add(Calendar.DAY_OF_MONTH, 1);
        PendingIntent show = PendingIntent.getActivity(c, 8 + t * 10, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        try {
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(cal.getTimeInMillis(), show), pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
        }
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return kg.generateKey();
    }

    /** "pin" se o usuário gravou um PIN; senão é desenho. */
    static boolean isPin(Context c) { return "pin".equals(new Store(c).p.getString("patType", "desenho")); }

    static boolean savePin(Context c, String pin) {
        int[] d = new int[pin.length()];
        for (int i = 0; i < d.length; i++) d[i] = pin.charAt(i) - '0';
        boolean ok = savePattern(c, d);
        if (ok) new Store(c).p.edit().putString("patType", "pin").apply();
        return ok;
    }

    static boolean savePattern(Context c, int[] seq) {
        try {
            StringBuilder sb = new StringBuilder();
            for (int v : seq) sb.append(v);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key());
            byte[] enc = ci.doFinal(sb.toString().getBytes(StandardCharsets.UTF_8));
            String v = Base64.encodeToString(ci.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP);
            new Store(c).p.edit().putString("pat", v).putString("patType", "desenho").apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static int[] loadPattern(Context c) {
        try {
            String v = new Store(c).p.getString("pat", null);
            if (v == null) return null;
            String[] parts = v.split(":");
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            String s = new String(ci.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
            int[] out = new int[s.length()];
            for (int i = 0; i < s.length(); i++) out[i] = s.charAt(i) - '0';
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    static boolean hasPattern(Context c) { return new Store(c).p.contains("pat"); }

    static void clearPattern(Context c) { new Store(c).p.edit().remove("pat").remove("patType").apply(); }
}
