package br.vigiagps.app;

import java.nio.file.*;
import java.util.*;

/** Passa uma gravação real pelo Detector. Linhas: segundo T decimos | segundo S vistos usados. */
public final class Replay {
    public static void main(String[] a) throws Exception {
        TreeMap<Long, List<String[]>> ev = new TreeMap<>();
        for (String l : Files.readAllLines(Path.of(a[0]))) { String[] p = l.trim().split(" +"); ev.computeIfAbsent(Long.parseLong(p[0]), k -> new ArrayList<>()).add(p); }
        long ini = ev.firstKey(), fim = ev.lastKey();
        Detector d = new Detector(ini * 1000);
        Termostato c = new Termostato();
        Termostato.Modo antes = c.modo();
        int temp = -1;
        for (long s = ini; s <= fim; s++) {
            for (String[] p : ev.getOrDefault(s, List.of())) {
                if (p[1].equals("T")) temp = Integer.parseInt(p[2]);
                else d.satelites(s * 1000, Integer.parseInt(p[2]), Integer.parseInt(p[3]));
            }
            if ((s - ini) % 5 != 0) continue;
            if (temp > 0) mostra(s, d.temperatura(s * 1000, temp), d, temp);
            mostra(s, d.tique(s * 1000), d, temp);
            c.passo(s * 1000, temp, -1, -1, -1, 80, true, 0, d.estado() == Detector.Estado.TRAVADO, true, false);
            if (c.modo() == Termostato.Modo.VENTO && antes != c.modo()) { long h = s % 86400; System.out.printf("  %02d:%02d:%02d calor no máximo (%.1f C)%n", h / 3600, h / 60 % 60, h % 60, temp / 10.0); }
            antes = c.modo();
        }
    }
    private static void mostra(long s, Detector.Aviso v, Detector d, int temp) {
        if (v == Detector.Aviso.NENHUM) return;
        long h = s % 86400;
        System.out.printf("  %02d:%02d:%02d %s (%.1f C)%s%n", h / 3600, h / 60 % 60, h % 60, v, temp / 10.0, v == Detector.Aviso.VOLTOU ? " depois de " + d.duracaoTrava() / 1000 + " s" : "");
    }
}
