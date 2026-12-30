package br.vigiagps.app;

import java.nio.file.*;
import java.util.*;

/** Confere o aviso de frio pelo rádio. Com um registro.csv do celular como argumento, mostra os avisos que sairiam nele. */
public final class TesteAviso {
    static int falhas;
    static void confere(String nome, boolean ok) { System.out.println((ok ? "  ok    " : "  FALHA ") + nome); if (!ok) falhas++; }

    /** Roda de a até b segundos com o rádio indo de x a y e devolve o segundo de cada aviso. */
    static List<Long> roda(Detector d, long a, long b, int x, int y, boolean calor, int sat) {
        List<Long> r = new ArrayList<>();
        for (long s = a; s < b; s += 2) {
            d.satelites(s * 1000, sat, sat);
            if (d.radio(s * 1000, (int) (x + (y - x) * (s - a) / (b - a)), calor) == Detector.Aviso.ESFRIANDO) r.add(s);
        }
        return r;
    }

    public static void main(String[] a) throws Exception {
        if (a.length == 1) { gravado(a[0]); return; }
        Detector d = new Detector(0);
        confere("rádio de 48 a 39 °C não avisa", roda(d, 0, 300, 480, 390, true, 30).isEmpty());
        List<Long> r = roda(d, 300, 400, 390, 360, true, 30);
        confere("passou de 39 °C avisa uma vez, antes dos 37: " + r, r.size() == 1 && r.get(0) < 366);
        confere("continua frio: repete só depois de 5 min", roda(d, 400, 600, 360, 360, true, 30).isEmpty() && roda(d, 600, 700, 360, 360, true, 30).size() == 1);
        confere("saindo frio com o calor ligado não avisa", roda(new Detector(0), 0, 40, 350, 420, true, 30).isEmpty());
        r = roda(new Detector(0), 0, 120, 350, 360, true, 30);
        confere("calor ligado mas não esquentou: avisa em 1 min " + r, r.size() == 1 && r.get(0) == 60);
        r = roda(new Detector(0), 0, 60, 360, 350, false, 30);
        confere("só vigiando e já frio: avisa logo " + r, r.size() == 1 && r.get(0) == 10);
        confere("trava com rádio frio é trava por frio", trava(355) == Detector.Aviso.TRAVOU_FRIO);
        confere("trava com rádio quente não é por frio", trava(440) == Detector.Aviso.TRAVOU);
        d = new Detector(0);
        roda(d, 0, 60, 440, 440, true, 30);
        List<String> v = new ArrayList<>();
        for (long s = 60; s < 600; s += 2) { Detector.Aviso q = d.tique(s * 1000); if (q != Detector.Aviso.NENHUM) v.add(s + " " + q); }
        confere("travou, espera 2 min e manda reiniciar uma vez: " + v, v.equals(List.of("88 TRAVOU", "208 NAO_VOLTOU")));
        d = new Detector(0);
        roda(d, 0, 60, 440, 440, true, 30); d.tique(90_000); d.satelites(120_000, 20, 12);
        confere("voltou antes de 2 min não manda reiniciar", d.tique(121_000) == Detector.Aviso.VOLTOU && d.tique(260_000) != Detector.Aviso.NAO_VOLTOU);
        for (Termostato.Modo m : Termostato.Modo.values())
            confere("travado em " + m + ": " + Avisos.aoTravar(true, m), !Avisos.aoTravar(true, m).startsWith("Vou esquentar") || m != Termostato.Modo.BATERIA_BAIXA && m != Termostato.Modo.QUENTE && m != Termostato.Modo.PARADO && m != Termostato.Modo.SEM_LEITURA);
        System.out.println(falhas == 0 ? "TUDO CERTO" : falhas + " FALHA(S)");
        if (falhas > 0) System.exit(1);
    }

    static Detector.Aviso trava(int radio) {
        Detector d = new Detector(0);
        roda(d, 0, 60, radio, radio, true, 30);
        for (long s = 60; s < 120; s += 2) { d.radio(s * 1000, radio, true); Detector.Aviso v = d.tique(s * 1000); if (v != Detector.Aviso.NENHUM) return v; }
        return Detector.Aviso.NENHUM;
    }

    static void gravado(String arquivo) throws Exception {
        Detector d = null;
        for (String l : Files.readAllLines(Path.of(arquivo))) {
            String[] c = l.split(";");
            if (c.length != 11 || !c[0].startsWith("20")) continue;
            long t = java.time.LocalDateTime.parse(c[0].replace(' ', 'T')).toEpochSecond(java.time.ZoneOffset.UTC) * 1000;
            int bat = Integer.parseInt(c[1]), radio = Integer.parseInt(c[3]);
            if (radio <= 0 || d == null) { d = new Detector(t); System.out.println(c[0] + " ligou" + (c[10].equals("DESLIGADO") ? " (só vigiar)" : " (vou dirigir)")); if (radio <= 0) continue; }
            d.satelites(t, Integer.parseInt(c[5]), Integer.parseInt(c[6]));
            for (Detector.Aviso v : new Detector.Aviso[] {d.radio(t, radio, !c[10].equals("DESLIGADO")), d.tique(t)})
                if (v != Detector.Aviso.NENHUM) System.out.printf("   %s %s rádio %.1f bateria %.1f usados %s %s%n", c[0].substring(11), v, radio / 10.0, bat / 10.0, c[6], c[10]);
        }
    }
}
