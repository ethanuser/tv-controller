package com.tvcontroller.ambient;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Stays running in the background and opens the ambient screen whenever the TV
 * wakes from standby (and once after a full boot), if auto-start is on.
 */
public class WatchService extends Service {
    static final String EXTRA_LAUNCH = "launch";
    private final Handler h = new Handler(Looper.getMainLooper());

    private final BroadcastReceiver screenOn = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { scheduleLaunch(); }
    };

    private final Runnable launch = () -> {
        if (Prefs.get(this, Prefs.AUTOSTART) == 0) return;
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    };

    static void start(Context c, boolean launch) {
        Intent i = new Intent(c, WatchService.class).putExtra(EXTRA_LAUNCH, launch);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    @Override public void onCreate() {
        super.onCreate();
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("ambient", "Ambient", NotificationManager.IMPORTANCE_MIN);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
            b = new Notification.Builder(this, "ambient");
        } else {
            b = new Notification.Builder(this);
        }
        startForeground(1, b.setSmallIcon(R.drawable.icon).setContentTitle("Ambient").build());
        registerReceiver(screenOn, new IntentFilter(Intent.ACTION_SCREEN_ON));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getBooleanExtra(EXTRA_LAUNCH, false)) scheduleLaunch();
        return START_STICKY;
    }

    private void scheduleLaunch() {
        h.removeCallbacks(launch);
        // Give the Fire TV home screen a moment to come up first, then go on top of it.
        h.postDelayed(launch, 2500);
    }

    @Override public void onDestroy() {
        unregisterReceiver(screenOn);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
