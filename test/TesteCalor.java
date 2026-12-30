package br.vigiagps.app;

import java.lang.management.ManagementFactory;
import java.nio.file.*;

/** Leitura dos sensores, regras de segurança do Termostato, simulação aproximada de calor e teste do Aquecedor no PC. */
public final class TesteCalor {
    static int falhas;
    static long agora;
    static void confere(String nome, boolean ok) { System.out.println((ok ? "  ok    " : "  FALHA ") + nome); if (!ok) falhas++; }

    /** Mantém tudo parado por alguns segundos, com um passo a cada 2 s. */
    static int fica(Termostato x, int seg, int temp, int pele, int nivel, boolean carga, int termico, boolean travado, boolean rapida) {
        int p = x.potencia();
        for (int i = 0; i < seg; i += 2) { agora += 2000; p = x.passo(agora, temp, -1, -1, pele, nivel, carga, termico, travado, rapida, false); }
        return p;
    }
    static int fica(Termostato x, int seg, int temp) { return fica(x, seg, temp, 380, 80, true, 0, false, true); }

    public static void main(String[] a) throws Exception {
        String parte = a.length > 0 ? a[0] : "tudo";
        if (parte.equals("uso") || parte.equals("parada")) { aquecedor(parte); fim(); return; }
        System.out.println("Sensores:");
        Sensores.Leitura l = Sensores.interpretar(Files.readString(Path.of("test/thermalservice.txt")));
        confere("lê a parte atual, não a guardada", l != null && l.bateria == 385 && l.processador == 411 && l.radio == 419 && l.pele == 388);
        confere("sem permissão não inventa leitura", Sensores.interpretar("Permission Denial: can't dump thermalservice") == null);

        System.out.println("Regras sem os sensores do chip (só bateria):");
        Termostato x = new Termostato();
        int p2 = fica(x, 2, 340);
        confere("frio sobe aos poucos (" + p2 + "% em 2 s) até o máximo", p2 == 20 && fica(x, 10, 340) == 100);
        confere("40,0 °C desliga na hora", fica(x, 2, 400) == 0 && x.modo() == Termostato.Modo.QUENTE);
        confere("continua desligado em 38,1 °C", fica(x, 60, 381) == 0 && x.modo() == Termostato.Modo.QUENTE);
        confere("volta em 38,0 °C, ainda sem calor", fica(x, 40, 380) == 0 && x.modo() == Termostato.Modo.SEGURANDO);
        for (int t = 379; t >= 365; t--) fica(x, 10, t);
        confere("esfriando devagar até 36,5 °C esquenta 65%, sem alarme de vento", x.potencia() == 65 && x.modo() == Termostato.Modo.SEGURANDO);
        confere("superfície em 44 °C desliga", fica(x, 2, 350, 440, 80, true, 0, false, true) == 0 && x.modo() == Termostato.Modo.QUENTE);
        x = new Termostato();
        confere("superfície em 42,5 °C limita a 30%", fica(x, 20, 340, 425, 80, true, 0, false, true) == 30);
        confere("aquecimento grave do Android desliga", fica(x, 2, 350, 380, 80, true, 3, false, true) == 0);
        x = new Termostato();
        confere("aquecimento moderado limita a 30%", fica(x, 20, 340, 380, 80, true, 2, false, true) == 30);
        x = new Termostato();
        confere("sem leitura rápida limita a 40%", fica(x, 20, 340, -1, 80, true, 0, false, false) == 40);
        x = new Termostato();
        confere("11% fora do carregador ainda esquenta", fica(x, 20, 340, 380, 11, false, 0, false, true) == 100);
        confere("10% fora do carregador desliga", fica(x, 2, 340, 380, 10, false, 0, false, true) == 0 && x.modo() == Termostato.Modo.BATERIA_BAIXA);
        confere("não religa em 12% sem carregador", fica(x, 10, 340, 380, 12, false, 0, false, true) == 0);
        confere("religa ao conectar o carregador", fica(x, 10, 340, 380, 12, true, 0, false, true) == 100);
        confere("sem leitura de temperatura desliga", fica(x, 2, -1) == 0 && x.modo() == Termostato.Modo.SEM_LEITURA);
        x = new Termostato();
        confere("travado com 37,5 °C esquenta no máximo na hora", fica(x, 2, 375, 380, 80, true, 0, true, true) == 100 && x.modo() == Termostato.Modo.DESTRAVANDO);
        confere("travado com a bateria em 38 °C não força", fica(x, 100, 380, 380, 80, true, 0, true, true) == 0);
        confere("depois de 2 min volta ao normal e não desliga", fica(x, 100, 340, 380, 80, true, 0, true, true) == 100 && x.modo() == Termostato.Modo.AQUECENDO);
        cargaBaixa();
        x = new Termostato();
        fica(x, 60, 375);
        confere("queda de 0,6 °C liga no máximo na hora", fica(x, 2, 369) == 100 && x.modo() == Termostato.Modo.VENTO);
        fica(x, 24, 369); fica(x, 2, 373);
        confere("subiu 0,4 °C, solta o máximo devagar (" + x.potencia() + "%)", x.modo() == Termostato.Modo.SEGURANDO && x.potencia() == 96);
        x = new Termostato();
        fica(x, 60, 386); x.esquecerHistorico();
        confere("troca de sensor não vira alarme de vento", fica(x, 2, 372) < 100 && x.modo() == Termostato.Modo.SEGURANDO);

        x = new Termostato();
        fica(x, 20, 340); agora += 2000;
        confere("carro parado há 1 hora pausa o calor", x.passo(agora, 340, -1, -1, 380, 80, true, 0, false, true, true) == 0 && x.modo() == Termostato.Modo.PARADO);
        confere("voltou a andar, volta a esquentar", fica(x, 12, 340) == 100);
        x = new Termostato(); int maiorTemp = 0, passosQuente = 0; double tv = 34.5;
        for (int s = 0; s < 12 * 3600; s += 2) {
            agora += 2000;
            double perda = (s / 1800) % 2 == 0 ? 0.40 : 0.90;
            int p = x.passo(agora, (int) Math.round(tv * 10), -1, -1, 390, 80, true, 0, false, true, false);
            tv += 2 * (3.4 + 8.0 * p / 100 - perda * (tv - 26)) / 190;
            maiorTemp = Math.max(maiorTemp, (int) Math.round(tv * 10)); if (x.modo() == Termostato.Modo.QUENTE) passosQuente++;
        }
        confere(String.format("12 horas simuladas, com e sem vento: maior %.1f °C, fim %.1f °C", maiorTemp / 10.0, tv), maiorTemp < 385 && tv > 36 && passosQuente == 0);

        chip();

        System.out.println("Simulação aproximada, ambiente 26 °C, aquecedor de 8 W:");
        simula("parado, com app", 26, 0.40, 26, 0.40, true, 34.5);
        simula("vento comum, sem app", 26, 0.40, 26, 0.90, false, 34.5);
        simula("vento comum, com app", 26, 0.40, 26, 0.90, true, 34.5);
        simula("ar gelado direto, com app", 26, 0.40, 12, 1.10, true, 34.5);

        if (parte.equals("tudo")) { aquecedor("uso"); aquecedor("parada"); }
        fim();
    }

    static void fim() {
        System.out.println(falhas == 0 ? "TUDO CERTO" : falhas + " FALHA(S)");
        if (falhas > 0) System.exit(1);
    }

    static void aquecedor(String parte) throws Exception {
        System.out.println("Aquecedor neste PC (2 fios), " + parte + ":");
        com.sun.management.OperatingSystemMXBean so = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        Aquecedor q = new Aquecedor(2, () -> { });
        if (parte.equals("uso")) for (int p : new int[] {0, 50, 100}) {
            q.potencia(p); Thread.sleep(400);
            long c = so.getProcessCpuTime(), t = System.nanoTime(); Thread.sleep(2000);
            double uso = 100.0 * (so.getProcessCpuTime() - c) / (System.nanoTime() - t) / 2;
            confere(String.format("pedido %d%%, uso medido %.0f%%", p, uso), Math.abs(uso - p) <= 15);
        }
        if (parte.equals("uso")) { q.parar(); return; }
        q.potencia(100);
        Thread.sleep(15_900);
        long c = so.getProcessCpuTime(), t = System.nanoTime(); Thread.sleep(1500);
        double uso = 100.0 * (so.getProcessCpuTime() - c) / (System.nanoTime() - t) / 2;
        confere(String.format("para sozinho 15 s depois da última ordem (uso %.0f%%)", uso), uso < 10);
        q.parar();
    }

    static int fc(Termostato x, int seg, int temp, int proc, int radio) { return fc(x, seg, temp, proc, radio, 380, 80, true, 0); }
    static int fc(Termostato x, int seg, int temp, int proc, int radio, int pele, int nivel, boolean carga, int termico) {
        int p = x.potencia();
        for (int i = 0; i < seg; i += 2) { agora += 2000; p = x.passo(agora, temp, proc, radio, pele, nivel, carga, termico, false, true, false); }
        return p;
    }

    static void chip() {
        System.out.println("Regras com processador e rádio:");
        Termostato x = new Termostato();
        confere("rádio em 39 °C esquenta forte", fc(x, 20, 360, 395, 390) >= 80 && x.modo() == Termostato.Modo.AQUECENDO);
        x = new Termostato();
        confere("só o processador frio também esquenta", fc(x, 20, 360, 390, 410) >= 80);
        x = new Termostato();
        int p = fc(x, 60, 370, 435, 435);
        confere("em 43,5 °C só segura (" + p + "%)", p == 28 && x.modo() == Termostato.Modo.SEGURANDO);
        confere("continua igual depois de 10 min na faixa", fc(x, 600, 370, 435, 435) == p);
        int q = fc(x, 20, 370, 470, 465);
        confere("em 47 °C diminui (" + q + "%)", q < p && q > 0);
        confere("processador em 50,0 °C para", fc(x, 4, 370, 500, 480) == 0 && x.modo() == Termostato.Modo.LIMITE);
        confere("continua parado em 47 °C", fc(x, 30, 370, 470, 470) == 0);
        confere("volta em 46 °C ou menos", fc(x, 30, 370, 440, 440) > 0 && x.modo() == Termostato.Modo.SEGURANDO);
        x = new Termostato(); fc(x, 20, 340, 390, 390);
        confere("só o rádio em 50,0 °C também para, vindo de 100%", fc(x, 6, 340, 480, 500) == 0);
        x = new Termostato(); fc(x, 60, 374, 435, 435);
        int v = fc(x, 2, 368, 430, 430);
        confere("vento sobe na hora (" + v + "%)", v >= 60 && x.modo() == Termostato.Modo.VENTO);
        confere("vento com chip em 50 °C não força", fc(x, 6, 362, 505, 500) == 0);
        x = new Termostato(); fc(x, 20, 360, 390, 390);
        confere("bateria em 40,0 °C desliga na hora", fc(x, 2, 400, 390, 390) == 0 && x.modo() == Termostato.Modo.QUENTE);
        x = new Termostato();
        confere("bateria em 39,0 °C não esquenta", fc(x, 30, 390, 410, 410) == 0);
        x = new Termostato(); fc(x, 20, 360, 390, 390);
        confere("superfície em 44 °C desliga na hora", fc(x, 2, 360, 390, 390, 440, 80, true, 0) == 0);
        confere("superfície em 42,5 °C limita a 30%", fc(new Termostato(), 20, 340, 390, 390, 425, 80, true, 0) == 30);
        confere("aquecimento grave do Android desliga", fc(new Termostato(), 20, 340, 390, 390, 380, 80, true, 3) == 0);
        confere("10% fora do carregador desliga", fc(new Termostato(), 20, 340, 390, 390, 380, 10, false, 0) == 0);

        destravar();
        System.out.println("Simulação com o chip (sensor a cada 10 s, chip calibrado nas gravações):");
        Sim a = new Sim(34.5);
        a.roda("aquecendo parado, 10 min", 600, 26, 0.40);
        confere("fica na faixa depois de aquecer", a.min60 >= 41.5 && a.max60 <= 46);
        a.roda("vento comum, 5 min", 300, 26, 0.90);
        confere("no vento o rádio não chega a 40 °C", a.menor >= 40);
        a.roda("vento acabou, 10 min", 600, 26, 0.40);
        a.roda("carro quente, 10 min", 600, 33, 0.40);
        confere("com o carro já quente ele não soma calor", a.p == 0 && a.soma / 600 <= 5);
        a.roda("ar gelado direto, 10 min", 600, 12, 1.10);
        Sim g = new Sim(28);
        g.roda("começando frio, 28 °C, 10 min", 600, 20, 0.40);
        Sim n = new Sim(34.5);
        n.liga = false; n.roda("sem app, vento comum, 5 min", 300, 26, 0.90);
        System.out.println("Mesmos testes com o chip esquentando diferente do medido:");
        for (double[] k : new double[][] {{8, 3}, {15, 3}, {11.5, 20}, {15, 15}, {8, 20}}) {
            Sim z = new Sim(34.5, k[0], k[1]); z.silencio = true; int pz = 0;
            z.roda("", 600, 26, 0.40); double ini = z.min60, fim = z.max60; pz += z.pausas;
            z.roda("", 600, 26, 0.90); double vMin = z.menor; pz += z.pausas;
            z.roda("", 600, 26, 0.40); pz += z.pausas;
            confere(String.format("chip +%.1f °C, atraso %.0f s: parado %.1f a %.1f, vento mínimo %.1f, pausas %d", k[0], k[1], ini, fim, vMin, pz), ini >= 41 && fim <= 47 && vMin >= 39.5 && pz <= 1);
        }
        Sim h = new Sim(34.5); double topoB = 0, frioR = 99; int pausas = 0;
        h.silencio = true; h.roda("", 600, 26, 0.40);
        for (int i = 0; i < 24; i++) { h.roda("", 1800, 26, i % 2 == 0 ? 0.40 : 0.90); topoB = Math.max(topoB, h.maiorBat); frioR = Math.min(frioR, h.menor); pausas += h.pausas; }
        confere(String.format("12 horas, com e sem vento: rádio mínimo %.1f, bateria máxima %.1f, pausas por 50 °C: %d", frioR, topoB, pausas), frioR >= 40 && topoB < 38.6 && pausas == 0);
    }

    static void cargaBaixa() {
        Termostato x = new Termostato();
        confere("31% não avisa, 30% avisa uma vez só", !x.avisarCarga(0, 31, false) && x.avisarCarga(2000, 30, false) && !x.avisarCarga(4000, 29, false) && !x.avisarCarga(900_000, 25, false));
        confere("no carregador não avisa", !x.avisarCarga(1_000_000, 25, true));
        confere("saiu do carregador avisa de novo", x.avisarCarga(1_002_000, 25, false));
        x.avisarCarga(1_004_000, 25, true);
        confere("cabo com mau contato não repete antes de 5 min", !x.avisarCarga(1_006_000, 25, false) && x.avisarCarga(1_304_000, 25, false));
        confere("com 10% ou carga desconhecida fica quieto", !new Termostato().avisarCarga(0, 10, false) && !new Termostato().avisarCarga(0, -1, false));
    }

    static void destravar() {
        System.out.println("GPS travado:");
        confere("com 10% de carga não esquenta nem travado", new Termostato().passo(agora += 2000, 330, 350, 355, 350, 10, false, 0, true, true, false) == 0);
        confere("celular quente demais não esquenta nem travado", new Termostato().passo(agora += 2000, 400, 430, 430, 390, 80, true, 0, true, true, false) == 0);
        confere("superfície quente limita a 30% mesmo travado", new Termostato().passo(agora += 2000, 340, 390, 390, 425, 80, true, 0, true, true, false) == 30);
        for (double[] k : new double[][] {{30.5, 20, 0.40}, {33, 26, 0.90}, {36.5, 26, 0.40}, {37.8, 30, 0.40}}) {
            Sim z = new Sim(k[0]); z.silencio = true;
            z.liga = false; z.roda("", 30, k[1], k[2]); z.liga = true;
            double antes = z.radioAgora();
            z.travado = true; z.roda("", 20, k[1], k[2]); double em20 = z.maiorRadio; double topo = z.maior;
            z.roda("", 100, k[1], k[2]); topo = Math.max(topo, z.maior); double topoB = z.maiorBat;
            z.travado = false; z.roda("", 900, k[1], k[2]); topo = Math.max(topo, z.maior); topoB = Math.max(topoB, z.maiorBat);
            confere(String.format("bateria %.1f: rádio de %.1f a %.1f em 20 s, maior %.1f, bateria até %.1f, depois %.1f a %.1f", k[0], antes, em20, topo, topoB, z.min60, z.max60), em20 >= 40 && topo < 53 && topoB < 39 && z.min60 >= 40 && z.max60 <= 46.5);
        }
    }

    /** Bateria: 190 J/°C. Chip acima da bateria: 3 °C + 11,5 °C a 100%, com atraso de 3 s. Rádio: 3,4 + 9,5 °C. */
    static final class Sim {
        final Termostato x = new Termostato();
        double bat, calor, menor, maior, maiorBat, min60, max60, soma, maiorRadio; boolean travado; int s, p, pausas, lb, lp, lr; boolean liga = true, silencio;
        final double ganho, atraso;
        Sim(double b) { this(b, 11.5, 3); }
        Sim(double b, double g, double at) { bat = b; ganho = g; atraso = at; }
        double radioAgora() { return bat + 3.4 + ganho * 0.83 * calor; }
        void roda(String nome, int seg, double amb, double perda) {
            menor = 99; maior = 0; maiorRadio = 0; maiorBat = 0; min60 = 99; max60 = 0; soma = 0; pausas = 0; int trocas = 0, antes = p;
            for (int i = 0; i < seg; i++, s++) {
                double proc = bat + 3 + ganho * calor, radio = bat + 3.4 + ganho * 0.83 * calor;
                if (s % 10 == 0) { lb = (int) Math.round(bat * 10); lp = (int) Math.round(proc * 10); lr = (int) Math.round(radio * 10); }
                if (s % 2 == 0 && liga) {
                    Termostato.Modo m = x.modo();
                    p = x.passo(s * 1000L, lb, lp, lr, 390, 80, true, 0, travado, true, false);
                    if (x.modo() == Termostato.Modo.LIMITE && m != x.modo()) pausas++;
                }
                if (Math.abs(p - antes) >= 30) trocas++; antes = p;
                calor += (p / 100.0 - calor) / atraso;
                bat += (3.4 + 8.0 * p / 100 - perda * (bat - amb)) / 190;
                menor = Math.min(menor, radio); maiorRadio = Math.max(maiorRadio, radio); maior = Math.max(maior, Math.max(proc, radio)); maiorBat = Math.max(maiorBat, bat); soma += p;
                if (seg - i <= 120) { min60 = Math.min(min60, radio); max60 = Math.max(max60, proc); }
            }
            if (!silencio) System.out.printf("  %-32s rádio mín %.1f, maior %.1f | últimos 2 min %.1f a %.1f | bateria %.1f | calor médio %.0f%%, fim %d%% | pausas %d, trancos %d%n", nome, menor, maior, min60, max60, bat, soma / seg, p, pausas, trocas);
        }
    }

    /** 10 min para aquecer e 10 min na segunda condição. 190 J/°C para o celular todo e 3,4 W de uso normal. */
    static void simula(String nome, double amb1, double perda1, double amb2, double perda2, boolean app, double inicio) {
        Termostato x = new Termostato();
        double temp = inicio, menor = 99, maior = 0, um = 0, partida = 0; int p = 0, trocas = 0, antes = 0;
        for (int s = 0; s < 1200; s++) {
            boolean dois = s >= 600;
            if (s % 2 == 0 && app) p = x.passo(s * 1000L, (int) Math.round(temp * 10), -1, -1, 390, 80, true, 0, false, true, false);
            if (Math.abs(p - antes) >= 40) trocas++;
            antes = p;
            temp += (3.4 + 8.0 * p / 100 - (dois ? perda2 : perda1) * (temp - (dois ? amb2 : amb1))) / 190;
            if (s == 599) partida = temp;
            if (s == 659) um = partida - temp;
            if (dois) menor = Math.min(menor, temp);
            maior = Math.max(maior, temp);
        }
        System.out.printf("  %-28s começa %.1f, cai %.1f no 1º minuto | fim %.1f | menor %.1f | maior %.1f | trancos %d%n", nome, partida, um, temp, menor, maior, trocas);
        if (app && maior >= 40) confere(nome + " passou de 40 °C", false);
    }
}
