package ru.artemzozula.mobileindicator;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static ru.artemzozula.mobileindicator.MonitorService.HttpsResult;

/** A foreground measurement. Android can switch the default route to cellular at any time. */
final class SurveyRun {
    static final int COUNT = 5;
    private static final ExecutorService HTTP = Executors.newFixedThreadPool(4);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Context context;
    private final Target target;
    private final Listener listener;
    private final List<WifiLink> readings = new ArrayList<>();
    private Future<?> sojkaTask, yandexTask;
    private volatile HttpsResult sojka, yandex;
    private long start;

    record Target(long handle, String gateway, String ssid) {
        static Target read(Context c, Network wifi) {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            RouterLink router = RouterLink.from(cm.getLinkProperties(wifi));
            return new Target(wifi.getNetworkHandle(), router.gateway(), RouterLink.ssid(c, wifi));
        }

        boolean matches(Target other) {
            return other != null && handle == other.handle && gateway.equals(other.gateway)
                    && (ssid.isEmpty() || ssid.equals(other.ssid));
        }

        Network current(Context context) {
            Network wifi = RouterLink.activeWifi(context);
            return wifi != null && matches(read(context, wifi)) ? wifi : null;
        }
    }

    interface Listener {
        void reading(int number, WifiLink link);
        void finished(Survey.Sample sample);
    }

    SurveyRun(Context context, Target target, Listener listener) {
        this.context = context.getApplicationContext();
        this.target = target;
        this.listener = listener;
    }

    void start() {
        Network wifi = target.current(context);
        if (wifi == null) {
            listener.finished(null);
            return;
        }
        start = SystemClock.elapsedRealtime();
        sojkaTask = HTTP.submit(() -> sojka = MonitorService.probeHttps(wifi, MonitorService.SOJKA_URL));
        yandexTask = HTTP.submit(() -> yandex = MonitorService.probeHttps(wifi, MonitorService.YANDEX_URL));
        tick();
    }

    private void tick() {
        Network wifi = target.current(context);
        WifiLink link = WifiLink.read(context, wifi);
        if (link == null) {
            cancel();
            listener.finished(null);
            return;
        }
        if (readings.size() < COUNT) {
            readings.add(link);
            listener.reading(readings.size(), link);
        }
        if (readings.size() < COUNT) handler.postDelayed(this::tick, 1000);
        else if ((sojka == null || yandex == null) && SystemClock.elapsedRealtime() - start < 10000)
            handler.postDelayed(this::tick, 300);
        else {
            cancel();
            HttpsResult timeout = new HttpsResult(-1, -1);
            listener.finished(new Survey.Sample(System.currentTimeMillis(), Survey.Signal.collect(readings),
                    sojka == null ? timeout : sojka, yandex == null ? timeout : yandex));
        }
    }

    void cancel() {
        handler.removeCallbacksAndMessages(null);
        if (sojkaTask != null) sojkaTask.cancel(true);
        if (yandexTask != null) yandexTask.cancel(true);
    }
}
