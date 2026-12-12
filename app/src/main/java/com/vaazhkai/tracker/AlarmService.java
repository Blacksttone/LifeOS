package com.vaazhkai.tracker;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/** Keeps a ringing alarm alive and plays its own sound and vibration. */
public class AlarmService extends Service {
    static volatile int currentIdx = -1;
    private static final long MAX_RING_MS = 10 * 60_000L;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) { stopSelf(); return START_NOT_STICKY; }
        int idx = intent.getIntExtra("idx", 0);
        AlarmStyle.markService(this);
        String title = intent.getStringExtra("title"), time = intent.getStringExtra("time"), rid = intent.getStringExtra("rid");
        Notification n = Alarms.build(this, idx, title, time, true, rid, Alarms.SILENT_CHANNEL);
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(Alarms.notifId(idx), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(Alarms.notifId(idx), n);
        } catch (Exception e) {
            Alarms.ringLegacy(this, idx, title, time, rid);
            stopSelf();
            return START_NOT_STICKY;
        }
        currentIdx = idx;
        AlarmSound.start(this, AlarmStyle.config(this, rid, idx, title, time), true);
        h.removeCallbacksAndMessages(null);
        h.postDelayed(() -> {   // stop ringing after 10 minutes; the notification stays
            AlarmSound.stop();
            if (Build.VERSION.SDK_INT >= 33) stopForeground(STOP_FOREGROUND_DETACH);
            else stopForeground(false);
            currentIdx = -1;
            stopSelf();
        }, MAX_RING_MS);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        AlarmSound.stop();
        currentIdx = -1;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
