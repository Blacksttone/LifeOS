package com.vaazhkai.tracker;

import android.content.Context;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.OpenableColumns;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Plays an alarm's chosen sound and vibration pattern, with its own volume and fade-in. */
final class AlarmSound {
    private AlarmSound() {}

    private static MediaPlayer player;
    private static Vibrator vibrator;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static int savedVolume = -1;
    private static Context app;

    static long[] pattern(String v) {
        switch (v == null ? "normal" : v) {
            case "off": return null;
            case "pulse": return new long[]{0, 200, 200, 200, 900};
            case "heartbeat": return new long[]{0, 120, 120, 260, 900};
            case "strong": return new long[]{0, 1500, 300};
            case "sos": return new long[]{0, 150, 100, 150, 100, 150, 300, 450, 150, 450, 150, 450, 300, 150, 100, 150, 100, 150, 1000};
            case "wave": return new long[]{0, 100, 80, 200, 80, 400, 80, 800, 600};
            default: return new long[]{0, 800, 600};
        }
    }

    static File soundFile(Context c, String key) {
        File dir = new File(c.getFilesDir(), "alarm_sounds");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, key + ".snd");
    }

    /** Copy a picked music file into app storage (max 20 MB). Returns its name, or null. */
    static String saveSound(Context c, String key, Uri uri) {
        if (!AlarmStyle.validKey(key) || uri == null) return null;
        String name = "Music file";
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && cur.getString(0) != null) name = cur.getString(0);
        } catch (Exception ignored) {}
        File out = soundFile(c, key);
        try (InputStream in = c.getContentResolver().openInputStream(uri); OutputStream o = new FileOutputStream(out)) {
            if (in == null) return null;
            byte[] buf = new byte[65536];
            long total = 0; int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 20L * 1024 * 1024) { o.close(); out.delete(); return null; }
                o.write(buf, 0, n);
            }
            return name;
        } catch (Exception e) { out.delete(); return null; }
    }

    static String toneName(Context c, String uri) {
        try { return RingtoneManager.getRingtone(c, Uri.parse(uri)).getTitle(c); } catch (Exception e) { return "Ringtone"; }
    }

    private static Uri defaultUri() {
        Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        return u;
    }

    /** Start the sound and vibration for an alarm. loop=false plays a short test. */
    static synchronized void start(Context c, JSONObject cfg, boolean loop) {
        stop();
        app = c.getApplicationContext();
        if (cfg == null) cfg = new JSONObject();
        String key = cfg.optString("key", "");
        String sound = cfg.optString("sound", "default");
        int vol = Math.max(5, Math.min(100, cfg.optInt("vol", 80)));
        final boolean ramp = cfg.optBoolean("ramp", false);

        // Volume: set the phone's alarm volume while ringing; put it back afterwards.
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        if (am != null && !"none".equals(sound)) {
            try {
                savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM);
                int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, Math.round(max * vol / 100f)), 0);
            } catch (Exception e) { savedVolume = -1; }
        }

        if (!"none".equals(sound)) {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            boolean ok = false;
            try {
                if ("file".equals(sound) && AlarmStyle.validKey(key) && soundFile(app, key).exists()) {
                    mp.setDataSource(soundFile(app, key).getPath());
                } else if ("tone".equals(sound) && !cfg.optString("soundUri", "").isEmpty()) {
                    mp.setDataSource(app, Uri.parse(cfg.optString("soundUri")));
                } else {
                    mp.setDataSource(app, defaultUri());
                }
                mp.setLooping(loop);
                mp.prepare();
                ok = true;
            } catch (Exception e) {
                try { mp.reset(); mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
                    mp.setDataSource(app, defaultUri()); mp.setLooping(loop); mp.prepare(); ok = true; } catch (Exception ignored) {}
            }
            if (ok) {
                player = mp;
                if (ramp) {
                    mp.setVolume(0.05f, 0.05f);
                    final long t0 = System.currentTimeMillis();
                    H.post(new Runnable() { @Override public void run() {
                        if (player != mp) return;
                        float f = Math.min(1f, 0.05f + (System.currentTimeMillis() - t0) / 30000f);
                        try { mp.setVolume(f, f); } catch (Exception ignored) {}
                        if (f < 1f) H.postDelayed(this, 500);
                    }});
                }
                mp.start();
            } else mp.release();
        }

        long[] p = pattern(cfg.optString("vib", "normal"));
        if (p != null) {
            Vibrator v;
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager) app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                v = vm == null ? null : vm.getDefaultVibrator();
            } else v = (Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                vibrator = v;
                try {
                    v.vibrate(VibrationEffect.createWaveform(p, loop ? 0 : -1),
                            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
                } catch (Exception ignored) {}
            }
        }
        if (!loop) H.postDelayed(AlarmSound::stop, 8000);
    }

    static synchronized void stop() {
        H.removeCallbacksAndMessages(null);
        if (player != null) { try { player.stop(); } catch (Exception ignored) {} player.release(); player = null; }
        if (vibrator != null) { try { vibrator.cancel(); } catch (Exception ignored) {} vibrator = null; }
        if (savedVolume >= 0 && app != null) {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            try { if (am != null) am.setStreamVolume(AudioManager.STREAM_ALARM, savedVolume, 0); } catch (Exception ignored) {}
            savedVolume = -1;
        }
    }
}
