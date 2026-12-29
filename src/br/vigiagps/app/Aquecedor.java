package br.vigiagps.app;

/** Gera calor fazendo contas inúteis no processador. Se ninguém renovar a ordem em 15 s, ele para sozinho. */
final class Aquecedor {
    private static final long PERIODO_NS = 100_000_000L, VALIDADE_NS = 15_000_000_000L;
    static volatile float sumidouro;

    private final Thread[] fios;
    private volatile int pct;
    private volatile long renovado = System.nanoTime();
    private volatile boolean vivo = true;

    Aquecedor(int quantos, Runnable aoIniciarFio) {
        fios = new Thread[quantos];
        for (int i = 0; i < quantos; i++) {
            fios[i] = new Thread(() -> { aoIniciarFio.run(); trabalhar(); }, "aquecedor-" + i);
            fios[i].setDaemon(true);
            fios[i].start();
        }
    }

    void potencia(int p) { renovado = System.nanoTime(); pct = Math.max(0, Math.min(100, p)); }

    void parar() {
        vivo = false;
        pct = 0;
        for (Thread f : fios) f.interrupt();
    }

    private void trabalhar() {
        float[] a = new float[1024];
        while (vivo) {
            int p = System.nanoTime() - renovado > VALIDADE_NS ? 0 : pct;
            if (p == 0) { dormir(200_000_000L); continue; }
            long ligado = PERIODO_NS * p / 100, ate = System.nanoTime() + ligado;
            float soma = 0;
            while (vivo && System.nanoTime() < ate) {
                for (int i = 0; i < a.length; i++) { a[i] = a[i] * 0.999f + 0.7f; soma += a[i]; }
            }
            sumidouro = soma;
            if (ligado < PERIODO_NS) dormir(PERIODO_NS - ligado);
        }
    }

    private void dormir(long ns) {
        try { Thread.sleep(ns / 1_000_000L); } catch (InterruptedException e) { /* parar() muda "vivo" antes de interromper */ }
    }
}
