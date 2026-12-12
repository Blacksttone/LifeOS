package com.vaazhkai.tracker;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Full-screen reminder over the lock screen. Swipe the round handle right for Done,
 * left for Snooze.
 */
public class AlarmActivity extends Activity {
    private int idx;
    private String title, time, rid;
    private boolean insistent, preview, hasPhoto;
    private org.json.JSONObject cfgUsed = new org.json.JSONObject();
    private String msg = "", anim = "ring", theme = "blue", photoKey = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        read(getIntent());
        build();
        if (preview) AlarmSound.start(this, cfgUsed, true);   // hear the chosen sound too
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        read(intent);
        build();
    }

    @Override
    public void onBackPressed() {
        // Leave the reminder showing in notifications; the page just closes.
        super.onBackPressed();
    }

    private void read(Intent i) {
        idx = i.getIntExtra("idx", 0);
        title = i.getStringExtra("title");
        time = i.getStringExtra("time");
        rid = i.getStringExtra("rid");
        insistent = i.getBooleanExtra("insistent", false);
        if (title == null) title = "Reminder";
        if (time == null) time = "";
        preview = i.getBooleanExtra("preview", false);
        org.json.JSONObject cfg;
        try {
            String raw = i.getStringExtra("cfg");
            cfg = raw != null ? new org.json.JSONObject(raw) : AlarmStyle.config(this, rid, idx, title, time);
        } catch (Exception e) { cfg = new org.json.JSONObject(); }
        cfgUsed = cfg;
        msg = cfg.optString("msg", "");
        anim = cfg.optString("anim", "ring");
        theme = cfg.optString("theme", "blue");
        if ((rid == null || rid.isEmpty()) && !preview) {
            org.json.JSONObject o = ReminderScheduler.load(this).optJSONObject(idx);
            if (o != null) rid = o.optString("id", "");
        }
        photoKey = cfg.optString("key", "");
        if (photoKey.isEmpty()) photoKey = cfg.optString("id", "");
        if (photoKey.isEmpty() && rid != null) photoKey = rid;
        if (msg.isEmpty() && !preview && cfg.length() == 0) {
            org.json.JSONObject saved = AlarmStyle.config(this, rid);
            msg = saved.optString("msg", ""); anim = saved.optString("anim", anim); theme = saved.optString("theme", theme);
        }
        // A saved photo file is the source of truth; removing a photo deletes it.
        hasPhoto = AlarmStyle.validKey(photoKey) && AlarmStyle.photoFile(this, photoKey).exists();
        if (!hasPhoto && rid != null && !rid.equals(photoKey) && AlarmStyle.validKey(rid) && AlarmStyle.photoFile(this, rid).exists()) { photoKey = rid; hasPhoto = true; }
        if (!preview) AlarmStyle.noteRing(this, rid, idx, cfg, photoKey, hasPhoto);
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private void finishDone() {
        if (preview) { finish(); return; }
        Alarms.done(this, idx, rid);
        finish();
    }

    private void finishSnooze() {
        if (preview) { finish(); return; }
        Alarms.snooze(this, idx, title, time, insistent, rid);
        finish();
    }

    private void finishTomorrow() {
        if (preview) { finish(); return; }
        Alarms.tomorrow(this, idx, title, time, insistent, rid);
        finish();
    }

    private void finishDismiss() {
        if (preview) { finish(); return; }
        Alarms.dismiss(this, idx);
        finish();
    }

    private final java.util.List<android.animation.Animator> running = new java.util.ArrayList<>();

    @Override
    protected void onDestroy() {
        for (android.animation.Animator a : running) a.cancel();
        running.clear();
        if (preview) AlarmSound.stop();
        super.onDestroy();
    }

    private TextView pill(String s, boolean filled) {
        TextView b = text(s, 15, filled ? Color.parseColor("#0B1B3F") : Color.WHITE, true);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(28));
        if (filled) d.setColor(Color.WHITE); else { d.setColor(Color.TRANSPARENT); d.setStroke(dp(1.5f), Color.parseColor("#66FFFFFF")); }
        b.setBackground(d);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setClickable(true);
        return b;
    }

    private int[] colors() {
        switch (theme) {
            case "purple": return new int[]{0xFF5B21B6, 0xFF1E1038, 0xFF7C3AED};
            case "green": return new int[]{0xFF047857, 0xFF022C22, 0xFF10B981};
            case "orange": return new int[]{0xFFC2410C, 0xFF431407, 0xFFF97316};
            case "pink": return new int[]{0xFFBE185D, 0xFF3F0A22, 0xFFEC4899};
            case "black": return new int[]{0xFF1F2937, 0xFF030712, 0xFF4B5563};
            default: return new int[]{0xFF1E3A8A, 0xFF0B1B3F, 0xFF2563EB};
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void build() {
        for (android.animation.Animator a : running) a.cancel();
        running.clear();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(56), dp(24), dp(40));
        final int[] col = colors();
        FrameLayout frame = new FrameLayout(this);
        android.graphics.Bitmap photo = hasPhoto ? AlarmStyle.loadPhoto(this, photoKey, 1600) : null;
        if (photo != null) {
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(photo);
            frame.addView(iv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            // Slow zoom so the photo feels alive.
            if (!"none".equals(anim)) {
                android.animation.ObjectAnimator zx = android.animation.ObjectAnimator.ofFloat(iv, "scaleX", 1f, 1.08f);
                android.animation.ObjectAnimator zy = android.animation.ObjectAnimator.ofFloat(iv, "scaleY", 1f, 1.08f);
                for (android.animation.ObjectAnimator a : new android.animation.ObjectAnimator[]{zx, zy}) {
                    a.setDuration(9000); a.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                    a.setRepeatMode(android.animation.ValueAnimator.REVERSE); a.start(); running.add(a);
                }
            }
            View shade = new View(this);
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x88000000, 0x55000000, 0xEE000000}));
            frame.addView(shade, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        } else {
            frame.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{col[0], col[1]}));
        }
        frame.addView(root, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView label = text(preview ? "PREVIEW" : "timer".equals(rid) ? "TIMER" : insistent ? "ALARM" : "REMINDER", 13, Color.parseColor("#CCFFFFFF"), true);
        label.setLetterSpacing(0.25f);
        root.addView(label);

        // Pulsing rings with a gently ringing bell in the middle.
        FrameLayout pulse = new FrameLayout(this);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(220), dp(220));
        plp.topMargin = dp(20);
        root.addView(pulse, plp);
        int rings = "ring".equals(anim) || "pulse".equals(anim) ? 3 : "glow".equals(anim) ? 1 : 0;
        for (int r = 0; r < rings; r++) {
            View ring = new View(this);
            GradientDrawable rd = new GradientDrawable();
            rd.setShape(GradientDrawable.OVAL);
            rd.setColor((col[2] & 0x00FFFFFF) | 0x55000000);
            ring.setBackground(rd);
            pulse.addView(ring, new FrameLayout.LayoutParams(dp(110), dp(110), Gravity.CENTER));
            android.animation.ObjectAnimator sx = android.animation.ObjectAnimator.ofFloat(ring, "scaleX", 0.8f, 2f);
            android.animation.ObjectAnimator sy = android.animation.ObjectAnimator.ofFloat(ring, "scaleY", 0.8f, 2f);
            android.animation.ObjectAnimator al = android.animation.ObjectAnimator.ofFloat(ring, "alpha", 0.9f, 0f);
            for (android.animation.ObjectAnimator a : new android.animation.ObjectAnimator[]{sx, sy, al}) {
                a.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                a.setDuration(2400);
                a.setStartDelay(r * 800L);
                a.setInterpolator(new android.view.animation.DecelerateInterpolator());
                a.start();
                running.add(a);
            }
        }
        TextView bell = text("timer".equals(rid) ? "⌛" : insistent ? "⏰" : "🔔", 46, Color.WHITE, false);
        GradientDrawable bd = new GradientDrawable();
        bd.setShape(GradientDrawable.OVAL);
        bd.setColor(col[2]);
        bell.setBackground(bd);
        bell.setElevation(dp(8));
        pulse.addView(bell, new FrameLayout.LayoutParams(dp(110), dp(110), Gravity.CENTER));
        if ("ring".equals(anim)) {
            android.animation.ObjectAnimator shake = android.animation.ObjectAnimator.ofFloat(bell, "rotation", 0f, -16f, 14f, -10f, 8f, -4f, 0f, 0f, 0f, 0f);
            shake.setDuration(1600);
            shake.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            shake.start();
            running.add(shake);
        } else if ("bounce".equals(anim)) {
            android.animation.ObjectAnimator up = android.animation.ObjectAnimator.ofFloat(bell, "translationY", 0f, -dp(34), 0f, -dp(12), 0f, 0f);
            up.setDuration(1400);
            up.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            up.start();
            running.add(up);
        } else if ("glow".equals(anim)) {
            android.animation.ObjectAnimator gx = android.animation.ObjectAnimator.ofFloat(bell, "scaleX", 1f, 1.14f);
            android.animation.ObjectAnimator gy = android.animation.ObjectAnimator.ofFloat(bell, "scaleY", 1f, 1.14f);
            for (android.animation.ObjectAnimator a : new android.animation.ObjectAnimator[]{gx, gy}) {
                a.setDuration(1100); a.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                a.setRepeatMode(android.animation.ValueAnimator.REVERSE); a.start(); running.add(a);
            }
        }

        TextView clock = text(time, 64, Color.WHITE, true);
        clock.setPadding(0, dp(8), 0, 0);
        root.addView(clock);
        TextView what = text(title, 26, Color.WHITE, true);
        what.setPadding(0, dp(6), 0, 0);
        root.addView(what);

        TextView note = null;
        if (!msg.isEmpty()) {
            note = text(msg, 18, Color.parseColor("#E8FFFFFF"), false);
            note.setPadding(dp(8), dp(12), dp(8), 0);
            note.setLineSpacing(0, 1.15f);
            root.addView(note);
        }

        // Entrance: fade and slide up.
        View[] enter = note != null ? new View[]{label, pulse, clock, what, note} : new View[]{label, pulse, clock, what};
        for (int k = 0; k < enter.length; k++) {
            enter[k].setAlpha(0f);
            enter[k].setTranslationY(dp(24));
            enter[k].animate().alpha(1f).translationY(0).setStartDelay(80L * k).setDuration(450)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }

        View spacer = new View(this);
        root.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        // Swipe track: knob in the middle, drag right for Done, left for Snooze.
        final FrameLayout track = new FrameLayout(this);
        GradientDrawable tbg = new GradientDrawable();
        tbg.setColor(Color.parseColor("#26FFFFFF"));
        tbg.setCornerRadius(dp(40));
        track.setBackground(tbg);
        root.addView(track, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(76)));

        TextView left = text("‹‹  Snooze " + Alarms.SNOOZE_MIN + "m", 14, Color.parseColor("#CFDCF7"), true);
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START);
        llp.leftMargin = dp(20);
        track.addView(left, llp);
        TextView right = text("Done  ››", 14, Color.parseColor("#CFDCF7"), true);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END);
        rlp.rightMargin = dp(20);
        track.addView(right, rlp);

        final TextView knob = text("✓", 26, Color.parseColor("#1E3A8A"), true);
        GradientDrawable kbg = new GradientDrawable();
        kbg.setShape(GradientDrawable.OVAL);
        kbg.setColor(Color.WHITE);
        knob.setBackground(kbg);
        knob.setElevation(dp(6));
        track.addView(knob, new FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER));

        // Nudge the knob now and then so it's clear it can be swiped.
        final android.animation.ObjectAnimator nudge = android.animation.ObjectAnimator.ofFloat(knob, "translationX", 0f, dp(14), 0f, -dp(14), 0f, 0f, 0f);
        nudge.setDuration(2200);
        nudge.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        nudge.setStartDelay(900);
        nudge.start();
        running.add(nudge);

        final float[] startX = new float[1];
        knob.setOnTouchListener((v, e) -> {
            float max = (track.getWidth() - knob.getWidth()) / 2f - dp(6);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    nudge.cancel();
                    startX[0] = e.getRawX() - knob.getTranslationX();
                    knob.animate().scaleX(1.08f).scaleY(1.08f).setDuration(100).start();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float x = Math.max(-max, Math.min(max, e.getRawX() - startX[0]));
                    knob.setTranslationX(x);
                    right.setAlpha(x > 0 ? 1f : 0.55f);
                    left.setAlpha(x < 0 ? 1f : 0.55f);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    knob.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    float t = knob.getTranslationX();
                    if (t > max * 0.7f) { knob.animate().translationX(max).setDuration(120).withEndAction(this::finishDone).start(); }
                    else if (t < -max * 0.7f) { knob.animate().translationX(-max).setDuration(120).withEndAction(this::finishSnooze).start(); }
                    else knob.animate().translationX(0).setDuration(180).start();
                    return true;
            }
            return false;
        });

        TextView hint = text("Swipe right when done · left to snooze", 12, Color.parseColor("#93B4F5"), false);
        hint.setPadding(0, dp(10), 0, dp(16));
        root.addView(hint);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        TextView tomorrowBtn = pill("Remind tomorrow", true);
        TextView dismissBtn = pill("Dismiss", false);
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b1.rightMargin = dp(6);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b2.leftMargin = dp(6);
        buttons.addView(tomorrowBtn, b1);
        buttons.addView(dismissBtn, b2);
        root.addView(buttons, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        tomorrowBtn.setOnClickListener(v -> finishTomorrow());
        dismissBtn.setOnClickListener(v -> finishDismiss());

        View[] late = {track, hint, buttons};
        for (int k = 0; k < late.length; k++) {
            late[k].setAlpha(0f);
            late[k].setTranslationY(dp(30));
            late[k].animate().alpha(1f).translationY(0).setStartDelay(300L + 90L * k).setDuration(450)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }

        setContentView(frame);
    }
}
