package br.vigiagps.app;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lê bateria, processador, rádio e superfície a cada 2 s. Precisa da permissão DUMP, dada pelo cabo. Temperaturas em décimos de °C. */
final class Sensores {
    static final class Leitura {
        long t;
        int bateria = -1, processador = -1, radio = -1, pele = -1;
    }

    private static final Pattern LINHA = Pattern.compile("mValue=(-?[0-9.]+), mType=\\d+, mName=(AP|PA|BAT|SKIN),");
    private final LongSupplier relogio;
    private volatile Leitura ultima;
    private volatile boolean vivo = true;
    private final Thread fio;

    Sensores(LongSupplier relogio) {
        this.relogio = relogio;
        fio = new Thread(this::ler, "sensores");
        fio.setDaemon(true);
        fio.start();
    }

    Leitura ultima() { return ultima; }
    void parar() { vivo = false; fio.interrupt(); }

    private void ler() {
        while (vivo) {
            Process p = null;
            try {
                p = new ProcessBuilder("/system/bin/dumpsys", "-t", "2", "thermalservice").redirectErrorStream(true).start();
                StringBuilder s = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    for (String l; (l = r.readLine()) != null; ) s.append(l).append('\n');
                }
                p.waitFor(1, TimeUnit.SECONDS);
                Leitura x = interpretar(s.toString());
                if (x != null) { x.t = relogio.getAsLong(); ultima = x; }
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                return;
            } catch (java.io.IOException | RuntimeException e) {
                try { Thread.sleep(5000); } catch (InterruptedException i) { return; }
            } finally {
                if (p != null) p.destroy();
            }
        }
    }

    /** Só vale a parte "from HAL": a parte "Cached" fica velha. Sem bateria válida, devolve null. */
    static Leitura interpretar(String s) {
        int i = s.indexOf("Current temperatures from HAL"), f = s.indexOf("Current cooling devices");
        if (i < 0) return null;
        Matcher m = LINHA.matcher(f > i ? s.substring(i, f) : s.substring(i));
        Leitura x = new Leitura();
        while (m.find()) {
            int v = Math.round(Float.parseFloat(m.group(1)) * 10);
            switch (m.group(2)) {
                case "AP": x.processador = v; break;
                case "PA": x.radio = v; break;
                case "BAT": x.bateria = v; break;
                default: x.pele = v; break;
            }
        }
        return x.bateria > 0 ? x : null;
    }
}
