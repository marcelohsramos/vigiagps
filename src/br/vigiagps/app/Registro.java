package br.vigiagps.app;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Tudo fica dentro do próprio app. O lugar só é guardado quando o GPS trava, em travas.txt. */
final class Registro {
    private static final long MAX_BYTES = 3_000_000;
    private Registro() { }

    static void leitura(Context c, int temp, int processador, int radio, int pele, int vistos, int usados, int sinal, String estado, int potencia, String modo) {
        File f = new File(c.getFilesDir(), "registro.csv");
        if (f.length() > MAX_BYTES) f.renameTo(new File(c.getFilesDir(), "registro-antigo.csv"));
        String cab = f.length() == 0 ? "data_hora;bateria_decimos;processador;radio;superficie;vistos;usados;sinal;estado;aquecendo_pct;modo\n" : "";
        gravar(f, cab + data("yyyy-MM-dd HH:mm:ss") + ";" + temp + ";" + processador + ";" + radio + ";" + pele + ";" + vistos + ";" + usados + ";" + sinal + ";" + estado + ";" + potencia + ";" + modo + "\n");
    }

    static void evento(Context c, String texto) {
        gravar(new File(c.getFilesDir(), "eventos.txt"), data("dd/MM HH:mm:ss") + "  " + texto + "\n");
    }

    /** Mais recentes primeiro. */
    static String eventos(Context c, int max) {
        File f = new File(c.getFilesDir(), "eventos.txt");
        if (!f.exists()) return "";
        try {
            List<String> l = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            l = l.subList(Math.max(0, l.size() - max), l.size());
            Collections.reverse(l);
            return String.join("\n\n", l);
        } catch (IOException e) {
            return "Não consegui abrir o histórico.";
        }
    }

    /** Não mexe nas travas. */
    static void apagarHistorico(Context c) {
        for (String n : new String[] {"registro.csv", "registro-antigo.csv", "eventos.txt"}) new File(c.getFilesDir(), n).delete();
    }

    static void apagarTravas(Context c) { new File(c.getFilesDir(), "travas.txt").delete(); }

    /** Mais antigas primeiro. */
    static List<Trava> travas(Context c) {
        List<Trava> r = new ArrayList<>();
        File f = new File(c.getFilesDir(), "travas.txt");
        if (!f.exists()) return r;
        try {
            for (String l : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) { Trava t = Trava.ler(l); if (t != null) r.add(t); }
        } catch (IOException e) { android.util.Log.w("VigiaGPS", "travas", e); }
        return r;
    }

    /** Escreve ao lado e troca no fim, para não perder as antigas se o celular desligar no meio. */
    static void salvarTravas(Context c, List<Trava> todas) {
        File novo = new File(c.getFilesDir(), "travas.tmp");
        StringBuilder s = new StringBuilder();
        for (Trava t : todas) s.append(t.linha()).append('\n');
        try (FileOutputStream o = new FileOutputStream(novo)) {
            o.write(s.toString().getBytes(StandardCharsets.UTF_8));
            o.getFD().sync();
        } catch (IOException e) { android.util.Log.w("VigiaGPS", "travas", e); return; }
        novo.renameTo(new File(c.getFilesDir(), "travas.txt"));
    }

    static String data(String formato) { return data(formato, System.currentTimeMillis()); }
    static String data(String formato, long quando) { return new SimpleDateFormat(formato, Locale.ROOT).format(new Date(quando)); }

    private static void gravar(File f, String s) {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f, true), StandardCharsets.UTF_8)) { w.write(s); } catch (IOException e) { android.util.Log.w("VigiaGPS", "registro", e); }
    }
}
