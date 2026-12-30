package br.vigiagps.app;

/** O que mandar fazer quando o GPS trava. Nos testes, esquentar logo depois da trava resolveu 5 de 6 vezes, então reiniciar fica por último. Não usa nada do Android. */
final class Avisos {
    private Avisos() { }

    static String aoTravar(boolean esquentando, Termostato.Modo m) {
        if (!esquentando) return "Toque em Parar e depois em Vou dirigir, para esquentar.";
        switch (m) {
            case BATERIA_BAIXA: return "Conecte o carregador, para eu esquentar e tentar destravar.";
            case QUENTE: case PARADO: case SEM_LEITURA: return "Agora não posso esquentar.";
            default: return "Vou esquentar para tentar destravar. Espere 2 minutos antes de reiniciar.";
        }
    }

    static String seNaoVoltou(boolean esquentando, Termostato.Modo m) {
        if (!esquentando) return "Toque em Parar e depois em Vou dirigir. Só reinicie se não voltar em 2 minutos.";
        if (m == Termostato.Modo.BATERIA_BAIXA) return "Conecte o carregador. Só reinicie se não voltar em 2 minutos.";
        return "Se não estiver em túnel ou garagem, pare em local seguro e reinicie o celular.";
    }
}
