package br.vigiagps.app;

import java.util.ArrayDeque;

/** Decide quanto esquentar (0 a 100%). Não usa nada do Android, para poder ser testado no PC. Temperaturas em décimos de °C. */
final class Termostato {
    static final int FORTE_ATE = 360, ALVO = 370, FOLGA = 380, DESLIGAR = 400;
    /** Processador e rádio andam juntos. O GPS travou com os dois perto de 36 °C, então a faixa fica bem acima disso. */
    static final int CHIP_FRIO = 400, FAIXA_MIN = 420, FAIXA_MAX = 450, CHIP_PARA = 500, CHIP_VOLTA = 460;
    /** Medido nas gravações: sem calor o chip fica uns 3,2 °C acima da bateria, e 100% somam uns 10 °C. A conta mira 43,0 °C. */
    static final int BATERIA_SEM_CALOR = 398;
    /** A bateria corta o calor aos poucos: 48% em 38,0 °C e zero em 38,8 °C. */
    static final int BATERIA_ZERO = 388;
    static final int MINIMO_VENTO = 60, REFORCO_VENTO = 15, REFORCO_FRIO = 25, AJUSTE_MAX = 50, RECUO_LIMITE = 10;
    static final int PELE_REDUZ = 425, PELE_DESLIGA = 440, PELE_VOLTA = 410;
    /** Queda de 0,5 °C em 20 s é vento: esquenta no máximo sem esperar a temperatura ficar baixa. */
    static final int QUEDA_VENTO = 5;
    static final long JANELA_MS = 20_000, SEGURAR_VENTO_MS = 60_000;
    /** Com o GPS travado, esquenta o máximo que a segurança deixa por este tempo. Nos testes ele voltou em 6 a 20 s. */
    static final long DESTRAVAR_MS = 120_000;
    /** O vento acabou quando a temperatura já subiu 0,4 °C desde o ponto mais frio. */
    static final int RECUPEROU = 4;
    static final int BATERIA_AVISO = 30, BATERIA_MIN = 10, BATERIA_VOLTA = 15;
    static final long REPETIR_AVISO_CARGA_MS = 300_000;
    /** Pontos por segundo. Desce devagar para não dar outro tranco de temperatura. */
    static final double SUBIDA = 10, DESCIDA = 2, SUBIDA_CHIP = 5, DESCIDA_CHIP = 4, CORTE_CHIP = 20, AJUSTE = 0.2, AJUSTE_FRIO = 1.5;
    /** Sem a leitura rápida ele enxerga 1 vez por minuto, então fica fraco. */
    static final int TETO_LEITURA_LENTA = 40, TETO_MORNO = 30;

    enum Modo { DESLIGADO, AQUECENDO, SEGURANDO, VENTO, QUENTE, BATERIA_BAIXA, SEM_LEITURA, DESTRAVANDO, PARADO, LIMITE }

    private final ArrayDeque<long[]> temperaturas = new ArrayDeque<>();
    private Modo modo = Modo.DESLIGADO;
    private long ventoAte, travadoDesde = -1, ultimo = -1, ultimoAvisoCarga = -1;
    private boolean quente, fraca, vento, chipQuente, chipFrio, avisouCarga;
    private int minVento;
    private double potencia, ajuste;

    Modo modo() { return modo; }
    int potencia() { return (int) Math.round(potencia); }

    /** Ao trocar de sensor, a diferença entre os dois não pode parecer uma queda. */
    void esquecerHistorico() { temperaturas.clear(); vento = false; }

    /**
     * @param temp    temperatura da bateria
     * @param proc    temperatura do processador, ou negativo se desconhecida
     * @param radio   temperatura do rádio, ou negativo se desconhecida
     * @param pele    temperatura da superfície, ou negativo se desconhecida
     * @param nivel   carga da bateria em %, ou negativo se desconhecida
     * @param parado  o carro está há muito tempo sem andar: provavelmente esqueceram ligado
     * @param termico PowerManager.getCurrentThermalStatus(): 2 = moderado, 3 ou mais = grave
     */
    int passo(long t, int temp, int proc, int radio, int pele, int nivel, boolean carregando, int termico, boolean travado, boolean leituraRapida, boolean parado) {
        double dt = ultimo < 0 ? 2 : Math.max(0, Math.min(10, (t - ultimo) / 1000.0));
        ultimo = t;
        if (temp <= 0) { esquecerHistorico(); return parar(Modo.SEM_LEITURA); }

        while (!temperaturas.isEmpty() && t - temperaturas.peekFirst()[0] > JANELA_MS) temperaturas.removeFirst();
        long max = temp;
        for (long[] x : temperaturas) max = Math.max(max, x[1]);
        temperaturas.addLast(new long[] {t, temp});
        boolean caindo = max - temp >= QUEDA_VENTO;
        if (caindo && temp < FOLGA) {
            if (!vento) { vento = true; minVento = temp; }
            ventoAte = t + SEGURAR_VENTO_MS;
        }
        if (vento) {
            minVento = Math.min(minVento, temp);
            if (t >= ventoAte || temp >= FOLGA || (!caindo && temp - minVento >= RECUPEROU)) vento = false;
        }

        if (temp >= DESLIGAR || pele >= PELE_DESLIGA || termico >= 3) quente = true;
        else if (temp <= FOLGA && pele <= PELE_VOLTA && termico < 2) quente = false;
        if (quente) return parar(Modo.QUENTE);

        if (!carregando && nivel >= 0 && nivel <= BATERIA_MIN) fraca = true;
        else if (carregando || nivel >= BATERIA_VOLTA) fraca = false;
        if (fraca) return parar(Modo.BATERIA_BAIXA);

        if (!travado) travadoDesde = -1;
        else if (travadoDesde < 0) travadoDesde = t;
        boolean destravar = travado && t - travadoDesde < DESTRAVAR_MS;
        if (parado) return parar(Modo.PARADO);

        if (leituraRapida && proc > 0 && radio > 0) return peloChip(dt, temp, proc, radio, termico == 2 || pele >= PELE_REDUZ, destravar);
        ajuste = 0;
        double quero;
        if (vento || temp < FORTE_ATE || destravar && temp < FOLGA) quero = 100;
        else if (temp < ALVO) quero = 100 - (temp - FORTE_ATE) * 7;
        else if (temp < FOLGA) quero = 30 - (temp - ALVO) * 3;
        else quero = 0;
        if (!leituraRapida) quero = Math.min(quero, TETO_LEITURA_LENTA);
        if (termico == 2 || pele >= PELE_REDUZ) quero = Math.min(quero, TETO_MORNO);

        if ((vento || destravar) && quero > potencia) potencia = quero;
        else if (quero > potencia) potencia = Math.min(quero, potencia + SUBIDA * dt);
        else potencia = Math.max(quero, potencia - DESCIDA * dt);
        modo = destravar ? Modo.DESTRAVANDO : vento ? Modo.VENTO : temp < FORTE_ATE ? Modo.AQUECENDO : Modo.SEGURANDO;
        return potencia();
    }

    /**
     * O mais frio dos dois manda esquentar e o mais quente manda parar. Os sensores só mudam a cada 10 s e o chip esquenta
     * em 3 s, então a força vem de uma conta pela bateria, com uma correção lenta. Reagir direto ao sensor faria subir e descer.
     */
    private int peloChip(double dt, int temp, int proc, int radio, boolean morno, boolean destravar) {
        int frio = Math.min(proc, radio), topo = Math.max(proc, radio);
        if (topo >= CHIP_PARA) { if (!chipQuente && !destravar) ajuste -= RECUO_LIMITE; chipQuente = true; }
        else if (topo <= CHIP_VOLTA) chipQuente = false;
        if (frio < CHIP_FRIO) chipFrio = true;
        else if (frio >= FAIXA_MIN) chipFrio = false;

        // Parado no limite, com reforço de vento ou destravando, a temperatura não diz se a conta está certa: não corrige.
        if (frio < CHIP_FRIO) ajuste += AJUSTE_FRIO * dt;
        else if (!chipQuente && !vento && !destravar && topo > FAIXA_MAX) ajuste -= AJUSTE * dt;
        else if (!chipQuente && !vento && !destravar && frio < FAIXA_MIN) ajuste += AJUSTE * dt;
        ajuste = Math.max(-AJUSTE_MAX, Math.min(AJUSTE_MAX, ajuste));

        double quero = BATERIA_SEM_CALOR - temp + ajuste;
        if (frio < CHIP_FRIO) quero += REFORCO_FRIO;
        if (vento) quero = Math.max(quero + REFORCO_VENTO, MINIMO_VENTO);
        if (destravar) quero = 100;
        quero = Math.max(0, Math.min(Math.min(100, (BATERIA_ZERO - temp) * 6), quero));
        if (morno) quero = Math.min(quero, TETO_MORNO);
        if (chipQuente) quero = 0;

        if ((vento || destravar) && quero > potencia) potencia = quero;
        else if (quero > potencia) potencia = Math.min(quero, potencia + SUBIDA_CHIP * dt);
        else potencia = Math.max(quero, potencia - (chipQuente ? CORTE_CHIP : DESCIDA_CHIP) * dt);
        modo = chipQuente ? Modo.LIMITE : destravar ? Modo.DESTRAVANDO : vento ? Modo.VENTO : chipFrio ? Modo.AQUECENDO : Modo.SEGURANDO;
        return potencia();
    }

    /** Fora do carregador com 30% ou menos: avisa uma vez a cada vez que sai do carregador. Abaixo do limite, quem avisa é o modo BATERIA_BAIXA. */
    boolean avisarCarga(long t, int nivel, boolean carregando) {
        if (carregando) { avisouCarga = false; return false; }
        if (avisouCarga || nivel <= BATERIA_MIN || nivel > BATERIA_AVISO) return false;
        if (ultimoAvisoCarga >= 0 && t - ultimoAvisoCarga < REPETIR_AVISO_CARGA_MS) return false;
        avisouCarga = true;
        ultimoAvisoCarga = t;
        return true;
    }

    private int parar(Modo m) { modo = m; potencia = 0; ajuste = 0; return 0; }
}
