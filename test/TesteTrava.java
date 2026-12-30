package br.vigiagps.app;

import java.nio.file.*;
import java.util.*;

/** Confere o cartão das travas. Com args (sensores, satélites, saída), passa também uma trava real gravada pelo Detector e pela Memoria. */
public final class TesteTrava {
    static int falhas;
    static void confere(String nome, boolean ok) { System.out.println((ok ? "  ok    " : "  FALHA ") + nome); if (!ok) falhas++; }
    static int d(String l, String n) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:^| )" + n + "=([0-9.]+)").matcher(l); return m.find() ? Math.round(Float.parseFloat(m.group(1)) * 10) : -1; }

    public static void main(String[] a) throws Exception {
        Trava x;
        if (a.length == 3) x = real(a);
        else {
            Trava.Memoria f = new Trava.Memoria();
            for (long t = 0; t <= 660_000; t += 2000) f.guardar(t, 346 - (int) (t / 30_000), 372 - (int) (t / 33_000), 381 - (int) (t / 33_000), 348, 18, 12, 25, 0);
            x = Trava.nova("2026-12-29 02:54:26", 660_000, f, "vigiar").poe("fim", Trava.REINICIOU);
        }
        System.out.println("---- cartão\n" + x.texto() + "\n----");
        cartao(x);
        System.out.println(falhas == 0 ? "TUDO CERTO" : falhas + " FALHA(S)");
        if (falhas > 0) System.exit(1);
    }

    static Trava real(String[] a) throws Exception {
        TreeMap<Long, int[]> sens = new TreeMap<>();
        for (String l : Files.readAllLines(Path.of(a[0]))) {
            if (!l.matches("\\d\\d:\\d\\d:\\d\\d .*AP=.*")) continue;
            sens.put(86400 + Long.parseLong(l.substring(0, 2)) * 3600 + Long.parseLong(l.substring(3, 5)) * 60 + Long.parseLong(l.substring(6, 8)), new int[] {d(l, "BAT"), d(l, "AP"), d(l, "PA"), d(l, "SKIN")});
        }
        TreeMap<Long, int[]> sat = new TreeMap<>();
        for (String l : Files.readAllLines(Path.of(a[1]))) { String[] p = l.trim().split(" +"); if (p[1].equals("S")) sat.put(Long.parseLong(p[0]), new int[] {Integer.parseInt(p[2]), Integer.parseInt(p[3])}); }
        long ini = sens.firstKey(), fim = Math.max(sat.lastKey(), sens.lastKey());
        Detector det = new Detector(ini * 1000); Trava.Memoria m = new Trava.Memoria(); Trava x = null; int[] u = {0, 0}; long avisou = 0;
        for (long s = ini; s <= fim && x == null; s++) {
            if (sat.containsKey(s)) { u = sat.get(s); det.satelites(s * 1000, u[0], u[1]); }
            if ((s - ini) % 2 != 0) continue;
            Map.Entry<Long, int[]> q = sens.floorEntry(s);
            int[] v = q == null || s - q.getKey() > 15 ? new int[] {-1, -1, -1, -1} : q.getValue();
            m.guardar(s * 1000, v[0], v[1], v[2], v[3], u[0], u[1], 25, 0);
            Detector.Aviso av = det.tique(s * 1000);
            if (av == Detector.Aviso.TRAVOU || av == Detector.Aviso.TRAVOU_FRIO) {
                long h = det.travouEm() / 1000 % 86400; avisou = s % 86400;
                x = Trava.nova(String.format("2026-12-29 %02d:%02d:%02d", h / 3600, h / 60 % 60, h % 60), det.travouEm(), m, "gravado pelo computador, sem o app");
            }
        }
        confere("achou a trava", x != null);
        if (x == null) System.exit(1);
        System.out.printf("  aviso saiu às %02d:%02d:%02d%n", avisou / 3600, avisou / 60 % 60, avisou % 60);
        int[] z = x.amostra(0);
        confere("temperaturas da hora da trava: rádio " + z[2] + ", processador " + z[1] + ", bateria " + z[0], z[2] == 364 && z[1] == 356 && z[0] == 323);
        confere("aberta pede para reiniciar", x.aberta() && x.conclusao().startsWith("Ainda não voltou"));
        x.poe("fim", Trava.REINICIOU).poe("voltou", "2026-12-29 03:11:00");
        Files.writeString(Path.of(a[2]), x.linha() + "\n");
        return x;
    }

    static void cartao(Trava x) {
        Trava y = Trava.ler(x.linha());
        confere("grava e lê igual", y != null && y.linha().equals(x.linha()) && y.texto().equals(x.texto()));
        confere("rádio frio aparece na conclusão", x.conclusao().contains("rádio estava frio"));

        Trava.Memoria c = new Trava.Memoria();
        for (long t = 0; t <= 150_000; t += 2000) c.guardar(t, 372, 432, 440, 388, 22, 16, 28, 21);
        Trava k = Trava.nova("2026-12-30 14:05:09", 150_000, c, "dirigir").poe("carga", 67).poe("carregando", 1).poe("ligado_min", 131).poe("kmh", 43).poe("lat", "-1.23456").poe("lon", "-4.56789").poe("fim", Trava.SOZINHO).poe("segundos", 48);
        System.out.println("---- cartão\n" + k.texto() + "\n----");
        confere("só mostra os minutos que existem", k.amostra(10) == null && k.amostra(3) == null && k.amostra(1) != null && !k.tabela().contains("10 min"));
        confere("lugar fica no arquivo e não no texto compartilhado", k.temLugar() && k.linha().contains("1.23456") && !k.texto().contains("1.23456") && !k.texto().contains("4.56789"));
        Trava.Memoria s = new Trava.Memoria(); s.guardar(0, 350, -1, -1, -1, 5, 4, 20, 0);
        Trava n = Trava.nova("2026-12-30 15:00:00", 0, s, "vigiar").poe("fim", Trava.REINICIOU);
        confere("sem leitura rápida mostra -- e não inventa", n.tabela().contains("--") && n.conclusao().endsWith("trava de verdade."));
        Trava.Memoria q = new Trava.Memoria(); q.guardar(0, 279, 351, 362, 328, 55, 44, 45, 0);
        Trava e = Trava.nova("2026-12-30 16:00:00", 0, q, "dirigir").poe("fim", Trava.SEM_REINICIAR).poe("radio_volta", 467);
        confere("destravou no calor: " + e.conclusao(), e.conclusao().startsWith("Voltou esquentando") && e.conclusao().contains("36,2 para 46,7"));
        confere("com o rádio igual não diz que foi o calor", e.poe("radio_volta", 365).conclusao().startsWith("Voltou sem reiniciar"));
        confere("rádio já quente não diz que foi o calor", k.poe("radio_volta", 480).conclusao().startsWith("Voltou sozinho"));
        confere("linha estragada é ignorada", Trava.ler("") == null && Trava.ler("abc;;=;inicio=ontem") == null);
        confere("texto estranho não quebra a linha", Trava.ler(Trava.nova("2026-12-30 15:00:00", 0, s, "a;b=c\nd").linha()) != null);
        System.out.println("---- resumo\n" + Trava.resumo(List.of(x, k, n)) + "\n----");
        confere("resumo separa trava de túnel", Trava.resumo(List.of(x, k, n)).contains("reiniciando: 2") && Trava.resumo(List.of(x, k, n)).contains("sem reiniciar: 1"));
        confere("resumo vazio", Trava.resumo(List.of()).startsWith("Nenhuma"));
        confere("largura da tabela até 37 letras", Arrays.stream(x.tabela().split("\n")).mapToInt(String::length).max().getAsInt() <= 37);
    }
}
