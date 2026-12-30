package br.vigiagps.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final GradientDrawable fundo = new GradientDrawable();
    private TextView situacao, detalhes, historico;
    private Button ligar, soVigiar, abaTravas, abaHistorico;
    private LinearLayout travas;
    private boolean vendoTravas = true;
    private String travasNaTela;
    private boolean pedirCalor, aqueceu, religar;

    private final Runnable atualizar = new Runnable() {
        @Override public void run() { mostrar(); handler.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout tela = new LinearLayout(this);
        tela.setOrientation(LinearLayout.VERTICAL);
        tela.setPadding(dp(20), dp(16), dp(20), dp(24));

        LinearLayout cartao = new LinearLayout(this);
        cartao.setOrientation(LinearLayout.VERTICAL);
        cartao.setPadding(dp(20), dp(20), dp(20), dp(20));
        fundo.setCornerRadius(dp(16));
        cartao.setBackground(fundo);
        situacao = texto(26, Color.WHITE);
        detalhes = texto(17, Color.WHITE);
        detalhes.setPadding(0, dp(8), 0, 0);
        cartao.addView(situacao);
        cartao.addView(detalhes);
        tela.addView(cartao);

        ligar = new Button(this);
        ligar.setTextSize(18);
        ligar.setMinHeight(dp(60));
        ligar.setOnClickListener(v -> alternar(true));
        tela.addView(ligar, margem(16));
        soVigiar = botao("Só vigiar, sem esquentar", v -> alternar(false));
        tela.addView(soVigiar, margem(4));

        TextView dica = texto(15, null);
        dica.setText("Ligue uns minutos antes de sair, com o carregador conectado, e depois abra o Maps. Ele tenta manter o rádio e o processador entre 42 e 45 °C, para de esquentar se passarem de 50 °C, desliga se a bateria chegar em 40 °C e avisa por voz se o rádio esfriar ou se o GPS travar. Se travar, esquenta forte por 2 minutos para tentar destravar. Fora do carregador, para de esquentar com 10% de carga. Não segura ar gelado direto. Só guarda o lugar quando o GPS trava, dentro do celular. Não usa internet.");
        tela.addView(dica, margem(12));

        LinearLayout abas = new LinearLayout(this);
        abaTravas = botao("Travas", v -> trocarAba(true));
        abaHistorico = botao("Histórico", v -> trocarAba(false));
        abas.addView(abaTravas, new LinearLayout.LayoutParams(0, -2, 1));
        abas.addView(abaHistorico, new LinearLayout.LayoutParams(0, -2, 1));
        tela.addView(abas, margem(24));
        travas = new LinearLayout(this);
        travas.setOrientation(LinearLayout.VERTICAL);
        tela.addView(travas, margem(8));
        historico = texto(15, null);
        historico.setTextIsSelectable(true);
        tela.addView(historico, margem(8));

        LinearLayout linha = new LinearLayout(this);
        linha.addView(botao("Compartilhar", v -> compartilhar()), new LinearLayout.LayoutParams(0, -2, 1));
        linha.addView(botao("Apagar", v -> confirmarApagar()), new LinearLayout.LayoutParams(0, -2, 1));
        tela.addView(linha, margem(16));

        ScrollView rolagem = new ScrollView(this);
        rolagem.addView(tela);
        setContentView(rolagem);
        trocarAba(true);
        if (b == null) verReligar(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); verReligar(i); }

    /** Veio do aviso "Vigia desligado": liga de novo do jeito que estava. Reabrir pela lista de recentes não conta. */
    private void verReligar(Intent i) {
        if (!i.getBooleanExtra(Religar.RELIGAR, false) || (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        pedirCalor = i.getBooleanExtra(VigiaService.ESQUENTAR, false);
        religar = true;
    }

    @Override protected void onResume() {
        super.onResume();
        if (religar && !VigiaService.ativo) alternar(pedirCalor);
        religar = false;
        handler.post(atualizar);
    }
    @Override protected void onPause() { handler.removeCallbacks(atualizar); super.onPause(); }

    private void alternar(boolean calor) {
        pedirCalor = calor;
        if (VigiaService.ativo) { stopService(new Intent(this, VigiaService.class)); return; }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(Build.VERSION.SDK_INT >= 33
                    ? new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS}
                    : new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
            return;
        }
        comecar();
    }

    @Override public void onRequestPermissionsResult(int codigo, String[] p, int[] r) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) comecar();
        else Toast.makeText(this, "Preciso da localização precisa para ver os satélites.", Toast.LENGTH_LONG).show();
    }

    private void comecar() {
        if (!getSystemService(LocationManager.class).isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            Toast.makeText(this, "Ligue a Localização do celular primeiro.", Toast.LENGTH_LONG).show();
            return;
        }
        startForegroundService(new Intent(this, VigiaService.class).putExtra(VigiaService.ESQUENTAR, pedirCalor));
    }

    private void mostrar() {
        boolean on = VigiaService.ativo;
        ligar.setText(on ? "Parar" : "Vou dirigir");
        soVigiar.setVisibility(on ? View.GONE : View.VISIBLE);
        if (!on) {
            fundo.setColor(0xFF455A64);
            situacao.setText("Desligado");
            detalhes.setText("Toque no botão para começar.");
        } else {
            Detector.Estado e = VigiaService.estado;
            fundo.setColor(e == Detector.Estado.OK ? 0xFF1B7F3B : e == Detector.Estado.TRAVADO ? 0xFFB3261E : 0xFF8A5A00);
            String s = VigiaService.texto(e);
            situacao.setText(s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1));
            detalhes.setText(String.format(new Locale("pt", "BR"), "Bateria: %.1f °C%s\nSatélites em uso: %d de %d\nForça do sinal: %d%s",
                    Math.max(0, VigiaService.temperatura) / 10f,
                    VigiaService.leituraRapida ? String.format(new Locale("pt", "BR"), "\nRádio: %.1f °C\nProcessador: %.1f °C", VigiaService.radio / 10f, VigiaService.processador / 10f) : " (leitura lenta)", VigiaService.usados, VigiaService.vistos, VigiaService.sinal,
                    VigiaService.esquentando ? "\nCalor: " + VigiaService.potencia + "%, " + VigiaService.texto(VigiaService.modo)
                            + (aindaFrio() ? VigiaService.radio > 0 ? "\nEspere o rádio chegar em 42 °C para sair" : "\nEspere a bateria chegar em 36 °C para sair" : e == Detector.Estado.OK ? "\nJá pode sair" : "\nEspere o GPS achar os satélites") : ""));
        }
        String h = Registro.eventos(this, 40);
        if (h.isEmpty()) h = "Nada ainda.";
        if (!h.contentEquals(historico.getText())) historico.setText(h);
        mostrarTravas();
    }

    private void trocarAba(boolean t) {
        vendoTravas = t;
        travas.setVisibility(t ? View.VISIBLE : View.GONE);
        historico.setVisibility(t ? View.GONE : View.VISIBLE);
        abaTravas.setAlpha(t ? 1f : 0.5f);
        abaHistorico.setAlpha(t ? 0.5f : 1f);
    }

    /** Mais recentes primeiro. Só refaz os cartões quando algo mudou. */
    private void mostrarTravas() {
        List<Trava> todas = Registro.travas(this);
        StringBuilder agora = new StringBuilder();
        for (Trava x : todas) agora.append(x.linha()).append('\n');
        if (agora.toString().equals(travasNaTela)) return;
        travasNaTela = agora.toString();
        abaTravas.setText(todas.isEmpty() ? "Travas" : "Travas (" + todas.size() + ")");
        travas.removeAllViews();
        TextView r = texto(16, null);
        r.setText(Trava.resumo(todas));
        travas.addView(r);
        for (int i = todas.size() - 1; i >= 0; i--) travas.addView(cartao(todas.get(i)), margem(12));
    }

    private View cartao(Trava x) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable f = new GradientDrawable();
        f.setCornerRadius(dp(12));
        f.setColor(0x1A808080);
        f.setStroke(dp(2), x.aberta() || x.le("fim").equals(Trava.REINICIOU) ? 0xFFB3261E : 0xFF8A5A00);
        c.setBackground(f);
        TextView t = texto(19, null);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setText(x.titulo());
        c.addView(t);
        TextView fim = texto(15, null);
        fim.setText(x.conclusao());
        c.addView(fim, margem(2));
        TextView tab = texto(13, null);
        tab.setTypeface(Typeface.MONOSPACE);
        tab.setText(x.tabela());
        c.addView(tab, margem(10));
        TextView d = texto(15, null);
        d.setText(x.detalhes());
        c.addView(d, margem(10));
        if (x.temLugar()) c.addView(botao("Ver o lugar no mapa", v -> {
            String p = x.le("lat") + "," + x.le("lon");
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + p + "?q=" + p))); }
            catch (android.content.ActivityNotFoundException e) { Toast.makeText(this, "Não achei um app de mapa.", Toast.LENGTH_LONG).show(); }
        }), margem(8));
        return c;
    }

    /** Depois de quente, só volta a pedir para esperar se cair abaixo de 40 °C. */
    private boolean aindaFrio() {
        if (VigiaService.radio <= 0) return VigiaService.temperatura < Termostato.FORTE_ATE;
        int frio = Math.min(VigiaService.radio, VigiaService.processador);
        if (frio >= Termostato.FAIXA_MIN) aqueceu = true;
        else if (frio < Termostato.CHIP_FRIO) aqueceu = false;
        return !aqueceu;
    }

    private void compartilhar() {
        StringBuilder s = new StringBuilder("Vigia do GPS\n\n");
        if (vendoTravas) {
            List<Trava> todas = Registro.travas(this);
            s.append(Trava.resumo(todas));
            for (int i = todas.size() - 1; i >= 0; i--) s.append("\n\n").append(todas.get(i).texto());
        } else s.append(Registro.eventos(this, 200));
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s.toString()),
                vendoTravas ? "Compartilhar travas, sem o lugar" : "Compartilhar histórico"));
    }

    private void confirmarApagar() {
        boolean t = vendoTravas;
        new AlertDialog.Builder(this).setMessage(t ? "Apagar todas as travas gravadas? Não dá para desfazer." : "Apagar todo o histórico? As travas continuam. Não dá para desfazer.")
                .setPositiveButton("Apagar", (d, w) -> { if (t) Registro.apagarTravas(this); else Registro.apagarHistorico(this); mostrar(); })
                .setNegativeButton("Cancelar", null).show();
    }

    private Button botao(String t, View.OnClickListener c) { Button b = new Button(this); b.setText(t); b.setOnClickListener(c); return b; }

    private TextView texto(int sp, Integer cor) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setGravity(Gravity.START);
        if (cor != null) t.setTextColor(cor);
        else {
            // A cor padrão do texto é um cinza claro, ruim de ler no sol.
            android.content.res.TypedArray p = obtainStyledAttributes(new int[] {android.R.attr.textColorPrimary});
            t.setTextColor(p.getColorStateList(0));
            p.recycle();
        }
        return t;
    }

    private LinearLayout.LayoutParams margem(int topo) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(topo);
        return p;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
