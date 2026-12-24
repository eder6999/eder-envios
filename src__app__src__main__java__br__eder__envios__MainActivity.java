package br.eder.envios;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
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
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {

    static final int PERM_CONTACTS = 2, PICK_BASE = 100, PERM_NOTIF = 3;

    // Visual escuro e dourado
    static final int BG = Color.parseColor("#0F1420"), CARD = Color.parseColor("#1A2133"), LINE = Color.parseColor("#2A3247"),
            TXT = Color.parseColor("#F3F1EA"), MUTED = Color.parseColor("#A7AEBF"), GOLD = Color.parseColor("#E9C46A"),
            GOLD_BG = Color.parseColor("#2A2416"), GOLD_LINE = Color.parseColor("#5C4C22"), GREEN = Color.parseColor("#7BD3A4"),
            RED = Color.parseColor("#F2A07B"), FIELD = Color.parseColor("#121827");
    // Texto dentro das janelas (que são claras)
    static final int INK = Color.parseColor("#2B2118"), SOFT = Color.parseColor("#6B5A4A");

    Store st;
    int dp;
    int turn;                     // turno que está aberto na tela
    boolean pickingSpecial;

    TextView repairInfo, errInfo;
    TextView accInfo, liveTag, bigNum, bigOf, statusLine, turnTitle, turnInfo, autoInfo, allInfo, spInfo, patInfo;
    LinearLayout accCard, barFill, barRest;
    Button accBtn, startBtn, timeBtn;
    Button[] tabs = new Button[3];
    ImageView imgAll, imgSp;
    EditText msgEdit, msg2Edit, minEdit, maxEdit;
    Switch autoSw;
    boolean loading;
    int shownTurn = -1;           // turno cujas mensagens estão nos campos (-1 = ainda não carregou)

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        st = new Store(this);
        Guard.Crash.install(this);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, PERM_NOTIF);
        dp = (int) getResources().getDisplayMetrics().density;
        try { getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        turn = hr < 12 ? 0 : hr < 18 ? 1 : 2;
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
        SendService.listener = (s, done, total, running) -> runOnUiThread(() -> showStatus(s, done, total, running));
        Auto.schedule(this);
        Guard.start(this);
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveFields();
    }

    /* ---------------- peças da interface ---------------- */

    GradientDrawable round(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusDp * dp);
        if (stroke != 0) d.setStroke(dp, stroke);
        return d;
    }

    TextView text(String s, int sizeSp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    TextView label(String s) {
        TextView t = text(s.toUpperCase(), 12, true, MUTED);
        t.setLetterSpacing(0.08f);
        return t;
    }

    LinearLayout.LayoutParams full(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topDp * dp;
        return lp;
    }

    /** Botão: "gold" cheio, "outline" com borda dourada, "ghost" só texto. */
    Button button(String s, String kind) {
        Button bt = new Button(this);
        bt.setText(s);
        bt.setAllCaps(false);
        bt.setTextSize(15);
        bt.setTypeface(Typeface.DEFAULT_BOLD);
        bt.setMinHeight(50 * dp);
        bt.setStateListAnimator(null);
        if ("gold".equals(kind)) { bt.setTextColor(BG); bt.setBackground(round(GOLD, 0, 14)); }
        else if ("outline".equals(kind)) { bt.setTextColor(GOLD); bt.setBackground(round(Color.TRANSPARENT, GOLD, 14)); }
        else if ("danger".equals(kind)) { bt.setTextColor(RED); bt.setBackground(round(Color.TRANSPARENT, 0, 14)); }
        else { bt.setTextColor(GOLD); bt.setBackground(round(Color.TRANSPARENT, 0, 14)); }
        bt.setLayoutParams(full(8));
        return bt;
    }

    LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(18 * dp, 16 * dp, 18 * dp, 16 * dp);
        c.setBackground(round(CARD, LINE, 20));
        LinearLayout.LayoutParams lp = full(0);
        lp.bottomMargin = 14 * dp;
        c.setLayoutParams(lp);
        if (title != null) c.addView(label(title));
        parent.addView(c);
        return c;
    }

    EditText field(String value, boolean number) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextSize(15);
        e.setTextColor(TXT);
        e.setHintTextColor(MUTED);
        e.setBackground(round(FIELD, LINE, 12));
        e.setPadding(12 * dp, 10 * dp, 12 * dp, 10 * dp);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    /** Quadro de imagem que abre a galeria ao tocar. */
    LinearLayout tile(String title, boolean special) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(10 * dp, 10 * dp, 10 * dp, 10 * dp);
        t.setBackground(round(special ? GOLD_BG : FIELD, special ? GOLD_LINE : LINE, 16));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(round(special ? Color.parseColor("#3A3220") : LINE, 0, 10));
        iv.setClipToOutline(true);
        t.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 150 * dp));
        TextView tt = text(title, 13, true, special ? GOLD : TXT);
        tt.setPadding(0, 8 * dp, 0, 0);
        t.addView(tt);
        TextView hint = text("Toque para trocar", 12, false, MUTED);
        t.addView(hint);
        t.setClickable(true);
        t.setContentDescription(title + ". Toque para escolher a foto.");
        t.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(i, PICK_BASE + turn * 2 + (special ? 1 : 0));
        });
        if (special) imgSp = iv; else imgAll = iv;
        return t;
    }

    /* ---------------- tela ---------------- */

    void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(18 * dp, 26 * dp, 18 * dp, 32 * dp);
        sv.addView(root);

        // Cabeçalho
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo = text("➤", 20, true, BG);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(round(GOLD, 0, 14));
        head.addView(logo, new LinearLayout.LayoutParams(46 * dp, 46 * dp));
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        ht.setPadding(12 * dp, 0, 0, 0);
        ht.addView(text("Eder Envios", 21, true, TXT));
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        ht.addView(text((hr < 12 ? "Bom dia" : hr < 18 ? "Boa tarde" : "Boa noite") + ", Eder", 14, false, MUTED));
        head.addView(ht);
        LinearLayout.LayoutParams hlp = full(0);
        hlp.bottomMargin = 18 * dp;
        root.addView(head, hlp);

        // Permissão (só aparece se estiver desligada)
        accCard = card(root, "Permissão");
        accInfo = text("", 15, false, RED);
        accInfo.setPadding(0, 6 * dp, 0, 0);
        accCard.addView(accInfo);
        accBtn = button("Ativar em Acessibilidade", "gold");
        accBtn.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        accCard.addView(accBtn);

        // Andamento
        LinearLayout live = card(root, null);
        LinearLayout lrow = new LinearLayout(this);
        lrow.setGravity(Gravity.CENTER_VERTICAL);
        TextView lt = label("Envio agora");
        lrow.addView(lt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        liveTag = text("", 12, true, BG);
        liveTag.setPadding(10 * dp, 4 * dp, 10 * dp, 4 * dp);
        lrow.addView(liveTag);
        live.addView(lrow);
        LinearLayout nums = new LinearLayout(this);
        nums.setGravity(Gravity.BOTTOM);
        bigNum = text("0", 44, true, TXT);
        nums.addView(bigNum);
        bigOf = text("", 15, false, MUTED);
        bigOf.setPadding(8 * dp, 0, 0, 10 * dp);
        nums.addView(bigOf);
        live.addView(nums, full(6));
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(round(LINE, 0, 5));
        bar.setClipToOutline(true);
        barFill = new LinearLayout(this);
        barFill.setBackground(round(GOLD, 0, 5));
        barRest = new LinearLayout(this);
        bar.addView(barFill, new LinearLayout.LayoutParams(0, 10 * dp, 0));
        bar.addView(barRest, new LinearLayout.LayoutParams(0, 10 * dp, 1));
        live.addView(bar, full(8));
        statusLine = text("", 14, false, MUTED);
        statusLine.setPadding(0, 10 * dp, 0, 0);
        live.addView(statusLine);
        startBtn = button("Iniciar envio", "gold");
        startBtn.setOnClickListener(v -> toggle());
        live.addView(startBtn, full(12));

        // Abas dos turnos
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setPadding(4 * dp, 4 * dp, 4 * dp, 4 * dp);
        tabRow.setBackground(round(CARD, LINE, 16));
        for (int t = 0; t < 3; t++) {
            final int tt = t;
            Button b = new Button(this);
            b.setText(Store.TURN[t]);
            b.setAllCaps(false);
            b.setTextSize(14);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setMinHeight(46 * dp);
            b.setStateListAnimator(null);
            b.setOnClickListener(v -> switchTurn(tt));
            tabs[t] = b;
            tabRow.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        LinearLayout.LayoutParams tlp = full(0);
        tlp.bottomMargin = 14 * dp;
        root.addView(tabRow, tlp);

        // Turno aberto: horário, fotos e mensagens
        LinearLayout tc = card(root, null);
        turnTitle = text("", 19, true, TXT);
        tc.addView(turnTitle);
        turnInfo = text("", 14, false, MUTED);
        tc.addView(turnInfo);
        autoSw = new Switch(this);
        autoSw.setText("Enviar sozinho todo dia");
        autoSw.setTextSize(15);
        autoSw.setTextColor(TXT);
        autoSw.setMinHeight(48 * dp);
        autoSw.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{GOLD, MUTED}));
        autoSw.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{GOLD_LINE, LINE}));
        autoSw.setOnCheckedChangeListener((v, on) -> {
            if (loading) return;
            if (on && !Auto.hasPattern(this)) { toast("Grave o seu desenho ou PIN primeiro (lá embaixo, em Desbloqueio)."); v.setChecked(false); return; }
            Auto.set(this, turn, on, Auto.hour(this, turn), Auto.minute(this, turn));
            refresh();
        });
        tc.addView(autoSw, full(6));
        autoInfo = text("", 13, false, MUTED);
        tc.addView(autoInfo);
        timeBtn = button("", "outline");
        timeBtn.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> {
            Auto.set(this, turn, Auto.on(this, turn), hh, mm);
            refresh();
        }, Auto.hour(this, turn), Auto.minute(this, turn), true).show());
        tc.addView(timeBtn);

        LinearLayout pics = new LinearLayout(this);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        a.rightMargin = 6 * dp;
        LinearLayout.LayoutParams bb = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        bb.leftMargin = 6 * dp;
        pics.addView(tile("Foto para todos", false), a);
        pics.addView(tile("Foto especial ⭐", true), bb);
        tc.addView(pics, full(14));

        TextView ml = label("Mensagem para todos");
        ml.setPadding(0, 16 * dp, 0, 6 * dp);
        tc.addView(ml);
        msgEdit = field("", false);
        tc.addView(msgEdit);
        TextView ml2 = label("Mensagem especial ⭐");
        ml2.setPadding(0, 14 * dp, 0, 6 * dp);
        tc.addView(ml2);
        msg2Edit = field("", false);
        tc.addView(msg2Edit);
        tc.addView(text("Use {nome} para colocar o primeiro nome da pessoa.", 12, false, MUTED), full(6));
        Button reset = button("Liberar para enviar de novo neste turno", "ghost");
        reset.setOnClickListener(v -> { st.clearToday(turn); refresh(); toast("Pronto, todos podem receber de novo o " + Store.TURN[turn].toLowerCase() + "."); });
        tc.addView(reset);

        // Contatos (os mesmos para os três turnos)
        LinearLayout cc = card(root, "Contatos (valem para os 3 turnos)");
        allInfo = text("", 15, false, TXT);
        allInfo.setPadding(0, 8 * dp, 0, 0);
        cc.addView(allInfo);
        Button pc = button("Escolher contatos", "outline");
        pc.setOnClickListener(v -> askContacts(false));
        cc.addView(pc);
        spInfo = text("", 15, false, GOLD);
        spInfo.setPadding(0, 14 * dp, 0, 0);
        cc.addView(spInfo);
        Button pc2 = button("Escolher pessoas especiais ⭐", "outline");
        pc2.setOnClickListener(v -> askContacts(true));
        cc.addView(pc2);
        cc.addView(text("As especiais recebem a foto e a mensagem especial e são as primeiras da fila. Quem estiver nas duas listas recebe só a especial.", 12, false, MUTED), full(8));

        // Segurança
        LinearLayout c5 = card(root, "Segurança");
        c5.addView(text("Tempo aleatório entre um envio e outro, em segundos. A cada 10 envios o app faz uma pausa extra de 4 a 6 minutos.", 13, false, MUTED), full(6));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        minEdit = field(String.valueOf(st.minS()), true);
        maxEdit = field(String.valueOf(st.maxS()), true);
        row.addView(text("de  ", 15, false, TXT));
        row.addView(minEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(text("  até  ", 15, false, TXT));
        row.addView(maxEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        c5.addView(row, full(10));
        RadioGroup rg = new RadioGroup(this);
        RadioButton r1 = new RadioButton(this), r2 = new RadioButton(this);
        r1.setText("WhatsApp");
        r2.setText("WhatsApp Business");
        ColorStateList gold = ColorStateList.valueOf(GOLD);
        for (RadioButton r : new RadioButton[]{r1, r2}) { r.setTextColor(TXT); r.setButtonTintList(gold); r.setMinHeight(44 * dp); r.setId(View.generateViewId()); rg.addView(r); }
        rg.check("com.whatsapp.w4b".equals(st.pkg()) ? r2.getId() : r1.getId());
        rg.setOnCheckedChangeListener((g, id) -> st.savePkg(id == r2.getId() ? "com.whatsapp.w4b" : "com.whatsapp"));
        c5.addView(rg, full(8));

        // Desbloqueio
        LinearLayout c6 = card(root, "Desbloqueio da tela");
        c6.addView(text("Nos horários marcados, e se a tela bloquear numa pausa, o app desbloqueia com o seu desenho e bloqueia de novo no fim. Deixe o celular no carregador.", 13, false, MUTED), full(6));
        patInfo = text("", 15, true, TXT);
        patInfo.setPadding(0, 10 * dp, 0, 0);
        c6.addView(patInfo);
        Button rec = button("Gravar meu desenho", "outline");
        rec.setOnClickListener(v -> recordPattern());
        c6.addView(rec);
        Button recPin = button("Usar PIN em vez de desenho", "outline");
        recPin.setOnClickListener(v -> recordPin());
        c6.addView(recPin);
        Button test = button("Testar desbloqueio agora", "outline");
        test.setOnClickListener(v -> {
            if (SendService.inst == null && !Guard.light(this)) { toast("Ative a Acessibilidade primeiro."); return; }
            if (!Auto.hasPattern(this)) { toast("Grave o seu desenho ou PIN primeiro."); return; }
            new AlertDialog.Builder(this).setTitle("Testar desbloqueio")
                    .setMessage("O app vai bloquear a tela, esperar 5 segundos e tentar desbloquear com o seu desenho. Não toque no celular durante o teste.")
                    .setPositiveButton("Testar", (d, w) -> Guard.whenReady(this,
                            () -> SendService.inst.autoRun(true, turn),
                            () -> toast("A acessibilidade não ligou. Ligue na mão em Acessibilidade.")))
                    .setNegativeButton("Cancelar", null).show();
        });
        c6.addView(test);
        Button perms = button("Liberar o app no Xiaomi (bateria e início automático)", "ghost");
        perms.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        c6.addView(perms);
        TextView rl = label("Reparo automático da acessibilidade");
        rl.setPadding(0, 18 * dp, 0, 4 * dp);
        c6.addView(rl);
        repairInfo = text("", 13, false, MUTED);
        c6.addView(repairInfo);
        errInfo = text("", 12, false, RED);
        errInfo.setPadding(0, 8 * dp, 0, 0);
        errInfo.setTextIsSelectable(true);
        c6.addView(errInfo);
        Button del = button("Apagar meu desenho ou PIN", "danger");
        del.setOnClickListener(v -> {
            Auto.clearPattern(this);
            for (int t = 0; t < 3; t++) Auto.set(this, t, false, Auto.hour(this, t), Auto.minute(this, t));
            refresh();
            toast("Desenho ou PIN apagado. Os envios automáticos foram desligados.");
        });
        c6.addView(del);

        TextView ver = text("Versão 1.7", 12, false, MUTED);
        ver.setGravity(Gravity.CENTER);
        root.addView(ver, full(6));

        setContentView(sv);
    }

    void switchTurn(int t) {
        turn = t;
        refresh();
    }

    void refresh() {
        saveFields();
        loading = true;
        boolean acc = SendService.inst != null || Guard.light(this);
        accCard.setVisibility(acc ? View.GONE : View.VISIBLE);
        accInfo.setText(Guard.stuck(this)
                ? "A acessibilidade travou (aparece \"Este serviço está com problemas\"). Toque abaixo, abra Eder Envios, desligue e ligue de novo."
                : "Desligada. Toque abaixo, procure \"Eder Envios\" e ative.");
        repairInfo.setText(Guard.canHeal(this)
                ? "Modo leve ligado ✓ A acessibilidade fica desligada e o app liga ela sozinho só na hora dos envios. Não precisa ligar na mão."
                : "Desligado. Para ligar, é preciso rodar um comando uma vez com o celular no computador. Peça o passo a passo ao Claude.");
        repairInfo.setTextColor(Guard.canHeal(this) ? GREEN : MUTED);
        String err = Guard.Crash.read(this, "erros.txt");
        String note = Guard.Crash.read(this, "avisos.txt");
        errInfo.setText((err.isEmpty() ? "" : "Último erro do app (mande um print ao Claude):\n" + err) + (note.isEmpty() ? "" : (err.isEmpty() ? "" : "\n") + "Aviso: " + note.trim()));
        errInfo.setVisibility(err.isEmpty() && note.isEmpty() ? View.GONE : View.VISIBLE);

        for (int t = 0; t < 3; t++) {
            boolean sel = t == turn;
            tabs[t].setTextColor(sel ? BG : MUTED);
            tabs[t].setBackground(round(sel ? GOLD : Color.TRANSPARENT, 0, 12));
        }

        String name = Store.TURN[turn];
        String hm = String.format(java.util.Locale.US, "%02d:%02d", Auto.hour(this, turn), Auto.minute(this, turn));
        turnTitle.setText(name);
        Set<String> sent = st.sentToday(turn);
        List<String[]> q = st.queueToday(turn);
        turnInfo.setText("Hoje: " + sent.size() + " já receberam, " + q.size() + " faltam.");
        autoSw.setChecked(Auto.on(this, turn));
        autoInfo.setText(Auto.on(this, turn) ? "Ligado: envia todo dia às " + hm + "." : "Desligado: só envia quando você tocar em Iniciar.");
        autoInfo.setTextColor(Auto.on(this, turn) ? GREEN : MUTED);
        timeBtn.setText("Horário: " + hm);

        showPic(imgAll, ImgProvider.file(this, turn));
        showPic(imgSp, ImgProvider.special(this, turn));
        msgEdit.setText(st.msg(turn));
        msg2Edit.setText(st.msg2(turn));
        shownTurn = turn;

        allInfo.setText("Todos: " + st.contacts().size() + " contatos");
        spInfo.setText("Especiais ⭐: " + st.specials().size() + " pessoas");
        patInfo.setText(Auto.hasPattern(this) ? (Auto.isPin(this) ? "PIN gravado ✓" : "Desenho gravado ✓") : "Nenhum desenho ou PIN gravado");
        patInfo.setTextColor(Auto.hasPattern(this) ? GREEN : RED);

        SendService s = SendService.inst;
        boolean running = s != null && s.isRunning();
        showStatus(s != null ? s.lastStatus() : "", -1, -1, running);
        loading = false;
    }

    void showPic(ImageView iv, File f) {
        if (f.exists() && f.length() > 0) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 4;
            iv.setImageBitmap(BitmapFactory.decodeFile(f.getAbsolutePath(), o));
        } else {
            iv.setImageDrawable(null);
        }
    }

    void showStatus(String s, int done, int total, boolean running) {
        SendService sv = SendService.inst;
        int t = running && sv != null ? sv.turn() : turn;
        if (total < 0) {
            Set<String> sent = st.sentToday(t);
            done = sent.size();
            total = done + st.queueToday(t).size();
        }
        bigNum.setText(String.valueOf(Math.max(done, 0)));
        bigOf.setText("de " + Math.max(total, 0) + " · " + Store.TURN[t].toLowerCase());
        float frac = total > 0 ? Math.min(1f, done / (float) total) : 0f;
        ((LinearLayout.LayoutParams) barFill.getLayoutParams()).weight = frac;
        ((LinearLayout.LayoutParams) barRest.getLayoutParams()).weight = 1f - frac;
        barFill.requestLayout();
        statusLine.setText(s == null || s.isEmpty() ? "Pronto para enviar." : s);
        liveTag.setText(running ? "Ao vivo" : "Parado");
        liveTag.setBackground(round(running ? GREEN : LINE, 0, 10));
        liveTag.setTextColor(running ? BG : MUTED);
        startBtn.setText(running ? "Parar envio" : "Iniciar envio do " + Store.TURN[turn].toLowerCase());
        if (running) { startBtn.setTextColor(RED); startBtn.setBackground(round(Color.TRANSPARENT, RED, 14)); }
        else { startBtn.setTextColor(BG); startBtn.setBackground(round(GOLD, 0, 14)); }
    }

    void saveFields() {
        if (msgEdit == null || shownTurn < 0) return;
        st.saveMsg(shownTurn, msgEdit.getText().toString());
        st.saveMsg2(shownTurn, msg2Edit.getText().toString());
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
        SendService cur = SendService.inst;
        if (cur != null && cur.isRunning()) { cur.stopSending("Envio parado por você."); return; }
        if (cur == null && !Guard.light(this)) { toast("Ative a permissão de Acessibilidade primeiro."); return; }
        if (cur == null) {
            statusLine.setText("Ligando a acessibilidade...");
            Guard.whenReady(this, this::toggle, () -> toast("A acessibilidade não ligou. Ligue na mão em Acessibilidade."));
            return;
        }
        SendService s = cur;
        saveFields();
        final int t = turn;
        File f = ImgProvider.file(this, t);
        if (!f.exists() || f.length() == 0) { toast("Escolha a foto para todos do " + Store.TURN[t].toLowerCase() + " primeiro."); return; }
        List<String[]> q = st.queueToday(t);
        if (q.isEmpty()) { toast("Ninguém para enviar neste turno: todos já receberam ou não há contatos escolhidos."); return; }
        String pkg = st.pkg();
        if (getPackageManager().getLaunchIntentForPackage(pkg) == null) { toast("Não encontrei esse WhatsApp instalado. Confira em Segurança."); return; }
        int avg = (st.minS() + st.maxS()) / 2;
        int mins = (q.size() * (avg + 8) + (q.size() / 10) * 300) / 60;
        new AlertDialog.Builder(this)
                .setTitle("Começar o " + Store.TURN[t].toLowerCase() + "?")
                .setMessage("Vai mandar para " + q.size() + " contatos, um de cada vez. Leva mais ou menos " + mins + " minutos.\n\nDeixe o celular carregando. Se a tela bloquear numa pausa, o app desbloqueia com o seu desenho. Para parar, volte aqui e toque em Parar envio.")
                .setPositiveButton("Começar", (d, w) -> s.startSending(t, q, st.msg(t), st.msg2(t), st.minS(), st.maxS(), pkg))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /* ---------------- desenho ---------------- */

    /** Grava o PIN da tela de bloqueio (digitado duas vezes), cifrado no cofre do Android. */
    void recordPin() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20 * dp, 8 * dp, 20 * dp, 0);
        box.addView(text("Digite o mesmo PIN que você usa para desbloquear o celular. Ele fica guardado só neste aparelho.", 15, false, INK));
        EditText p1 = new EditText(this), p2 = new EditText(this);
        p1.setHint("PIN");
        p2.setHint("Repita o PIN");
        for (EditText e : new EditText[]{p1, p2}) {
            e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            box.addView(e);
        }
        new AlertDialog.Builder(this).setTitle("Gravar PIN").setView(box)
                .setPositiveButton("Gravar", (d, w) -> {
                    String a = p1.getText().toString().trim(), b = p2.getText().toString().trim();
                    if (a.length() < 4 || !a.matches("[0-9]+")) { toast("O PIN precisa ter pelo menos 4 números."); return; }
                    if (!a.equals(b)) { toast("Os dois PINs ficaram diferentes. Tente de novo."); return; }
                    toast(Auto.savePin(this, a) ? "PIN gravado com segurança." : "Não consegui gravar o PIN.");
                    refresh();
                })
                .setNegativeButton("Cancelar", null).show();
    }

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
        setIntent(new Intent());
        if (u == null) return;
        String[] opts = new String[6];
        for (int t = 0; t < 3; t++) {
            opts[t * 2] = Store.TURN[t] + " · para todos";
            opts[t * 2 + 1] = Store.TURN[t] + " · especial ⭐";
        }
        new AlertDialog.Builder(this).setTitle("Usar essa imagem onde?")
                .setItems(opts, (d, w) -> {
                    int t = w / 2;
                    boolean sp = w % 2 == 1;
                    turn = t;
                    saveImage(u, sp ? ImgProvider.special(this, t) : ImgProvider.file(this, t));
                    toast("Foto salva no " + opts[w].toLowerCase() + ".");
                }).show();
    }

    void saveImage(Uri u, File dest) {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            Bitmap bm = BitmapFactory.decodeStream(in);
            if (bm == null) { toast("Não consegui ler essa imagem."); return; }
            try (OutputStream out = new FileOutputStream(dest)) {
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
        if (req < PICK_BASE || req >= PICK_BASE + 6 || res != RESULT_OK || data == null || data.getData() == null) return;
        int t = (req - PICK_BASE) / 2;
        boolean sp = (req - PICK_BASE) % 2 == 1;
        saveImage(data.getData(), sp ? ImgProvider.special(this, t) : ImgProvider.file(this, t));
    }

    /* ---------------- contatos ---------------- */

    void askContacts(boolean special) {
        pickingSpecial = special;
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, PERM_CONTACTS);
            return;
        }
        openContactPicker(special);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == PERM_CONTACTS && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) openContactPicker(pickingSpecial);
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

    void openContactPicker(boolean special) {
        List<String[]> all = loadPhoneContacts();
        boolean fromWa = !loadWhatsAppContacts().isEmpty();
        List<String[]> chosen = special ? st.specials() : st.contacts();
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
                .setTitle(special ? "Pessoas especiais ⭐" : fromWa ? "Contatos do WhatsApp" : "Contatos da agenda")
                .setView(box)
                .setPositiveButton("Salvar", (d, w) -> {
                    List<String[]> out = new ArrayList<>();
                    for (String[] c : all) if (sel.contains(c[1])) out.add(c);
                    if (special) st.saveSpecials(out); else st.saveContacts(out);
                    refresh();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }
}
