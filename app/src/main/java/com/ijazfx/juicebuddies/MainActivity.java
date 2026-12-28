package com.ijazfx.juicebuddies;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

/** Hosts the animated page from assets and feeds it a reading every second. */
public final class MainActivity extends Activity {
    private static final String KEY_ASKED = "asked";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::update;
    private PowerMeter meter;
    private WebView web;
    private boolean ready;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"}) // bundled page only, no internet permission
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        meter = new PowerMeter(this);
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(0x1D, 0x2B, 0x53));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Juice");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                ready = true;
                offerPopup();
                update();
            }
        });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        if (Settings.canDrawOverlays(this)) {
            WatchService.start(this);
            if (ready) web.evaluateJavascript("juiceSetup(false)", null);
        }
        update();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }

    private void update() {
        handler.removeCallbacks(tick);
        if (ready) {
            Reading reading = meter.read();
            web.evaluateJavascript("juice(" + reading.toJson() + ")", null);
            // Fine to stay lit while power comes in, but not while it is being drained.
            if (reading.direction > 0) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        handler.postDelayed(tick, 1000);
    }

    private void offerPopup() {
        SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        if (!Settings.canDrawOverlays(this) && !prefs.getBoolean(KEY_ASKED, false)) {
            web.evaluateJavascript("juiceSetup(true)", null);
        }
    }

    /** Called from the page, on a WebView thread. */
    private final class Bridge {
        @JavascriptInterface
        public void allowPopup() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                } else {
                    openOverlaySettings();
                }
            });
        }

        @JavascriptInterface
        public void later() {
            runOnUiThread(() -> getPreferences(MODE_PRIVATE).edit().putBoolean(KEY_ASKED, true).apply());
        }

        @JavascriptInterface
        public void openUsbSwitch() {
            runOnUiThread(MainActivity.this::openNotifications);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        openOverlaySettings(); // the watcher also works without a visible notification
    }

    private void openOverlaySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Open Settings > Apps > Special access > Display over other apps",
                    Toast.LENGTH_LONG).show();
        }
    }

    /** Only the system may change the power role, so show its USB notification instead. */
    @SuppressLint({"WrongConstant", "PrivateApi"})
    private void openNotifications() {
        try {
            Object statusBar = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(statusBar);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Toast.makeText(this, "Swipe down from the top and tap the USB notification", Toast.LENGTH_LONG).show();
        }
    }
}
