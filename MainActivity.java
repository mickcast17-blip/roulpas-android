package fr.roulpas;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.*;
import android.widget.*;
import java.time.LocalDate;
import java.util.Locale;

public class MainActivity extends Activity {
    private TextView text;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        public void run() { show(); handler.postDelayed(this, 3000); }
    };

    static String format(float m) {
        return String.format(Locale.FRANCE, "%.2f km · %d pas", m / 1000, Math.round(m / 0.75f));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 120, 48, 48);
        text = new TextView(this);
        text.setTextSize(18);
        box.addView(text);
        button(box, "Démarrer le suivi", this::start);
        button(box, "Arrêter", () -> stopService(new Intent(this, TrackService.class)));
        String[][] modes = {{"Auto", "auto"}, {"Fauteuil", "f"}, {"Voiture", "v"}, {"Transports", "t"}};
        for (String[] m : modes)
            button(box, "Mode " + m[0], () -> { TrackService.prefs(this).edit().putString("mode", m[1]).apply(); show(); });
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);
    }

    private void button(LinearLayout box, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> action.run());
        box.addView(b);
    }

    private void start() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION, "android.permission.POST_NOTIFICATIONS"}, 1);
            return;
        }
        startForegroundService(new Intent(this, TrackService.class));
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) start();
    }

    private void show() {
        SharedPreferences p = TrackService.prefs(this);
        StringBuilder s = new StringBuilder("Mode : " + p.getString("mode", "auto")
            + (TrackService.running ? " · suivi actif" : " · arrêté") + "\n\n");
        for (int i = 0; i < 7; i++) {
            LocalDate day = LocalDate.now().minusDays(i);
            s.append(day.getDayOfMonth()).append('/').append(day.getMonthValue())
             .append(" : ").append(format(p.getFloat("f_" + day, 0))).append('\n');
            if (i == 0) s.append(String.format(Locale.FRANCE, "Voiture %.1f km · Transports %.1f km\n\n",
                p.getFloat("v_" + day, 0) / 1000, p.getFloat("t_" + day, 0) / 1000));
        }
        text.setText(s);
    }

    @Override protected void onResume() { super.onResume(); refresh.run(); }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(refresh); }
}
