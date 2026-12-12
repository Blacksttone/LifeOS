package com.vaazhkai.tracker;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Per-alarm look (message, photo, animation, colour) and the countdown timer. */
final class AlarmStyle {
    static final int TIMER_IDX = 950;
    private AlarmStyle() {}

    static boolean validKey(String k) { return k != null && k.matches("[A-Za-z0-9_-]{1,60}"); }

    static File photoFile(Context c, String key) {
        File dir = new File(c.getFilesDir(), "alarm_photos");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, key + ".jpg");
    }

    /** Copy a picked image into app storage, scaled down to at most 1600 px. */
    static boolean savePhoto(Context c, String key, Uri uri) {
        if (!validKey(key) || uri == null) return false;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / s > 1600) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            Bitmap b;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, o2); }
            if (b == null) return false;
            try (FileOutputStream out = new FileOutputStream(photoFile(c, key))) { b.compress(Bitmap.CompressFormat.JPEG, 85, out); }
            b.recycle();
            return true;
        } catch (Exception e) { return false; }
    }

    static Bitmap loadPhoto(Context c, String key, int maxSide) {
        if (!validKey(key)) return null;
        File f = photoFile(c, key);
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / s > maxSide) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        return BitmapFactory.decodeFile(f.getPath(), o2);
    }

    static String thumb(Context c, String key) {
        Bitmap b = loadPhoto(c, key, 360);
        if (b == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 75, out);
        b.recycle();
        return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    static void removePhoto(Context c, String key) {
        if (validKey(key)) { File f = photoFile(c, key); if (f.exists()) f.delete(); }
    }

    private static SharedPreferences timerPrefs(Context c) { return c.getApplicationContext().getSharedPreferences("timer", Context.MODE_PRIVATE); }

    /** The look for an alarm: from the timer settings or the saved reminder list. */
    static JSONObject config(Context c, String rid) { return config(c, rid, -1, null, null); }

    /** Find the alarm by id, then by its position, then by title and time. */
    static JSONObject config(Context c, String rid, int idx, String title, String time) {
        try {
            if ("timer".equals(rid)) return new JSONObject(timerPrefs(c).getString("cfg", "{}"));
            JSONArray a = ReminderScheduler.load(c);
            if (rid != null && !rid.isEmpty())
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o != null && rid.equals(o.optString("id"))) return o;
                }
            JSONObject byIdx = idx >= 0 ? a.optJSONObject(idx) : null;
            if (byIdx != null && (title == null || title.equals(byIdx.optString("title")))) return byIdx;
            if (title != null)
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o != null && title.equals(o.optString("title")) && (time == null || time.equals(o.optString("time")))) return o;
                }
        } catch (Exception ignored) {}
        return new JSONObject();
    }

    /** Remember what the last real alarm used, so the app can show it in Customise. */
    static void noteRing(Context c, String rid, int idx, JSONObject cfg, String photoKey, boolean photo) {
        try {
            JSONObject o = new JSONObject().put("rid", rid == null ? "" : rid).put("idx", idx).put("found", cfg.length() > 0)
                    .put("key", photoKey).put("photo", photo).put("sound", cfg.optString("sound", "")).put("vib", cfg.optString("vib", ""))
                    .put("at", System.currentTimeMillis()).put("list", ReminderScheduler.load(c).length());
            timerPrefs(c).edit().putString("lastRing", o.toString()).apply();
        } catch (Exception ignored) {}
    }

    static void markService(Context c) { timerPrefs(c).edit().putLong("serviceAt", System.currentTimeMillis()).apply(); }

    static String lastRing(Context c) { return timerPrefs(c).getString("lastRing", "{}"); }

    private static PendingIntent timerIntent(Context c, String label) {
        Intent i = Alarms.extras(new Intent(c, ReminderReceiver.class).setAction("com.vaazhkai.tracker.TIMER"),
                TIMER_IDX, label, "Timer", true, "timer").putExtra("snooze", true);
        return PendingIntent.getBroadcast(c, 7800, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void startTimer(Context c, long seconds, String label, String cfg) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null || seconds <= 0) return;
        long at = System.currentTimeMillis() + seconds * 1000L;
        timerPrefs(c).edit().putString("cfg", cfg == null ? "{}" : cfg).putLong("end", at).apply();
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent show = PendingIntent.getActivity(c, 7801, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try { am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), timerIntent(c, label)); }
        catch (SecurityException e) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, timerIntent(c, label)); }
    }

    static void cancelTimer(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(timerIntent(c, ""));
        timerPrefs(c).edit().remove("end").apply();
        Alarms.stop(c, TIMER_IDX);
    }
}
