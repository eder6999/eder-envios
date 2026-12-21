package br.eder.envios;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {

    static final int PICK_IMG = 1, PERM_CONTACTS = 2;
    static final int BG = Color.parseColor("#FFF8EE"), INK = Color.parseColor("#2B2118"), SOFT = Color.parseColor("#6B5A4A"),
            ACC = Color.parseColor("#E8772E"), OK = Color.parseColor("#1F8A4C"), CARD = Color.WHITE, LINE = Color.parseColor("#F0E2CF");

    Store st;
    ImageView preview;
    TextView imgInfo, accInfo, contactsInfo, status;
    EditText msgEdit, minEdit, maxEdit;
    Button accBtn, startBtn, timeBtn;
    TextView autoInfo;
    Switch autoSw;
    int dp;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        st = new Store(this);
        dp = (int) getResources().getDisplayMetrics().density;
        buildUi();
        handleShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShare(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SendService.listener = (s, done, total, running) -> runOnUiThread(() -> showStatus(s, running));
        Auto.schedule(this);
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveFields();
    }

    /* ---------------- interface ---------------- */

    TextView text(String s, int sizeSp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    Button button(String s, int bg, int fg) {
        Button bt = new Button(this);
        bt.setText(s);
        bt.setAllCaps(false);
        bt.setTextSize(16);
        bt.setTextColor(fg);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(12 * dp);
        bt.setBackground(d);
        bt.setMinHeight(52 * dp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = 8 * dp;
        bt.setLayoutParams(lp);
        return bt;
    }

    LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(16 * dp, 14 * dp, 16 * dp, 14 * dp);
        GradientDrawable d = new GradientDrawable();
        d.setColor(CARD);
        d.setCornerRadius(16 * dp);
        d.setStroke(dp, LINE);
        c.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 12 * dp;
        c.setLayoutParams(lp);
        c.addView(text(title, 17, true, INK));
        parent.addView(c);
        return c;
    }

    EditText edit(String value, boolean number) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextSize(16);
        e.setTextColor(INK);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(16 * dp, 28 * dp, 16 * dp, 32 * dp);
        sv.addView(root);

        root.addView(text("Eder Envios", 26, true, INK));
        TextView sub = text("Manda a imagem do dia para cada contato, no privado, com pausas entre um e outro.", 15, false, SOFT);
        sub.setPadding(0, 4 * dp, 0, 16 * dp);
        root.addView(sub);

        LinearLayout c1 = card(root, "1. Permissão");
        accInfo = text("", 15, false, SOFT);
        c1.addView(accInfo);
        accBtn = button("Ativar em Acessibilidade", Color.parseColor("#FDF0DC"), Color.parseColor("#B4531A"));
        accBtn.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        c1.addView(accBtn);

        LinearLayout c2 = card(root, "2. Imagem do dia");
        imgInfo = text("", 15, false, SOFT);
        c2.addView(imgInfo);
        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight(320 * dp);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER_HORIZONTAL;
        plp.topMargin = 8 * dp;
        preview.setLayoutParams(plp);
        c2.addView(preview);
        Button pick = button("Escolher imagem da galeria", Color.parseColor("#FDF0DC"), Color.parseColor("#B4531A"));
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(i, PICK_IMG);
        });
        c2.addView(pick);

        LinearLayout c3 = card(root, "3. Mensagem junto da imagem");
        c3.addView(text("Use {nome} para colocar o primeiro nome da pessoa. Pode deixar em branco.", 14, false, SOFT));
        msgEdit = edit(st.msg(), false);
        c3.addView(msgEdit);

        LinearLayout c4 = card(root, "4. Contatos");
        contactsInfo = text("", 15, false, SOFT);
        c4.addView(contactsInfo);
        Button pc = button("Escolher contatos", Color.parseColor("#FDF0DC"), Color.parseColor("#B4531A"));
        pc.setOnClickListener(v -> askContacts());
        c4.addView(pc);
        Button reset = button("Liberar para enviar de novo hoje", Color.TRANSPARENT, Color.parseColor("#B4531A"));
        reset.setOnClickListener(v -> { st.clearToday(); refresh(); toast("Pronto, todos podem receber de novo hoje."); });
        c4.addView(reset);

        LinearLayout c5 = card(root, "5. Segurança");
        c5.addView(text("Tempo aleatório entre um envio e outro (segundos). A cada 10 envios o app faz uma pausa extra de 4 a 6 minutos.", 14, false, SOFT));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        minEdit = edit(String.valueOf(st.minS()), true);
        maxEdit = edit(String.valueOf(st.maxS()), true);
        TextView de = text("de ", 15, false, INK), ate = text("  até ", 15, false, INK);
        row.addView(de);
        row.addView(minEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(ate);
        row.addView(maxEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setGravity(Gravity.CENTER_VERTICAL);
        c5.addView(row);
        RadioGroup rg = new RadioGroup(this);
        RadioButton r1 = new RadioButton(this), r2 = new RadioButton(this);
        r1.setText("WhatsApp");
        r2.setText("WhatsApp Business");
        r1.setId(View.generateViewId());
        r2.setId(View.generateViewId());
        rg.addView(r1);
        rg.addView(r2);
        rg.check("com.whatsapp.w4b".equals(st.pkg()) ? r2.getId() : r1.getId());
        rg.setOnCheckedChangeListener((g, id) -> st.savePkg(id == r2.getId() ? "com.whatsapp.w4b" : "com.whatsapp"));
        c5.addView(rg);

        LinearLayout c6 = card(root, "6. Envio automático");
        c6.addView(text("No horário marcado o app acende a tela, desbloqueia com o seu desenho, envia para a lista e bloqueia de novo. Deixe o celular no carregador.", 14, false, SOFT));
        autoInfo = text("", 15, true, SOFT);
        autoInfo.setPadding(0, 8 * dp, 0, 0);
        c6.addView(autoInfo);
        autoSw = new Switch(this);
        autoSw.setText("Ligar envio automático");
        autoSw.setTextSize(16);
        autoSw.setMinHeight(48 * dp);
        autoSw.setChecked(Auto.on(this));
        autoSw.setOnCheckedChangeListener((v, on) -> {
            if (on && !Auto.hasPattern(this)) { toast("Grave o seu desenho primeiro."); v.setChecked(false); return; }
            Auto.set(this, on, Auto.hour(this), Auto.minute(this));
            refresh();
        });
        c6.addView(autoSw);
        timeBtn = button("", Color.parseColor("#FDF0DC"), Color.parseColor("#B4531A"));
        timeBtn.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> { Auto.set(this, Auto.on(this), hh, mm); refresh(); }, Auto.hour(this), Auto.minute(this), true).show());
        c6.addView(timeBtn);
        Button rec = button("Gravar meu desenho", Color.parseColor("#FDF0DC"), Color.parseColor("#B4531A"));
        rec.setOnClickListener(v -> recordPattern());
        c6.addView(rec);
        Button test = button("Testar desbloqueio agora", Color.parseColor("#FDF0DC"), Color.parseColor("#B4531A"));
        test.setOnClickListener(v -> {
            if (SendService.inst == null) { toast("Ative a Acessibilidade primeiro (passo 1)."); return; }
            if (!Auto.hasPattern(this)) { toast("Grave o seu desenho primeiro."); return; }
            new AlertDialog.Builder(this).setTitle("Testar desbloqueio")
                    .setMessage("O app vai bloquear a tela, esperar 5 segundos e tentar desbloquear com o seu desenho. Não toque no celular durante o teste.")
                    .setPositiveButton("Testar", (d, w) -> SendService.inst.autoRun(true))
                    .setNegativeButton("Cancelar", null).show();
        });
        c6.addView(test);
        Button perms = button("Liberar o app no Xiaomi (bateria e início automático)", Color.TRANSPARENT, Color.parseColor("#B4531A"));
        perms.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        c6.addView(perms);
        Button del = button("Apagar meu desenho", Color.TRANSPARENT, Color.parseColor("#B3261E"));
        del.setOnClickListener(v -> { Auto.clearPattern(this); Auto.set(this, false, Auto.hour(this), Auto.minute(this)); autoSw.setChecked(false); refresh(); toast("Desenho apagado."); });
        c6.addView(del);

        status = text("", 15, true, INK);
        status.setPadding(4 * dp, 4 * dp, 4 * dp, 4 * dp);
        root.addView(status);
        startBtn = button("Iniciar envio", OK, Color.WHITE);
        startBtn.setOnClickListener(v -> toggle());
        root.addView(startBtn);
        TextView tip = text("Durante o envio, deixe o celular desbloqueado, carregando e sem mexer. Ele vai abrir o WhatsApp sozinho para cada pessoa.", 14, false, SOFT);
        tip.setPadding(4 * dp, 10 * dp, 4 * dp, 0);
        root.addView(tip);

        setContentView(sv);
    }

    void refresh() {
        boolean acc = SendService.inst != null;
        accInfo.setText(acc ? "Ativada. Tudo certo." : "Desligada. Toque abaixo, procure \"Eder Envios\" e ative.");
        accInfo.setTextColor(acc ? OK : Color.parseColor("#B3261E"));
        accBtn.setVisibility(acc ? View.GONE : View.VISIBLE);

        File f = ImgProvider.file(this);
        if (f.exists() && f.length() > 0) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 3;
            Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            preview.setImageBitmap(bm);
            imgInfo.setText("Imagem pronta. No app de bom dia, toque em Enviar e escolha \"Eder Envios\" para trocar.");
        } else {
            preview.setImageDrawable(null);
            imgInfo.setText("Nenhuma imagem ainda. No app de bom dia, toque em Enviar e escolha \"Eder Envios\", ou escolha da galeria.");
        }

        List<String[]> cs = st.contacts();
        Set<String> sent = st.sentToday();
        int pend = 0;
        for (String[] c : cs) if (!sent.contains(c[1])) pend++;
        contactsInfo.setText(cs.size() + " contatos escolhidos. " + (cs.size() - pend) + " já receberam hoje, " + pend + " faltam.");

        String hm = String.format(java.util.Locale.US, "%02d:%02d", Auto.hour(this), Auto.minute(this));
        timeBtn.setText("Horário: " + hm);
        autoInfo.setText((Auto.hasPattern(this) ? "Desenho gravado. " : "Desenho ainda não gravado. ") + (Auto.on(this) ? "Ligado: envia todo dia às " + hm + "." : "Desligado."));
        autoInfo.setTextColor(Auto.on(this) ? OK : SOFT);

        boolean running = SendService.inst != null && SendService.inst.isRunning();
        showStatus(SendService.inst != null ? SendService.inst.lastStatus() : "", running);
    }

    void showStatus(String s, boolean running) {
        status.setText(s == null ? "" : s);
        startBtn.setText(running ? "Parar envio" : "Iniciar envio");
        GradientDrawable d = new GradientDrawable();
        d.setColor(running ? Color.parseColor("#B3261E") : OK);
        d.setCornerRadius(12 * dp);
        startBtn.setBackground(d);
        if (!running && contactsInfo != null) {
            List<String[]> cs = st.contacts();
            Set<String> sent = st.sentToday();
            int pend = 0;
            for (String[] c : cs) if (!sent.contains(c[1])) pend++;
            contactsInfo.setText(cs.size() + " contatos escolhidos. " + (cs.size() - pend) + " já receberam hoje, " + pend + " faltam.");
        }
    }

    void saveFields() {
        st.saveMsg(msgEdit.getText().toString());
        int mn = parse(minEdit, 45), mx = parse(maxEdit, 120);
        if (mn < 20) mn = 20;
        if (mx < mn + 5) mx = mn + 5;
        st.saveDelays(mn, mx);
    }

    int parse(EditText e, int def) {
        try { return Integer.parseInt(e.getText().toString().trim()); } catch (Exception ex) { return def; }
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    /* ---------------- envio ---------------- */

    void toggle() {
        SendService s = SendService.inst;
        if (s == null) { toast("Ative a permissão de Acessibilidade primeiro (passo 1)."); return; }
        if (s.isRunning()) { s.stopSending("Envio parado por você."); return; }
        saveFields();
        File f = ImgProvider.file(this);
        if (!f.exists() || f.length() == 0) { toast("Escolha a imagem do dia primeiro (passo 2)."); return; }
        List<String[]> q = new ArrayList<>();
        Set<String> sent = st.sentToday();
        for (String[] c : st.contacts()) if (!sent.contains(c[1])) q.add(c);
        if (q.isEmpty()) { toast("Ninguém para enviar: todos já receberam hoje ou não há contatos escolhidos."); return; }
        String pkg = st.pkg();
        if (getPackageManager().getLaunchIntentForPackage(pkg) == null) { toast("Não encontrei esse WhatsApp instalado. Confira no passo 5."); return; }
        int avg = (st.minS() + st.maxS()) / 2;
        int mins = (q.size() * (avg + 8) + (q.size() / 10) * 300) / 60;
        new AlertDialog.Builder(this)
                .setTitle("Começar o envio?")
                .setMessage("Vai mandar para " + q.size() + " contatos, um de cada vez. Leva mais ou menos " + mins + " minutos.\n\nDeixe o celular desbloqueado e carregando. Para parar, volte aqui e toque em Parar envio.")
                .setPositiveButton("Começar", (d, w) -> s.startSending(q, st.msg(), st.minS(), st.maxS(), pkg))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /* ---------------- desenho ---------------- */

    void recordPattern() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(16 * dp, 8 * dp, 16 * dp, 0);
        TextView info = text("Desenhe o mesmo padrão que você usa para desbloquear o celular.", 15, false, INK);
        box.addView(info);
        PatternView pv = new PatternView(this);
        box.addView(pv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Gravar desenho").setView(box).setNegativeButton("Cancelar", null).create();
        final int[][] first = {null};
        pv.done = seq -> {
            if (seq.length < 4) { info.setText("Use pelo menos 4 pontos. Tente de novo."); pv.postDelayed(pv::clear, 600); return; }
            if (first[0] == null) {
                first[0] = seq;
                info.setText("Agora desenhe de novo para confirmar.");
                pv.postDelayed(pv::clear, 500);
            } else if (java.util.Arrays.equals(first[0], seq)) {
                boolean ok = Auto.savePattern(this, seq);
                dlg.dismiss();
                toast(ok ? "Desenho gravado com segurança." : "Não consegui gravar o desenho.");
                refresh();
            } else {
                first[0] = null;
                info.setText("Os dois desenhos ficaram diferentes. Comece de novo.");
                pv.postDelayed(pv::clear, 600);
            }
        };
        dlg.show();
    }

    /* ---------------- imagem ---------------- */

    void handleShare(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u != null) { saveImage(u); toast("Imagem do dia recebida!"); }
        setIntent(new Intent());
    }

    void saveImage(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            Bitmap bm = BitmapFactory.decodeStream(in);
            if (bm == null) { toast("Não consegui ler essa imagem."); return; }
            try (OutputStream out = new FileOutputStream(ImgProvider.file(this))) {
                bm.compress(Bitmap.CompressFormat.JPEG, 90, out);
            }
        } catch (Exception e) {
            toast("Erro ao salvar a imagem: " + e.getMessage());
        }
        refresh();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK_IMG && res == RESULT_OK && data != null && data.getData() != null) saveImage(data.getData());
    }

    /* ---------------- contatos ---------------- */

    void askContacts() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, PERM_CONTACTS);
            return;
        }
        openContactPicker();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == PERM_CONTACTS && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) openContactPicker();
        else if (req == PERM_CONTACTS) toast("Sem permissão de contatos não dá para escolher quem recebe.");
    }

    /** Contatos que o próprio WhatsApp marcou na agenda, com o número exato que ele usa. */
    List<String[]> loadWhatsAppContacts() {
        Map<String, String[]> byNumber = new LinkedHashMap<>();
        String mime = "com.whatsapp.w4b".equals(st.pkg()) ? "vnd.android.cursor.item/vnd.com.whatsapp.w4b.profile" : "vnd.android.cursor.item/vnd.com.whatsapp.profile";
        String[] proj = {ContactsContract.Data.DISPLAY_NAME, ContactsContract.Data.DATA1};
        try (Cursor c = getContentResolver().query(ContactsContract.Data.CONTENT_URI, proj, ContactsContract.Data.MIMETYPE + "=?", new String[]{mime},
                ContactsContract.Data.DISPLAY_NAME + " COLLATE NOCASE ASC")) {
            while (c != null && c.moveToNext()) {
                String name = c.getString(0), jid = c.getString(1);
                if (name == null || jid == null || !jid.endsWith("@s.whatsapp.net")) continue;
                String n = jid.substring(0, jid.indexOf('@'));
                if (!byNumber.containsKey(n)) byNumber.put(n, new String[]{name, n});
            }
        } catch (Exception ignored) { }
        return new ArrayList<>(byNumber.values());
    }

    List<String[]> loadPhoneContacts() {
        List<String[]> wa = loadWhatsAppContacts();
        if (!wa.isEmpty()) return wa;
        Map<String, String[]> byNumber = new LinkedHashMap<>();
        String[] proj = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER};
        try (Cursor c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, proj, null, null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC")) {
            while (c != null && c.moveToNext()) {
                String name = c.getString(0), num = c.getString(1);
                if (name == null || num == null) continue;
                String n = Store.normalize(num);
                if (n.length() < 12) continue;
                if (!byNumber.containsKey(n)) byNumber.put(n, new String[]{name, n});
            }
        }
        return new ArrayList<>(byNumber.values());
    }

    void openContactPicker() {
        List<String[]> all = loadPhoneContacts();
        boolean fromWa = !loadWhatsAppContacts().isEmpty();
        List<String[]> chosen = st.contacts();
        java.util.HashSet<String> sel = new java.util.HashSet<>();
        for (String[] c : chosen) sel.add(c[1]);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(16 * dp, 8 * dp, 16 * dp, 0);
        EditText search = new EditText(this);
        search.setHint("Buscar pelo nome");
        box.addView(search);
        TextView count = text("", 14, true, SOFT);
        box.addView(count);
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (getResources().getDisplayMetrics().heightPixels * 0.55)));

        List<CheckBox> boxes = new ArrayList<>();
        Runnable upd = () -> count.setText(sel.size() + " escolhidos");
        for (String[] c : all) {
            CheckBox cb = new CheckBox(this);
            cb.setText(c[0] + "\n+" + c[1]);
            cb.setTextSize(15);
            cb.setChecked(sel.contains(c[1]));
            cb.setTag(c);
            cb.setMinHeight(48 * dp);
            cb.setOnCheckedChangeListener((v, on) -> { if (on) sel.add(c[1]); else sel.remove(c[1]); upd.run(); });
            boxes.add(cb);
            list.addView(cb);
        }
        upd.run();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) {
                String q = e.toString().trim().toLowerCase();
                for (CheckBox cb : boxes) cb.setVisibility(q.isEmpty() || ((String[]) cb.getTag())[0].toLowerCase().contains(q) ? View.VISIBLE : View.GONE);
            }
        });

        new AlertDialog.Builder(this)
                .setTitle(fromWa ? "Contatos do WhatsApp" : "Contatos da agenda")
                .setView(box)
                .setPositiveButton("Salvar", (d, w) -> {
                    List<String[]> out = new ArrayList<>();
                    for (String[] c : all) if (sel.contains(c[1])) out.add(c);
                    st.saveContacts(out);
                    refresh();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }
}
