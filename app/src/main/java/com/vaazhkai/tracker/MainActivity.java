package com.vaazhkai.tracker;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsets;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.webkit.WebViewAssetLoader;

public class MainActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net";
    private WebView web;
    final BackupFiles backups = new BackupFiles(this);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Keep the page clear of the status bar, navigation bar and keyboard (edge-to-edge on Android 15+).
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return loader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) {}
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(this), "AndroidBridge");

        setContentView(root);
        web.loadUrl("https://" + HOST + "/assets/index.html");

        ReminderScheduler.scheduleAll(this);
        try { Geo.registerAll(this, null); } catch (Exception ignored) {}
        if (Steps.allowed(this)) Steps.scheduleMidnight(this);
    }

    /** Back: let the page close an open screen first (task page, chat); otherwise leave the app. */
    private void handleBack() {
        if (web == null) { moveTaskToBack(true); return; }
        web.evaluateJavascript("window.__back ? window.__back() : false", v -> { if (!"true".equals(v)) moveTaskToBack(true); });
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { handleBack(); }

    /** Runs a script in the page from any thread. */
    void runJs(final String js) {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript(js, null); });
    }

    void requestLocationPermission(boolean background) {
        if (!background || !Geo.hasFine(this)) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 2);
        } else if (Build.VERSION.SDK_INT >= 29) {
            // On Android 11+ this opens the app's location settings, where the user picks "Allow all the time".
            requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 3);
        }
    }

    void openAppSettings() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception ignored) {}
    }

    void currentLocation(final String id) {
        if (!Geo.hasFine(this)) { runJs("window.__locationDone && window.__locationDone(" + org.json.JSONObject.quote(id) + ",null,null,null,'no_permission')"); return; }
        try {
            com.google.android.gms.location.LocationServices.getFusedLocationProviderClient(this)
                    .getCurrentLocation(com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY,
                            new com.google.android.gms.tasks.CancellationTokenSource().getToken())
                    .addOnSuccessListener(loc -> {
                        if (loc == null) runJs("window.__locationDone(" + org.json.JSONObject.quote(id) + ",null,null,null,'no_fix')");
                        else runJs("window.__locationDone(" + org.json.JSONObject.quote(id) + "," + loc.getLatitude() + "," + loc.getLongitude() + "," + loc.getAccuracy() + ",null)");
                    })
                    .addOnFailureListener(e -> runJs("window.__locationDone(" + org.json.JSONObject.quote(id) + ",null,null,null,'error')"));
        } catch (SecurityException e) {
            runJs("window.__locationDone(" + org.json.JSONObject.quote(id) + ",null,null,null,'no_permission')");
        }
    }

    void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    boolean notificationsAllowed() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == 52 || requestCode == 53) {
            final String key = !photoKey.isEmpty() ? photoKey
                    : getSharedPreferences("timer", MODE_PRIVATE).getString("pickKey", "");
            if (resultCode != RESULT_OK || data == null) { runJs("window.__soundPicked && window.__soundPicked('" + key + "', null)"); return; }
            if (requestCode == 52) {
                Uri u = data.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                String json;
                try {
                    json = u == null ? new org.json.JSONObject().put("sound", "none").toString()
                            : new org.json.JSONObject().put("sound", "tone").put("soundUri", u.toString()).put("soundName", AlarmSound.toneName(this, u.toString())).toString();
                } catch (Exception e) { json = "null"; }
                runJs("window.__soundPicked && window.__soundPicked('" + key + "', " + json + ")");
                return;
            }
            final Uri uri = data.getData();
            new Thread(() -> {
                String name = AlarmSound.saveSound(this, key, uri);
                String json = "null";
                try { if (name != null) json = new org.json.JSONObject().put("sound", "file").put("soundName", name).toString(); } catch (Exception ignored) {}
                runJs("window.__soundPicked && window.__soundPicked('" + key + "', " + json + ")");
            }).start();
            return;
        }
        if (requestCode == 51) {
            final String key = !photoKey.isEmpty() ? photoKey
                    : getSharedPreferences("timer", MODE_PRIVATE).getString("pickKey", "");
            final Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
            if (uri == null) { runJs("window.__photoPicked && window.__photoPicked('" + key + "', false)"); return; }
            new Thread(() -> {
                boolean ok = AlarmStyle.savePhoto(this, key, uri);
                runJs("window.__photoPicked && window.__photoPicked('" + key + "', " + ok + ")");
            }).start();
            return;
        }
        if (!backups.onResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data);
    }

    private String photoKey = "";

    void pickTone(String key, String current) {
        photoKey = key;
        getSharedPreferences("timer", MODE_PRIVATE).edit().putString("pickKey", key).apply();
        Intent i = new Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALL)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarm sound")
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
        if (current != null && current.startsWith("content://"))
            i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(current));
        try { startActivityForResult(i, 52); }
        catch (Exception e) { runJs("window.__soundPicked && window.__soundPicked('" + key + "', null)"); }
    }

    void pickMusic(String key) {
        photoKey = key;
        getSharedPreferences("timer", MODE_PRIVATE).edit().putString("pickKey", key).apply();
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(Intent.createChooser(i, "Choose a song"), 53); }
        catch (Exception e) { runJs("window.__soundPicked && window.__soundPicked('" + key + "', null)"); }
    }

    void pickPhoto(String key) {
        photoKey = key;
        getSharedPreferences("timer", MODE_PRIVATE).edit().putString("pickKey", key).apply();
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(Intent.createChooser(i, "Choose a photo"), 51); }
        catch (Exception e) { runJs("window.__photoPicked && window.__photoPicked('" + key + "', false)"); }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (web != null) web.evaluateJavascript("window.__notifChanged && window.__notifChanged()", null);
        if (requestCode == 7) {
            if (Steps.allowed(this)) {
                Steps.scheduleMidnight(this);
                Steps.startLive(this, () -> runJs("window.__steps && window.__steps(" + Steps.todaySteps(this) + "," + Steps.prevJson(this) + ")"));
            }
            if (web != null) web.evaluateJavascript("window.__stepsChanged && window.__stepsChanged()", null);
        }
        if (requestCode == 2 || requestCode == 3) {
            try { Geo.registerAll(this, null); } catch (Exception ignored) {}
            if (web != null) web.evaluateJavascript("window.__locChanged && window.__locChanged()", null);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Back from Settings: the location permission may have changed.
        if (web != null) web.evaluateJavascript("window.__locChanged && window.__locChanged()", null);
        if (web != null) web.evaluateJavascript("window.__stepsChanged && window.__stepsChanged()", null);
        Steps.startLive(this, () -> runJs("window.__steps && window.__steps(" + Steps.todaySteps(this) + "," + Steps.prevJson(this) + ")"));
    }

    @Override
    protected void onPause() {
        super.onPause();
        Steps.stopLive(this);
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
