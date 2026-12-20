package br.eder.envios;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Configurações e controle de quem já recebeu hoje. */
public class Store {
    final SharedPreferences p;

    Store(Context c) { p = c.getSharedPreferences("envios", Context.MODE_PRIVATE); }

    static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }

    /** Contato: [0] nome, [1] número só com dígitos (com 55). */
    List<String[]> contacts() {
        List<String[]> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("contacts", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new String[]{o.getString("n"), o.getString("p")});
            }
        } catch (Exception ignored) { }
        return out;
    }

    void saveContacts(List<String[]> list) {
        JSONArray a = new JSONArray();
        try {
            for (String[] c : list) a.put(new JSONObject().put("n", c[0]).put("p", c[1]));
        } catch (Exception ignored) { }
        p.edit().putString("contacts", a.toString()).apply();
    }

    String msg() { return p.getString("msg", "Bom dia, {nome}! Que Deus abençoe o seu dia."); }
    void saveMsg(String m) { p.edit().putString("msg", m).apply(); }

    int minS() { return p.getInt("min", 45); }
    int maxS() { return p.getInt("max", 120); }
    void saveDelays(int min, int max) { p.edit().putInt("min", min).putInt("max", max).apply(); }

    String pkg() { return p.getString("pkg", "com.whatsapp"); }
    void savePkg(String pkg) { p.edit().putString("pkg", pkg).apply(); }

    Set<String> sentToday() {
        if (!today().equals(p.getString("sentDate", ""))) return new HashSet<>();
        return new HashSet<>(p.getStringSet("sent", new HashSet<>()));
    }

    void markSent(String number) {
        Set<String> s = sentToday();
        s.add(number);
        p.edit().putString("sentDate", today()).putStringSet("sent", s).apply();
    }

    void clearToday() { p.edit().remove("sent").remove("sentDate").apply(); }

    /** Deixa só os dígitos e coloca o 55 do Brasil quando faltar. */
    static String normalize(String raw) {
        String d = raw.replaceAll("[^0-9]", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("0")) {
            d = d.substring(1);
            if ((d.length() == 12 || d.length() == 13) && !d.startsWith("55")) d = d.substring(2); // código da operadora
        }
        if (d.length() == 10 || d.length() == 11) d = "55" + d;
        return d;
    }
}
