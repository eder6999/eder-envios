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
    List<String[]> contacts() { return load("contacts"); }

    /** Pessoas especiais: recebem outra foto e outra mensagem. */
    List<String[]> specials() { return load("contacts2"); }

    private List<String[]> load(String key) {
        List<String[]> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new String[]{o.getString("n"), o.getString("p")});
            }
        } catch (Exception ignored) { }
        return out;
    }

    void saveContacts(List<String[]> list) { save("contacts", list); }

    void saveSpecials(List<String[]> list) { save("contacts2", list); }

    private void save(String key, List<String[]> list) {
        JSONArray a = new JSONArray();
        try {
            for (String[] c : list) a.put(new JSONObject().put("n", c[0]).put("p", c[1]));
        } catch (Exception ignored) { }
        p.edit().putString(key, a.toString()).apply();
    }

    /** Turnos: 0 = bom dia, 1 = boa tarde, 2 = boa noite. O turno 0 usa as chaves antigas. */
    static final String[] TURN = {"Bom dia", "Boa tarde", "Boa noite"};
    static String k(String base, int t) { return t == 0 ? base : base + "_" + t; }

    private static final String[] MSG = {
            "Bom dia, {nome}! Que Deus abençoe o seu dia.",
            "Boa tarde, {nome}! Que Deus continue abençoando o seu dia.",
            "Boa noite, {nome}! Que Deus te dê uma noite de paz e descanso."};
    private static final String[] MSG2 = {
            "Bom dia, {nome}! Você é muito especial pra mim. Que Deus te abençoe hoje e sempre!",
            "Boa tarde, {nome}! Passando pra dizer que você é muito especial. Deus te abençoe!",
            "Boa noite, {nome}! Você é muito especial pra mim. Durma com os anjos!"};

    String msg(int t) { return p.getString(k("msg", t), MSG[t]); }
    void saveMsg(int t, String m) { p.edit().putString(k("msg", t), m).apply(); }

    String msg2(int t) { return p.getString(k("msg2", t), MSG2[t]); }
    void saveMsg2(int t, String m) { p.edit().putString(k("msg2", t), m).apply(); }

    /**
     * Fila de hoje: [0] nome, [1] número, [2] "1" se for pessoa especial.
     * Especiais vão primeiro; quem está nas duas listas recebe só a especial.
     */
    List<String[]> queueToday(int t) {
        Set<String> sent = sentToday(t);
        Set<String> seen = new HashSet<>();
        List<String[]> q = new ArrayList<>();
        for (String[] c : specials()) if (!sent.contains(c[1]) && seen.add(c[1])) q.add(new String[]{c[0], c[1], "1"});
        for (String[] c : contacts()) if (!sent.contains(c[1]) && seen.add(c[1])) q.add(new String[]{c[0], c[1], "0"});
        return q;
    }

    int minS() { return p.getInt("min", 45); }
    int maxS() { return p.getInt("max", 120); }
    void saveDelays(int min, int max) { p.edit().putInt("min", min).putInt("max", max).apply(); }

    String pkg() { return p.getString("pkg", "com.whatsapp"); }
    void savePkg(String pkg) { p.edit().putString("pkg", pkg).apply(); }

    Set<String> sentToday(int t) {
        if (!today().equals(p.getString(k("sentDate", t), ""))) return new HashSet<>();
        return new HashSet<>(p.getStringSet(k("sent", t), new HashSet<>()));
    }

    void markSent(int t, String number) {
        Set<String> s = sentToday(t);
        s.add(number);
        p.edit().putString(k("sentDate", t), today()).putStringSet(k("sent", t), s).apply();
    }

    void clearToday(int t) { p.edit().remove(k("sent", t)).remove(k("sentDate", t)).apply(); }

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
