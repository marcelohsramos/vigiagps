package br.vigiagps.app;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Uma trava do GPS: tudo o que se sabia na hora e nos 10 minutos antes. Uma linha "chave=valor;..." por trava. Não usa nada do Android. */
final class Trava {
    /** Minutos antes da trava que aparecem na tabela. */
    static final int[] ANTES = {10, 5, 3, 1, 0};
    static final int RADIO_FRIO = 400;
    /** O rádio subiu 2 °C ou mais entre a trava e a volta: foi o calor que destravou. */
    static final int ESQUENTOU = 20;
    static final String SOZINHO = "sozinho", SEM_REINICIAR = "sem_reiniciar", REINICIOU = "reiniciou";
    private static final Locale BR = Locale.forLanguageTag("pt-BR");
    private final Map<String, String> c = new LinkedHashMap<>();

    /** Últimos minutos na memória. Só vai para o arquivo se o GPS travar. */
    static final class Memoria {
        private static final long GUARDA_MS = 12 * 60_000, PERTO_MS = 15_000;
        private final ArrayDeque<long[]> v = new ArrayDeque<>();

        void guardar(long t, int bateria, int processador, int radio, int pele, int vistos, int usados, int sinal, int calor) {
            while (!v.isEmpty() && t - v.peekFirst()[0] > GUARDA_MS) v.removeFirst();
            v.addLast(new long[] {t, bateria, processador, radio, pele, vistos, usados, sinal, calor});
        }

        /** A amostra mais próxima desse horário, ou null se não houver nenhuma perto. */
        long[] em(long t) {
            long[] m = null;
            for (long[] x : v) if (Math.abs(x[0] - t) <= PERTO_MS && (m == null || Math.abs(x[0] - t) < Math.abs(m[0] - t))) m = x;
            return m;
        }
    }

    private Trava() { }

    /** @param quando data e hora da trava, "aaaa-mm-dd hh:mm:ss"  @param t o mesmo instante, no relógio da Memoria */
    static Trava nova(String quando, long t, Memoria m, String modo) {
        Trava x = new Trava();
        x.poe("inicio", quando).poe("modo", modo);
        for (int min : ANTES) {
            long[] a = m.em(t - min * 60_000L);
            if (a == null) continue;
            StringBuilder s = new StringBuilder();
            for (int i = 1; i < a.length; i++) s.append(i > 1 ? "," : "").append(a[i]);
            x.poe("m" + min, s.toString());
        }
        return x;
    }

    Trava poe(String chave, Object valor) { c.put(chave, String.valueOf(valor).replaceAll("[;=\\n]", " ")); return this; }
    String le(String chave) { return c.getOrDefault(chave, ""); }
    boolean aberta() { return le("fim").isEmpty(); }
    boolean temLugar() { return !le("lat").isEmpty() && !le("lon").isEmpty(); }

    String linha() {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : c.entrySet()) s.append(s.length() > 0 ? ";" : "").append(e.getKey()).append('=').append(e.getValue());
        return s.toString();
    }

    /** null se a linha estiver estragada. */
    static Trava ler(String linha) {
        Trava x = new Trava();
        for (String p : linha.split(";")) { int i = p.indexOf('='); if (i > 0) x.c.put(p.substring(0, i), p.substring(i + 1)); }
        return x.le("inicio").matches("\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d") ? x : null;
    }

    /** bateria, processador, rádio, superfície, vistos, usados, sinal, calor; null se não foi gravado. */
    int[] amostra(int min) {
        String[] p = le("m" + min).split(",");
        if (p.length < 8) return null;
        int[] v = new int[8];
        try { for (int i = 0; i < 8; i++) v[i] = Integer.parseInt(p[i]); } catch (NumberFormatException e) { return null; }
        return v;
    }

    String titulo() { String d = le("inicio"); return d.substring(8, 10) + "/" + d.substring(5, 7) + " às " + d.substring(11); }

    static String grau(int d) { return d <= 0 ? "--" : String.format(BR, "%.1f", d / 10f); }

    String tabela() {
        StringBuilder s = new StringBuilder(String.format("%-12s%6s%6s%6s%7s", "", "Rádio", "Proc.", "Bat.", "Satél."));
        for (int min : ANTES) {
            int[] a = amostra(min);
            if (a != null) s.append(String.format("%n%-12s%6s%6s%6s%7s", min == 0 ? "Na hora" : min + " min antes", grau(a[2]), grau(a[1]), grau(a[0]), a[5] + "/" + a[4]));
        }
        return s.toString().replace("\r", "");
    }

    String detalhes() {
        List<String> l = new ArrayList<>();
        int[] a = amostra(0);
        String modo = le("modo");
        l.add("Modo: " + (modo.equals("dirigir") ? "Vou dirigir" : modo.equals("vigiar") ? "Só vigiar, sem esquentar" : modo));
        if (a != null) {
            if (modo.equals("dirigir")) l.add("Calor na hora: " + a[7] + "%");
            if (a[3] > 0) l.add("Superfície: " + grau(a[3]) + " °C");
        }
        if (!le("kmh").isEmpty()) l.add(Integer.parseInt(le("kmh")) < 7 ? "Carro: parado" : "Carro: andando a " + le("kmh") + " km/h");
        if (!le("carga").isEmpty()) l.add("Carga: " + le("carga") + "%, " + (le("carregando").equals("1") ? "no carregador" : "fora do carregador"));
        if (!le("ligado_min").isEmpty()) l.add("Celular ligado havia " + tempo(Long.parseLong(le("ligado_min")) * 60));
        return String.join("\n", l);
    }

    String conclusao() {
        int[] a = amostra(0);
        switch (le("fim")) {
            case "": return "Ainda não voltou. Se não for túnel ou garagem, esquente com Vou dirigir. Se não voltar em 2 minutos, reinicie.";
            case REINICIOU: return "Só voltou reiniciando: trava de verdade." + (a == null || a[2] <= 0 ? "" : a[2] < RADIO_FRIO ? " O rádio estava frio." : " O rádio estava quente, então não foi o frio.");
            default:
        }
        int volta = le("radio_volta").matches("\\d{1,4}") ? Integer.parseInt(le("radio_volta")) : -1;
        if (a != null && a[2] > 0 && a[2] < RADIO_FRIO && volta - a[2] >= ESQUENTOU)
            return "Voltou esquentando, sem reiniciar" + (le("segundos").isEmpty() ? "" : ", em " + tempo(Long.parseLong(le("segundos")))) + ". O rádio foi de " + grau(a[2]) + " para " + grau(volta) + " °C.";
        switch (le("fim")) {
            case SOZINHO: return "Voltou sozinho em " + tempo(Long.parseLong(le("segundos"))) + ". Pode ter sido túnel, garagem ou sinal ruim.";
            default: return "Voltou sem reiniciar. Pode ter sido túnel, garagem ou sinal ruim.";
        }
    }

    /** Para compartilhar: nunca leva o lugar. */
    String texto() { return titulo() + "\n" + tabela() + "\n" + detalhes() + "\n" + conclusao(); }

    static String resumo(List<Trava> todas) {
        if (todas.isEmpty()) return "Nenhuma trava gravada ainda.";
        int reais = 0, sozinhas = 0, abertas = 0, min = Integer.MAX_VALUE, max = -1;
        for (Trava x : todas) {
            if (x.aberta()) abertas++;
            else if (!x.le("fim").equals(REINICIOU)) { sozinhas++; continue; }
            else reais++;
            int[] a = x.amostra(0);
            if (x.aberta() || a == null || a[2] <= 0) continue;
            min = Math.min(min, a[2]); max = Math.max(max, a[2]);
        }
        List<String> l = new ArrayList<>();
        l.add("Só voltou reiniciando: " + reais);
        if (max > 0) l.add("Rádio nessas travas: " + (min == max ? grau(min) : "de " + grau(min) + " a " + grau(max)) + " °C");
        if (sozinhas > 0) l.add("Voltou sem reiniciar: " + sozinhas);
        if (abertas > 0) l.add("Ainda travado: " + abertas);
        return String.join("\n", l);
    }

    static String tempo(long s) { return s < 90 ? s + " s" : s < 5400 ? (s + 30) / 60 + " min" : (s / 3600) + " h " + (s % 3600) / 60 + " min"; }
}
