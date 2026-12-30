package br.vigiagps.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;

/** Se o Vigia parar sem ninguém mandar (celular reiniciado ou app fechado pelo Android), avisa para ligar de novo com um toque. */
public final class Religar extends BroadcastReceiver {
    static final String RELIGAR = "religar";
    static final int AVISO = 3;
    /** Passou disso, a viagem já acabou: não incomoda. */
    private static final long RECENTE_MS = 3 * 3600_000L;
    /**
     * O Vigia adia este despertador a cada 6 s. Se ele morrer, o despertador toca e abre o app, e aí o Android religa o serviço na hora.
     * Sem isso, no teste, o Android esperou 3 minutos para religar.
     */
    private static final long DESPERTAR_MS = 20_000, ESPERA_VOLTAR_MS = 6_000;
    private static final String CONFERIR = "br.vigiagps.app.CONFERIR";

    private static SharedPreferences dados(Context c) { return c.getSharedPreferences("vigia", Context.MODE_PRIVATE); }

    static void ligou(Context c, boolean esquentar) {
        dados(c).edit().putBoolean("ligado", true).putBoolean("esquentar", esquentar).apply();
        c.getSystemService(NotificationManager.class).cancel(AVISO);
    }

    static void desligou(Context c) { dados(c).edit().putBoolean("ligado", false).apply(); }

    private static PendingIntent despertador(Context c) {
        return PendingIntent.getBroadcast(c, 3, new Intent(c, Religar.class).setAction(CONFERIR), PendingIntent.FLAG_IMMUTABLE);
    }

    static void adiarDespertador(Context c) {
        AlarmManager a = c.getSystemService(AlarmManager.class);
        long quando = SystemClock.elapsedRealtime() + DESPERTAR_MS;
        // Com a bateria em "Sem restrições" o Android deixa marcar a hora exata.
        if (a.canScheduleExactAlarms()) a.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, quando, despertador(c));
        else a.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, quando, despertador(c));
    }

    static void cancelarDespertador(Context c) { c.getSystemService(AlarmManager.class).cancel(despertador(c)); }

    /** Hora da última leitura gravada, ou 0. */
    static long ultimaLeitura(Context c) { return new File(c.getFilesDir(), "registro.csv").lastModified(); }

    static void avisar(Context c, boolean esquentar, String motivo) {
        VigiaService.criarCanais(c);
        String texto = motivo + " Toque aqui para ligar o Vigia de novo.";
        Registro.evento(c, "Vigia desligado. " + motivo);
        Intent abrir = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(RELIGAR, true).putExtra(VigiaService.ESQUENTAR, esquentar);
        c.getSystemService(NotificationManager.class).notify(AVISO, new Notification.Builder(c, VigiaService.CANAL_ALERTA)
                .setSmallIcon(R.drawable.ic_notif).setContentTitle("Vigia desligado").setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 2, abrir, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
    }

    @Override public void onReceive(Context c, Intent i) {
        if (!dados(c).getBoolean("ligado", false)) return;
        boolean esquentar = dados(c).getBoolean("esquentar", false);
        if (CONFERIR.equals(i.getAction())) {
            if (VigiaService.ativo) return;
            PendingResult p = goAsync();
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (!VigiaService.ativo) avisar(c, esquentar, "O Android fechou o app.");
                p.finish();
            }, ESPERA_VOLTAR_MS);
            return;
        }
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        desligou(c);
        if (System.currentTimeMillis() - ultimaLeitura(c) <= RECENTE_MS) avisar(c, esquentar, "O celular reiniciou.");
    }
}
