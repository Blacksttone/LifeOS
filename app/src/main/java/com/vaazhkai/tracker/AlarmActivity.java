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
    private boolean insistent;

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
        Alarms.done(this, idx, rid);
        finish();
    }

    private void finishSnooze() {
        Alarms.snooze(this, idx, title, time, insistent, rid);
        finish();
    }

    private void finishTomorrow() {
        Alarms.tomorrow(this, idx, title, time, insistent, rid);
        finish();
    }

    private void finishDismiss() {
        Alarms.dismiss(this, idx);
        finish();
    }

    private final java.util.List<android.animation.Animator> running = new java.util.ArrayList<>();

    @Override
    protected void onDestroy() {
        for (android.animation.Animator a : running) a.cancel();
        running.clear();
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

    @SuppressLint("ClickableViewAccessibility")
    private void build() {
        for (android.animation.Animator a : running) a.cancel();
        running.clear();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(56), dp(24), dp(40));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#1E3A8A"), Color.parseColor("#0B1B3F")});
        root.setBackground(bg);

        TextView label = text(insistent ? "ALARM" : "REMINDER", 13, Color.parseColor("#93B4F5"), true);
        label.setLetterSpacing(0.25f);
        root.addView(label);

        // Pulsing rings with a gently ringing bell in the middle.
        FrameLayout pulse = new FrameLayout(this);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(220), dp(220));
        plp.topMargin = dp(20);
        root.addView(pulse, plp);
        for (int r = 0; r < 3; r++) {
            View ring = new View(this);
            GradientDrawable rd = new GradientDrawable();
            rd.setShape(GradientDrawable.OVAL);
            rd.setColor(Color.parseColor("#3360A5FA"));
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
        TextView bell = text(insistent ? "⏰" : "🔔", 46, Color.WHITE, false);
        GradientDrawable bd = new GradientDrawable();
        bd.setShape(GradientDrawable.OVAL);
        bd.setColor(Color.parseColor("#2563EB"));
        bell.setBackground(bd);
        bell.setElevation(dp(8));
        pulse.addView(bell, new FrameLayout.LayoutParams(dp(110), dp(110), Gravity.CENTER));
        android.animation.ObjectAnimator shake = android.animation.ObjectAnimator.ofFloat(bell, "rotation", 0f, -16f, 14f, -10f, 8f, -4f, 0f, 0f, 0f, 0f);
        shake.setDuration(1600);
        shake.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        shake.start();
        running.add(shake);

        TextView clock = text(time, 64, Color.WHITE, true);
        clock.setPadding(0, dp(8), 0, 0);
        root.addView(clock);
        TextView what = text(title, 26, Color.WHITE, true);
        what.setPadding(0, dp(6), 0, 0);
        root.addView(what);

        // Entrance: fade and slide up.
        View[] enter = {label, pulse, clock, what};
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

        setContentView(root);
    }
}
