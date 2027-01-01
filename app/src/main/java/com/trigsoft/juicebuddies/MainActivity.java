package com.trigsoft.juicebuddies;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.Locale;

/** Hosts the animated page from assets and feeds it a reading every second. */
public final class MainActivity extends Activity implements TipListener {
    private static final String KEY_ASKED = "asked";
    private static final String KEY_TIPPED_AT = "tippedAt";
    private static final long LIT_MILLIS = 3 * 60_000;
    private static final long TIPS_DELAY_MILLIS = 1500;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::update;
    private final Runnable openTips = this::openTips;
    private PowerMeter meter;
    private WebView web;
    private TipJar tips;
    private String tipPrice;
    private boolean ready;
    private long litUntil;
    private String insetScript;
    private Mood shown;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"}) // bundled page only, no internet permission
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        meter = new PowerMeter(this);
        try {
            web = new WebView(this);
        } catch (RuntimeException e) { // WebView is missing, disabled or being updated
            showMessage();
            return;
        }
        web.setBackgroundColor(Color.rgb(0x1D, 0x2B, 0x53));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setTextZoom(100);
        web.getSettings().setAllowContentAccess(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Bridge(), "Juice");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                ready = true;
                sendInsets();
                offerPopup();
                showTip();
                update();
                handler.postDelayed(openTips, TIPS_DELAY_MILLIS);
            }

            /** Without this, a crash or low-memory kill of the page's process would take the app down. */
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                closePage();
                recreate();
                return true;
            }
        });
        setContentView(web);
        drawEdgeToEdge();
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web == null) return;
        web.onResume();
        if (tips != null) tips.refresh();
        showTip();
        litUntil = SystemClock.elapsedRealtime() + LIT_MILLIS;
        if (Settings.canDrawOverlays(this)) {
            WatchService.start(this);
            if (ready) web.evaluateJavascript("juiceSetup(false)", null);
        }
        update();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        closePage();
        if (tips != null) tips.close();
        super.onDestroy();
    }

    @Override
    public void onUserInteraction() {
        litUntil = SystemClock.elapsedRealtime() + LIT_MILLIS;
    }

    @Override
    public void onTipReady(String price) {
        tipPrice = price;
        showTip();
    }

    @Override
    public void onTipped() {
        getPreferences(MODE_PRIVATE).edit().putLong(KEY_TIPPED_AT, System.currentTimeMillis()).apply();
        showTip();
        if (ready) web.evaluateJavascript("juiceThanks()", null);
    }

    @Override
    public void onTipPending() {
        Toast.makeText(this, R.string.tip_pending, Toast.LENGTH_LONG).show();
    }

    private void showTip() {
        if (!ready) return;
        if (Heart.isShown(getPreferences(MODE_PRIVATE).getLong(KEY_TIPPED_AT, 0), System.currentTimeMillis())) {
            web.evaluateJavascript("juiceTipped()", null);
        } else if (tipPrice != null) {
            web.evaluateJavascript("juiceTip(" + JSONObject.quote(tipPrice) + ")", null);
        }
    }

    /** Contacts the store only once the screen is up, so that it never slows the opening. */
    private void openTips() {
        if (tips == null && web != null) tips = new TipJar(this, this);
    }

    private void closePage() {
        handler.removeCallbacks(tick);
        handler.removeCallbacks(openTips);
        ready = false;
        if (web == null) return;
        ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        web = null;
    }

    private void showMessage() {
        TextView message = new TextView(this);
        message.setText(R.string.webview_missing);
        message.setTextSize(18);
        message.setTextColor(Color.WHITE);
        message.setGravity(Gravity.CENTER);
        message.setPadding(64, 64, 64, 64);
        setContentView(message);
    }

    /** The scene fills the screen; the page keeps its text and buttons clear of the camera and gesture bar. */
    private void drawEdgeToEdge() {
        if (Build.VERSION.SDK_INT < 30) return;
        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(params);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setNavigationBarContrastEnforced(false);
        web.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            float density = getResources().getDisplayMetrics().density;
            insetScript = String.format(Locale.ROOT, "juiceInsets(%.1f,%.1f,%.1f,%.1f)", insets.top / density,
                    insets.bottom / density, insets.left / density, insets.right / density);
            sendInsets();
            return WindowInsets.CONSUMED;
        });
    }

    private void sendInsets() {
        if (ready && insetScript != null) web.evaluateJavascript(insetScript, null);
    }

    private void update() {
        handler.removeCallbacks(tick);
        if (web == null) return;
        if (ready) {
            Reading reading = meter.read();
            web.evaluateJavascript("juice(" + reading.toJson() + ")", null);
            Mood mood = new Mood(reading.percent, reading.direction);
            if (!mood.looksLike(shown)) { // keep the home screen in step while the app is open
                shown = mood;
                BuddyWidget.refresh(this);
            }
            // Stay lit for a while to be watched, then let the screen sleep as usual.
            boolean watching = reading.direction > 0 && SystemClock.elapsedRealtime() < litUntil;
            if (watching) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        handler.postDelayed(tick, 1000);
    }

    private void offerPopup() {
        SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        if (!Settings.canDrawOverlays(this) && !prefs.getBoolean(KEY_ASKED, false)) {
            boolean fromStore = "com.android.vending".equals(getPackageManager().getInstallerPackageName(getPackageName()));
            web.evaluateJavascript("juiceSetup(true," + fromStore + ")", null);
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
        public void tip() {
            runOnUiThread(() -> {
                if (tips != null) tips.tip();
            });
        }

        @JavascriptInterface
        public void later() {
            runOnUiThread(() -> getPreferences(MODE_PRIVATE).edit().putBoolean(KEY_ASKED, true).apply());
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
}
