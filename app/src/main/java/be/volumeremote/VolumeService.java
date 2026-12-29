package be.volumeremote;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class VolumeService extends Service {
    static final int PORT = 8080;

    private ServerSocket serverSocket;
    private volatile boolean running = false;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;
    private AudioManager audio;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startAsForeground();
        if (!running) {
            running = true;
            audio = (AudioManager) getSystemService(AUDIO_SERVICE);

            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "volumeremote:server");
            wakeLock.acquire();

            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "volumeremote:wifi");
            wifiLock.acquire();

            new Thread(this::serve).start();
        }
        return START_STICKY;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                    new NotificationChannel("vol", "Volume Remote", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "vol");
        } else {
            b = new Notification.Builder(this);
        }
        Notification n = b.setContentTitle("Volume Remote actief")
                .setContentText("Bereikbaar op poort " + PORT)
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    private void serve() {
        try {
            serverSocket = new ServerSocket(PORT);
            while (running) {
                final Socket c = serverSocket.accept();
                new Thread(() -> handle(c)).start();
            }
        } catch (IOException ignored) {
        }
    }

    private void handle(Socket c) {
        try (Socket s = c) {
            s.setSoTimeout(5000);
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1));
            String line = in.readLine();
            if (line == null) return;
            String h;
            while ((h = in.readLine()) != null && !h.isEmpty()) { /* headers negeren */ }

            String[] parts = line.split(" ");
            String raw = parts.length > 1 ? parts[1] : "/";
            Uri uri = Uri.parse("http://x" + raw);
            String path = uri.getPath();

            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            String body;
            String type = "application/json";

            if ("/set".equals(path)) {
                try {
                    int lvl = Integer.parseInt(uri.getQueryParameter("level"));
                    lvl = Math.max(0, Math.min(100, lvl));
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(lvl * max / 100f), 0);
                } catch (Exception ignored) {
                }
                body = levelJson(max);
            } else if ("/get".equals(path)) {
                body = levelJson(max);
            } else {
                body = readAsset("index.html");
                type = "text/html; charset=utf-8";
            }

            byte[] data = body.getBytes(StandardCharsets.UTF_8);
            OutputStream out = s.getOutputStream();
            String head = "HTTP/1.1 200 OK\r\nContent-Type: " + type
                    + "\r\nContent-Length: " + data.length
                    + "\r\nConnection: close\r\n\r\n";
            out.write(head.getBytes(StandardCharsets.ISO_8859_1));
            out.write(data);
            out.flush();
        } catch (IOException ignored) {
        }
    }

    private String levelJson(int max) {
        int cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        return "{\"level\":" + Math.round(cur * 100f / max) + "}";
    }

    private String readAsset(String name) throws IOException {
        try (InputStream is = getAssets().open(name);
             ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        super.onDestroy();
    }
}
