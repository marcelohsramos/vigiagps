package br.vigiagps.app;

import java.util.ArrayDeque;

/** Decide quando avisar. Não usa nada do Android, para poder ser testado no PC com as gravações reais. */
final class Detector {
    /** Queda de 3,0 °C em até 3 minutos. Nas gravações, a trava veio pouco depois de uma queda assim. */
    static final int QUEDA_DECIMOS = 30;
    static final long JANELA_QUEDA_MS = 180_000;
    /** Queda de 1,0 °C em até 30 s. Com vento comum ele travou depois de cair pouco mais de 2 °C. */
    static final int QUEDA_RAPIDA_DECIMOS = 10;
    static final long JANELA_RAPIDA_MS = 30_000;
    /** Nas travas gravadas o GPS começou a falhar com o rádio perto de 37 °C e parou entre 36 e 35 °C. Avisa 2 °C antes. */
    static final int RADIO_FRIO = 390;
    /** Quem sai com o celular frio e o calor ligado passa dos 39 °C em uns 30 s: não avisa nesse começo. */
    static final long ESPERA_ESQUENTANDO_MS = 60_000, ESPERA_MS = 10_000;
    static final long REPETIR_AVISO_FRIO_MS = 300_000;
    static final long FRIO_RECENTE_MS = 300_000;
    static final long SEM_SATELITE_MS = 30_000;
    /** Tempo para o calor tentar destravar antes de mandar reiniciar. */
    static final long NAO_VOLTOU_MS = 120_000;
    static final long SINAL_FRACO_MS = 15_000;
    static final long INICIO_SEM_SATELITE_MS = 120_000;
    static final int MIN_VISTOS = 3;
    static final int MIN_USADOS = 4;

    enum Estado { PROCURANDO, OK, FRACO, TRAVADO }
    enum Aviso { NENHUM, ESFRIANDO, TRAVOU, TRAVOU_FRIO, NAO_VOLTOU, SEM_SINAL_INICIO, VOLTOU }

    private final long inicio;
    private final ArrayDeque<long[]> temperaturas = new ArrayDeque<>();
    private Estado estado = Estado.PROCURANDO;
    private long ultimoVivo = -1, ultimoUso = -1, ultimoFrio = -1, ultimoAvisoFrio = -1, travouEm = -1, avisouTrava = -1, duracaoTrava;
    private boolean funcionou, avisouInicio, voltou;

    Detector(long agora) { inicio = agora; }

    Estado estado() { return estado; }
    long duracaoTrava() { return duracaoTrava; }
    long travouEm() { return travouEm; }

    /** Ao trocar de sensor, a diferença entre os dois não pode parecer uma queda. */
    void esquecerTemperaturas() { temperaturas.clear(); }

    /** Aviso de frio pelo rádio do GPS, que é quem trava. */
    Aviso radio(long t, int decimos, boolean esquentando) {
        if (decimos >= RADIO_FRIO) return Aviso.NENHUM;
        ultimoFrio = t;
        return t - inicio < (esquentando ? ESPERA_ESQUENTANDO_MS : ESPERA_MS) ? Aviso.NENHUM : avisoFrio(t);
    }

    /** Reserva pela bateria, só para quando o celular não deixa ler o rádio. */
    Aviso temperatura(long t, int decimos) {
        while (!temperaturas.isEmpty() && t - temperaturas.peekFirst()[0] > JANELA_QUEDA_MS) temperaturas.removeFirst();
        long max = decimos, maxRapido = decimos;
        for (long[] x : temperaturas) {
            max = Math.max(max, x[1]);
            if (t - x[0] <= JANELA_RAPIDA_MS) maxRapido = Math.max(maxRapido, x[1]);
        }
        temperaturas.addLast(new long[] {t, decimos});
        if (max - decimos < QUEDA_DECIMOS && maxRapido - decimos < QUEDA_RAPIDA_DECIMOS) return Aviso.NENHUM;
        ultimoFrio = t;
        return avisoFrio(t);
    }

    private Aviso avisoFrio(long t) {
        if (estado == Estado.TRAVADO) return Aviso.NENHUM;
        if (ultimoAvisoFrio >= 0 && t - ultimoAvisoFrio < REPETIR_AVISO_FRIO_MS) return Aviso.NENHUM;
        ultimoAvisoFrio = t;
        return Aviso.ESFRIANDO;
    }

    void satelites(long t, int vistos, int usados) {
        if (vistos >= MIN_VISTOS) ultimoVivo = t;
        if (usados >= MIN_USADOS) {
            if (estado == Estado.TRAVADO) { voltou = true; duracaoTrava = t - travouEm; }
            funcionou = true;
            estado = Estado.OK;
            ultimoUso = t;
        }
    }

    /** Chamar a cada poucos segundos, mesmo sem notícia do GPS: a trava é justamente o silêncio. */
    Aviso tique(long t) {
        if (voltou) { voltou = false; return Aviso.VOLTOU; }
        if (funcionou && estado != Estado.TRAVADO && t - ultimoVivo >= SEM_SATELITE_MS) {
            estado = Estado.TRAVADO;
            travouEm = ultimoVivo;
            avisouTrava = t;
            return ultimoFrio >= 0 && t - ultimoFrio <= FRIO_RECENTE_MS ? Aviso.TRAVOU_FRIO : Aviso.TRAVOU;
        }
        if (estado == Estado.TRAVADO && avisouTrava >= 0 && t - avisouTrava >= NAO_VOLTOU_MS) { avisouTrava = -1; return Aviso.NAO_VOLTOU; }
        if (estado == Estado.OK && t - ultimoUso >= SINAL_FRACO_MS) estado = Estado.FRACO;
        if (!funcionou && !avisouInicio && t - inicio >= INICIO_SEM_SATELITE_MS
                && (ultimoVivo < 0 || t - ultimoVivo >= SEM_SATELITE_MS)) {
            avisouInicio = true;
            return Aviso.SEM_SINAL_INICIO;
        }
        return Aviso.NENHUM;
    }
}
