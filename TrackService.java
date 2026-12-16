package fr.roulpas;

import android.app.*;
import android.content.*;
import android.location.*;
import android.os.*;
import java.time.LocalDate;
import java.util.*;

public class TrackService extends Service implements LocationListener {
    static boolean running;
    private LocationManager lm;
    private Location anchor;
    private boolean inVehicle;
    private long lastMove, slowSince, interval;
    private final ArrayDeque<long[]> recent = new ArrayDeque<>();

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("roulpas", MODE_PRIVATE); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (running) return START_STICKY;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("suivi", "Suivi", NotificationManager.IMPORTANCE_LOW));
        try {
            startForeground(1, notification());
            lm = getSystemService(LocationManager.class);
            lastMove = SystemClock.elapsedRealtime();
            request(5000);
            running = true;
        } catch (SecurityException e) { stopSelf(); }
        return START_STICKY;
    }

    private void request(long ms) {
        if (ms == interval) return;
        interval = ms;
        lm.removeUpdates(this);
        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, ms, 0, this, Looper.getMainLooper());
    }

    private Notification notification() {
        float m = prefs(this).getFloat("f_" + LocalDate.now(), 0);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "suivi")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(MainActivity.format(m))
            .setContentText(inVehicle ? "En véhicule" : "Suivi en cours")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build();
    }

    private void add(String key, float m) {
        String k = key + "_" + LocalDate.now();
        SharedPreferences p = prefs(this);
        p.edit().putFloat(k, Math.max(0, p.getFloat(k, 0) + m)).apply();
    }

    @Override public void onLocationChanged(Location l) {
        if (!l.hasAccuracy() || l.getAccuracy() > 25) return;
        long now = l.getElapsedRealtimeNanos() / 1000000;
        if (anchor == null) { anchor = l; return; }
        float d = anchor.distanceTo(l);
        float s = (now - anchor.getElapsedRealtimeNanos() / 1000000) / 1000f;
        if (s <= 0) return;
        float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : d / s * 3.6f;
        if (s > 600 || kmh > 150) { anchor = l; recent.clear(); return; }
        boolean moved = d >= Math.max(6, l.getAccuracy() * 0.6f);
        String mode = prefs(this).getString("mode", "auto");
        if (mode.equals("auto")) {
            if (kmh > 15) {
                if (!inVehicle) {
                    for (long[] r : recent) if (now - r[0] < 45000) { add("f", -r[1]); add("v", r[1]); }
                    recent.clear();
                    inVehicle = true;
                }
                slowSince = 0;
            } else if (inVehicle) {
                if (kmh >= 2) slowSince = 0;
                else if (slowSince == 0) slowSince = now;
                else if (now - slowSince > 180000) inVehicle = false;
            }
        } else inVehicle = !mode.equals("f");
        String k = mode.equals("auto") ? (inVehicle ? "v" : "f") : mode;
        if (moved) {
            add(k, d);
            if (k.equals("f")) recent.add(new long[]{now, (long) d});
            while (!recent.isEmpty() && now - recent.peek()[0] > 45000) recent.poll();
            anchor = l;
            lastMove = SystemClock.elapsedRealtime();
        } else if (s > 90) anchor = l;
        // Economie de batterie : GPS espacé après 3 minutes sans mouvement
        boolean idle = SystemClock.elapsedRealtime() - lastMove > 180000;
        request(idle ? 30000 : inVehicle ? 15000 : 5000);
        getSystemService(NotificationManager.class).notify(1, notification());
    }

    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}
    @Override public void onStatusChanged(String p, int s, Bundle b) {}

    @Override public void onDestroy() {
        running = false;
        if (lm != null) lm.removeUpdates(this);
    }
}
