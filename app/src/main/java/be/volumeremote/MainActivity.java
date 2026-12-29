package be.volumeremote;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView info;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 48, 48, 48);

        info = new TextView(this);
        info.setTextSize(18);

        Button start = new Button(this);
        start.setText("Start server");
        start.setOnClickListener(v -> {
            Intent i = new Intent(this, VolumeService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        });

        Button stop = new Button(this);
        stop.setText("Stop server");
        stop.setOnClickListener(v -> stopService(new Intent(this, VolumeService.class)));

        Button battery = new Button(this);
        battery.setText("Batterij-optimalisatie uitzetten");
        battery.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + getPackageName()))));

        root.addView(info);
        root.addView(start);
        root.addView(stop);
        root.addView(battery);
        setContentView(root);

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        String ip = ip();
        if (ip == null) {
            info.setText("Geen wifi-verbinding gevonden.\n\nVerbind met je wifi en open de app opnieuw.");
        } else {
            info.setText("Open op de andere smartphone:\n\nhttp://" + ip + ":" + VolumeService.PORT
                    + "\n\nDruk eerst op Start server.\n");
        }
    }

    @SuppressWarnings("deprecation")
    private String ip() {
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        int a = wm.getConnectionInfo().getIpAddress();
        if (a == 0) return null;
        return (a & 255) + "." + ((a >> 8) & 255) + "." + ((a >> 16) & 255) + "." + ((a >> 24) & 255);
    }
}
