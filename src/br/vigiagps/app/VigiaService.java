package br.vigiagps.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Mantém o GPS ligado, acompanha satélites e temperatura, avisa e, se pedido, esquenta o celular. A última posição fica só na memória e é gravada apenas se o GPS travar. */
public final class VigiaService extends Service {
    static final String PARAR = "br.vigiagps.app.PARAR", ESQUENTAR = "esquentar";
    static final String CANAL_FIXO = "vigia", CANAL_ALERTA = "alertas";
    private static final long TIQUE_MS = 2_000, REGISTRO_MS = 6_000, LEITURA_VALE_MS = 10_000, LIMITE_MS = 20 * 3600_000L, PARADO_MS = 3600_000L;
    /** 2 m/s, uns 7 km/h: acima do tremor normal do GPS parado. */
    private static final float ANDANDO = 2f;

    static volatile boolean ativo;
    static volatile Detector.Estado estado = Detector.Estado.PROCURANDO;
    static volatile int temperatura = -1, vistos, usados, sinal, potencia, processador = -1, radio = -1, pele = -1;
    static volatile boolean leituraRapida;
    static volatile boolean esquentando;
    static volatile Termostato.Modo modo = Termostato.Modo.DESLIGADO;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Detector detector;
    private Trava.Memoria memoria;
    private Location ultimaPosicao;
    private int carga = -1;
    private boolean carregando, travasFechadas;
    private Termostato termostato;
    private Aquecedor aquecedor;
    private Sensores sensores;
    private LocationManager lm;
    private PowerManager.WakeLock wakeLock;
    private TextToSpeech voz;
    private boolean vozPronta;
    private long comecou, ultimoRegistro, ultimoStatus, ultimoMovimento;

    private final LocationListener ouvinte = new LocationListener() {
        @Override public void onLocationChanged(Location l) {
            ultimaPosicao = l;
            if (l.hasSpeed() && l.getSpeed() >= ANDANDO) ultimoMovimento = SystemClock.elapsedRealtime();
        }
        @Override public void onProviderEnabled(String p) { }
        @Override public void onProviderDisabled(String p) { }
        @Override public void onStatusChanged(String p, int s, Bundle b) { }
    };

    private final GnssStatus.Callback satelites = new GnssStatus.Callback() {
        @Override public void onSatelliteStatusChanged(GnssStatus s) {
            int n = 0, u = 0;
            float[] cn0 = new float[s.getSatelliteCount()];
            for (int i = 0; i < cn0.length; i++) {
                float c = s.getCn0DbHz(i);
                if (c <= 0) continue;
                cn0[n++] = c;
                if (s.usedInFix(i)) u++;
            }
            Arrays.sort(cn0, 0, n);
            float soma = 0;
            int melhores = Math.min(4, n);
            for (int i = n - melhores; i < n; i++) soma += cn0[i];
            vistos = n;
            usados = u;
            sinal = melhores == 0 ? 0 : Math.round(soma / melhores);
            ultimoStatus = SystemClock.elapsedRealtime();
            detector.satelites(ultimoStatus, n, u);
        }
    };

    private final Runnable tique = new Runnable() {
        @Override public void run() {
            long t = SystemClock.elapsedRealtime();
            if (t - comecou >= LIMITE_MS) { Registro.evento(VigiaService.this, "Parou sozinho depois de 20 horas"); stopSelf(); return; }
            if (t - ultimoStatus > 10_000) { vistos = 0; usados = 0; sinal = 0; }
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int temp = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            Sensores.Leitura q = sensores.ultima();
            boolean rapida = q != null && t - q.t <= LEITURA_VALE_MS;
            if (rapida != leituraRapida) {
                leituraRapida = rapida;
                detector.esquecerTemperaturas();
                if (termostato != null) termostato.esquecerHistorico();
                Registro.evento(VigiaService.this, rapida ? "Leitura rápida de temperatura ligada" : "Perdi a leitura rápida de temperatura");
            }
            processador = rapida ? q.processador : -1;
            radio = rapida ? q.radio : -1;
            pele = rapida ? q.pele : -1;
            if (rapida) temp = q.bateria;
            carga = porcentagem(b);
            carregando = b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            memoria.guardar(t, temp, processador, radio, pele, vistos, usados, sinal, potencia);
            if (temp > 0) { temperatura = temp; avisar(radio > 0 ? detector.radio(t, radio, esquentando) : detector.temperatura(t, temp)); }
            avisar(detector.tique(t));
            estado = detector.estado();
            if (!travasFechadas && estado == Detector.Estado.OK) { travasFechadas = true; fecharTrava(null); }
            if (termostato != null) controlarCalor(t, temp);
            if (t - ultimoRegistro >= REGISTRO_MS) {
                ultimoRegistro = t;
                Religar.adiarDespertador(VigiaService.this);
                Registro.leitura(VigiaService.this, temperatura, processador, radio, pele, vistos, usados, sinal, estado.name(), potencia, modo.name());
                getSystemService(NotificationManager.class).notify(1, fixa());
            }
            handler.postDelayed(this, TIQUE_MS);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        criarCanais(this);
    }

    static void criarCanais(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CANAL_FIXO, "Vigia ligado", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel alerta = new NotificationChannel(CANAL_ALERTA, "Avisos de trava e de frio", NotificationManager.IMPORTANCE_HIGH);
        alerta.enableVibration(true);
        nm.createNotificationChannel(alerta);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && PARAR.equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (ativo) return START_REDELIVER_INTENT;
        // O Android fechou o app no meio e está ligando de novo com o mesmo pedido.
        boolean voltando = (flags & START_FLAG_REDELIVERY) != 0;
        lm = getSystemService(LocationManager.class);
        comecou = SystemClock.elapsedRealtime();
        ultimoStatus = comecou;
        ultimoMovimento = comecou;
        detector = new Detector(comecou);
        memoria = new Trava.Memoria();
        ultimaPosicao = null;
        travasFechadas = false;
        estado = Detector.Estado.PROCURANDO;
        vistos = usados = sinal = potencia = 0;
        modo = Termostato.Modo.DESLIGADO;
        esquentando = i != null && i.getBooleanExtra(ESQUENTAR, false);
        try {
            startForeground(1, fixa(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            lm.registerGnssStatusCallback(satelites, handler);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, ouvinte, Looper.getMainLooper());
        } catch (RuntimeException e) {
            Registro.evento(this, "Não consegui ligar: " + e.getClass().getSimpleName());
            if (voltando) Religar.avisar(this, esquentando, "O Android fechou o app às " + Registro.data("HH:mm:ss", Religar.ultimaLeitura(this)) + ".");
            stopSelf();
            return START_NOT_STICKY;
        }
        ativo = true;
        if (voltando) alertar("O Vigia voltou sozinho", "O Android tinha fechado o app às " + Registro.data("HH:mm:ss", Religar.ultimaLeitura(this)) + ".", null);
        Religar.ligou(this, esquentando);
        wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vigiagps:vigia");
        wakeLock.acquire(LIMITE_MS + 60_000);
        voz = new TextToSpeech(this, r -> {
            if (r != TextToSpeech.SUCCESS || voz == null) return;
            int l = voz.setLanguage(new Locale("pt", "BR"));
            vozPronta = l >= TextToSpeech.LANG_AVAILABLE;
        });
        leituraRapida = false;
        processador = radio = pele = -1;
        sensores = new Sensores(SystemClock::elapsedRealtime);
        if (esquentando) {
            termostato = new Termostato();
            // Deixa dois núcleos livres e com prioridade menor que a do Maps, para não travar a navegação.
            aquecedor = new Aquecedor(Math.max(1, Runtime.getRuntime().availableProcessors() - 2), () -> Process.setThreadPriority(5));
        }
        Registro.evento(this, esquentando ? "Começou a vigiar e esquentar" : "Começou a vigiar");
        handler.post(tique);
        return START_REDELIVER_INTENT;
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        Religar.cancelarDespertador(this);
        // Se nem chegou a ligar, continua valendo o aviso para ligar de novo.
        if (ativo) Religar.desligou(this);
        if (aquecedor != null) { aquecedor.parar(); aquecedor = null; }
        if (sensores != null) { sensores.parar(); sensores = null; }
        potencia = 0;
        esquentando = false;
        modo = Termostato.Modo.DESLIGADO;
        if (lm != null) { lm.removeUpdates(ouvinte); lm.unregisterGnssStatusCallback(satelites); }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (voz != null) { voz.shutdown(); voz = null; }
        if (ativo) Registro.evento(this, "Parou de vigiar");
        ativo = false;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    private void controlarCalor(long t, int temp) {
        Termostato.Modo antes = modo;
        potencia = termostato.passo(t, temp, processador, radio, pele, carga, carregando,
                getSystemService(PowerManager.class).getCurrentThermalStatus(), estado == Detector.Estado.TRAVADO, leituraRapida, t - ultimoMovimento >= PARADO_MS);
        aquecedor.potencia(potencia);
        // Nos primeiros 10 s a voz ainda está carregando.
        if (t - comecou >= 10_000 && termostato.avisarCarga(t, carga, carregando))
            alertar("Conecte o carregador", "Carga em " + carga + "%. Com " + Termostato.BATERIA_MIN + "% eu paro de esquentar e o GPS pode travar.", "Bateria em " + carga + " por cento. Conecte o carregador.");
        modo = termostato.modo();
        if (modo == antes) return;
        Registro.evento(this, "Calor: " + texto(modo) + (radio > 0
                ? String.format(new Locale("pt", "BR"), " (rádio %.1f, processador %.1f, bateria %.1f °C)", radio / 10f, processador / 10f, Math.max(0, temp) / 10f)
                : String.format(new Locale("pt", "BR"), " (%.1f °C)", Math.max(0, temp) / 10f)));
        if (modo == Termostato.Modo.QUENTE) alertar("Parei de esquentar", "O celular ficou quente demais. Volto quando ele baixar para 38 °C.", "O celular ficou quente. Parei de esquentar.");
        if (modo == Termostato.Modo.PARADO) alertar("Parei de esquentar", "Faz 1 hora que o carro não anda. Volto sozinho quando ele andar.", "Parei de esquentar porque o carro está parado há uma hora.");
        if (modo == Termostato.Modo.BATERIA_BAIXA) alertar("Parei de esquentar", "Bateria em " + Termostato.BATERIA_MIN + "% ou menos. Conecte o carregador.", "Bateria baixa. Conecte o carregador.");
    }

    private static int porcentagem(Intent b) {
        int nivel = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), escala = b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return nivel < 0 || escala <= 0 ? -1 : nivel * 100 / escala;
    }

    private int vezesLigado() { return Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1); }

    /** O aviso sai 30 s depois do último satélite: grava os dados daquele instante, não de agora. */
    private void abrirTrava() {
        long t = detector.travouEm();
        Trava x = Trava.nova(Registro.data("yyyy-MM-dd HH:mm:ss", System.currentTimeMillis() - (SystemClock.elapsedRealtime() - t)), t, memoria, esquentando ? "dirigir" : "vigiar");
        if (carga >= 0) x.poe("carga", carga).poe("carregando", carregando ? 1 : 0);
        x.poe("ligado_min", t / 60_000).poe("vezes_ligado", vezesLigado());
        Location l = ultimaPosicao;
        if (l != null && Math.abs(t - l.getElapsedRealtimeNanos() / 1_000_000) <= 120_000) {
            if (l.hasSpeed()) x.poe("kmh", Math.round(l.getSpeed() * 3.6f));
            x.poe("lat", String.format(Locale.ROOT, "%.5f", l.getLatitude())).poe("lon", String.format(Locale.ROOT, "%.5f", l.getLongitude()));
        }
        List<Trava> todas = Registro.travas(this);
        todas.add(x);
        Registro.salvarTravas(this, todas);
    }

    /** @param segundos quanto durou, ou null se o Vigia foi desligado no meio e o GPS já estava bom ao religar */
    private void fecharTrava(Long segundos) {
        List<Trava> todas = Registro.travas(this);
        boolean mudou = false;
        for (Trava x : todas) {
            if (!x.aberta()) continue;
            if (segundos != null) x.poe("fim", Trava.SOZINHO).poe("segundos", segundos);
            else x.poe("fim", x.le("vezes_ligado").equals(String.valueOf(vezesLigado())) ? Trava.SEM_REINICIAR : Trava.REINICIOU);
            x.poe("voltou", Registro.data("yyyy-MM-dd HH:mm:ss"));
            if (radio > 0) x.poe("radio_volta", radio);
            mudou = true;
        }
        if (mudou) Registro.salvarTravas(this, todas);
    }

    private void avisar(Detector.Aviso a) {
        if (a == Detector.Aviso.TRAVOU || a == Detector.Aviso.TRAVOU_FRIO) abrirTrava();
        if (a == Detector.Aviso.VOLTOU) fecharTrava(detector.duracaoTrava() / 1000);
        boolean peloRadio = radio > 0;
        String g = String.format(new Locale("pt", "BR"), peloRadio ? "rádio em %.1f °C" : "%.1f °C", (peloRadio ? radio : temperatura) / 10f);
        switch (a) {
            case ESFRIANDO:
                if (peloRadio) {
                    String fazer = !esquentando ? "Toque em Parar e depois em Vou dirigir, para esquentar." : modo == Termostato.Modo.BATERIA_BAIXA ? "Conecte o carregador para voltar a esquentar." : "Tire ele do vento frio.";
                    alertar("Rádio do GPS esfriando", "O " + g + ". Abaixo de 37 °C o GPS pode travar. " + fazer, "Atenção. O rádio do GPS está esfriando. " + fazer);
                } else alertar("Celular esfriando rápido", "Está em " + g + ". Tire ele do vento.", "Atenção. O celular está esfriando rápido. Tire ele do vento.");
                break;
            case TRAVOU_FRIO: alertar("GPS travou depois de esfriar", "Sem satélites, " + (peloRadio ? "" : "a ") + g + ". " + Avisos.aoTravar(esquentando, modo), "O GPS travou depois de esfriar. " + Avisos.aoTravar(esquentando, modo)); break;
            case TRAVOU: alertar("GPS sem satélites", "Se não estiver em túnel ou garagem, travou. " + (peloRadio ? "O " + g + ", não estava frio." : "A " + g + ", sem queda de temperatura.") + " " + Avisos.aoTravar(esquentando, modo), "O GPS ficou sem satélites."); break;
            case NAO_VOLTOU: alertar("GPS ainda travado", "O " + g + ". " + Avisos.seNaoVoltou(esquentando, modo), "O GPS ainda não voltou. " + Avisos.seNaoVoltou(esquentando, modo)); break;
            case SEM_SINAL_INICIO: alertar("GPS ainda sem satélites", "Vá para céu aberto. Se continuar assim, reinicie o celular.", null); break;
            case VOLTOU: alertar("GPS voltou", "Ficou " + detector.duracaoTrava() / 1000 + " segundos sem satélites.", "O GPS voltou."); break;
            default: break;
        }
    }

    private void alertar(String titulo, String texto, String fala) {
        Registro.evento(this, titulo + ". " + texto);
        getSystemService(NotificationManager.class).notify(2, new Notification.Builder(this, CANAL_ALERTA)
                .setSmallIcon(R.drawable.ic_notif).setContentTitle(titulo).setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto)).setContentIntent(abrir()).setAutoCancel(true).build());
        if (fala != null && vozPronta && voz != null) voz.speak(fala, TextToSpeech.QUEUE_ADD, null, titulo);
    }

    private Notification fixa() {
        PendingIntent parar = PendingIntent.getService(this, 1, new Intent(this, VigiaService.class).setAction(PARAR), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CANAL_FIXO).setSmallIcon(R.drawable.ic_notif).setOngoing(true)
                .setContentTitle("Vigiando: " + texto(estado))
                .setContentText(String.format(new Locale("pt", "BR"), "%.1f °C, %d satélites em uso%s", Math.max(0, temperatura) / 10f, usados,
                        esquentando ? ", calor em " + potencia + "%" : ""))
                .setContentIntent(abrir())
                .addAction(new Notification.Action.Builder(null, "Parar", parar).build()).build();
    }

    private PendingIntent abrir() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }

    static String texto(Termostato.Modo m) {
        switch (m) {
            case AQUECENDO: return "esquentando";
            case SEGURANDO: return "segurando a temperatura";
            case VENTO: return "esfriou rápido, esquentando mais";
            case QUENTE: return "parado, celular quente demais";
            case BATERIA_BAIXA: return "parado, bateria baixa";
            case SEM_LEITURA: return "parado, não consegui ler a temperatura";
            case DESTRAVANDO: return "esquentando forte para destravar";
            case LIMITE: return "pausado, passou de 50 °C";
            case PARADO: return "pausado, carro parado há 1 hora";
            default: return "desligado";
        }
    }

    static String texto(Detector.Estado e) {
        switch (e) {
            case OK: return "GPS bom";
            case FRACO: return "sinal fraco";
            case TRAVADO: return "GPS sem satélites";
            default: return "procurando satélites";
        }
    }
}
