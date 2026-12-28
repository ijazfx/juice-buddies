package com.ijazfx.usbdetector.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.hardware.usb.UsbDevice;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.ijazfx.usbdetector.App;
import com.ijazfx.usbdetector.adb.AdbConnection;
import com.ijazfx.usbdetector.adb.AdbKey;
import com.ijazfx.usbdetector.adb.AdbTransport;
import com.ijazfx.usbdetector.adb.RemoteDevice;
import com.ijazfx.usbdetector.adb.RemoteDevice.InstalledApp;
import com.ijazfx.usbdetector.usb.UsbAdbTransport;
import com.ijazfx.usbdetector.usb.UsbMonitor;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One ADB session: installed apps on one tab, live screen control on the other. */
public final class DeviceActivity extends Activity {
    static final String EXTRA_DEVICE = "device";

    private interface Task { void run() throws Exception; }

    private final ExecutorService commands = Executors.newSingleThreadExecutor();
    private final ExecutorService screen = Executors.newSingleThreadExecutor();
    private final Runnable onUsbChange = this::finishIfUnplugged;
    private final List<InstalledApp> allApps = new ArrayList<>();
    private final List<InstalledApp> shownApps = new ArrayList<>();

    private UsbMonitor monitor;
    private String deviceName;
    private volatile AdbTransport transport;
    private volatile RemoteDevice remote;
    private volatile boolean streaming;
    private boolean screenVisible;
    private boolean resumed;

    private TextView status;
    private LinearLayout appsPane;
    private LinearLayout screenPane;
    private EditText search;
    private CheckBox showSystem;
    private ArrayAdapter<InstalledApp> adapter;
    private RemoteScreenView screenView;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        monitor = App.monitor(this);
        deviceName = getIntent().getStringExtra(EXTRA_DEVICE);
        UsbDevice device = monitor.find(deviceName);
        if (device == null) {
            finish();
            return;
        }
        setTitle(UsbMonitor.describe(device));
        buildUi();
        monitor.addListener(onUsbChange);
        commands.execute(() -> connect(device));
    }

    private void connect(UsbDevice device) {
        try {
            AdbKey key = AdbKey.loadOrCreate(new File(getFilesDir(), "adbkey"));
            AdbTransport opened = UsbAdbTransport.open(monitor.manager(), device);
            transport = opened;
            if (isDestroyed()) {
                opened.close();
                return;
            }
            AdbConnection adb = AdbConnection.connect(opened, key, () -> setStatus(
                    "Unlock the other device and tap Allow on \"Allow USB debugging?\""));
            remote = new RemoteDevice(adb);
            loadApps();
            runOnUiThread(this::updateStreaming);
        } catch (Exception e) {
            if (transport != null) transport.close();
            setStatus("Connection failed: " + e.getMessage() + ". Unplug and plug in again.");
        }
    }

    private void loadApps() throws Exception {
        setStatus("Reading apps...");
        List<InstalledApp> apps = remote.listApps();
        runOnUiThread(() -> {
            allApps.clear();
            allApps.addAll(apps);
            filterApps();
        });
    }

    private void filterApps() {
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shownApps.clear();
        int running = 0;
        for (InstalledApp app : allApps) {
            if (app.system && !showSystem.isChecked()) continue;
            if (!app.packageName.toLowerCase(Locale.ROOT).contains(query)) continue;
            shownApps.add(app);
            if (app.running) running++;
        }
        adapter.notifyDataSetChanged();
        status.setText(shownApps.size() + " apps, " + running + " running");
    }

    private void showAppActions(InstalledApp app) {
        new AlertDialog.Builder(this)
                .setTitle(app.packageName)
                .setItems(new String[]{"Open and control", "Open", "Force stop"}, (dialog, which) -> command(() -> {
                    if (which == 2) {
                        remote.forceStop(app.packageName);
                        loadApps();
                    } else {
                        remote.key(RemoteDevice.KEY_WAKEUP);
                        remote.launch(app.packageName);
                        if (which == 0) runOnUiThread(() -> showScreen(true));
                        else loadApps();
                    }
                }))
                .show();
    }

    /** Commands run in order on one thread; failures surface as a toast. */
    private void command(Task task) {
        if (remote == null) {
            toast("Not connected yet");
            return;
        }
        commands.execute(() -> {
            try {
                task.run();
            } catch (Exception e) {
                toast(e.getMessage());
            }
        });
    }

    private void updateStreaming() {
        boolean wanted = screenVisible && resumed && remote != null;
        if (wanted && !streaming) {
            streaming = true;
            screen.execute(this::streamScreen);
        } else if (!wanted) {
            streaming = false;
        }
    }

    private void streamScreen() {
        try {
            while (streaming) {
                byte[] png = remote.screenshotPng();
                Bitmap frame = BitmapFactory.decodeByteArray(png, 0, png.length);
                if (frame == null) throw new IllegalStateException("The device did not return a screenshot");
                runOnUiThread(() -> screenView.setFrame(frame));
            }
        } catch (Exception e) {
            streaming = false;
            toast("Screen stopped: " + e.getMessage());
        }
    }

    private void showScreen(boolean show) {
        screenVisible = show;
        appsPane.setVisibility(show ? View.GONE : View.VISIBLE);
        screenPane.setVisibility(show ? View.VISIBLE : View.GONE);
        updateStreaming();
    }

    private void finishIfUnplugged() {
        if (monitor.find(deviceName) == null) {
            toast("Device unplugged");
            finish();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        updateStreaming();
    }

    @Override
    protected void onPause() {
        resumed = false;
        updateStreaming();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        monitor.removeListener(onUsbChange);
        streaming = false;
        AdbTransport open = transport;
        if (open != null) new Thread(open::close, "adb-close").start();
        commands.shutdown();
        screen.shutdown();
        super.onDestroy();
    }

    private void setStatus(String text) {
        runOnUiThread(() -> status.setText(text));
    }

    private void toast(String text) {
        runOnUiThread(() -> {
            if (!isDestroyed()) Toast.makeText(this, text, Toast.LENGTH_LONG).show();
        });
    }

    // --- layout ---

    private void buildUi() {
        LinearLayout root = column();
        root.addView(row(
                button("Apps", () -> showScreen(false)),
                button("Screen", () -> showScreen(true)),
                button("Refresh", () -> command(this::loadApps))));

        appsPane = column();
        status = new TextView(this);
        status.setText("Connecting...");
        status.setTextSize(16);
        status.setPadding(24, 16, 24, 16);
        search = new EditText(this);
        search.setHint("Search packages");
        search.setSingleLine();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { filterApps(); }
        });
        showSystem = new CheckBox(this);
        showSystem.setText("Show system apps");
        showSystem.setOnCheckedChangeListener((view, checked) -> filterApps());
        adapter = new ArrayAdapter<InstalledApp>(this, android.R.layout.simple_list_item_2, android.R.id.text1, shownApps) {
            @Override
            public View getView(int position, View reuse, android.view.ViewGroup parent) {
                View view = super.getView(position, reuse, parent);
                InstalledApp app = getItem(position);
                ((TextView) view.findViewById(android.R.id.text1)).setText(app.packageName);
                ((TextView) view.findViewById(android.R.id.text2)).setText(
                        (app.foreground ? "On screen now" : app.running ? "Running" : "Not running")
                                + (app.system ? ", system" : ""));
                return view;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> showAppActions(shownApps.get(position)));
        appsPane.addView(status);
        appsPane.addView(search);
        appsPane.addView(showSystem);
        appsPane.addView(list, fill());

        screenPane = column();
        screenPane.setVisibility(View.GONE);
        screenView = new RemoteScreenView(this, new RemoteScreenView.GestureListener() {
            @Override
            public void onTap(int x, int y) {
                command(() -> remote.tap(x, y));
            }

            @Override
            public void onSwipe(int x1, int y1, int x2, int y2, long millis) {
                command(() -> remote.swipe(x1, y1, x2, y2, millis));
            }
        });
        EditText text = new EditText(this);
        text.setHint("Type on the other device");
        text.setSingleLine();
        LinearLayout typing = row(text, button("Send", () -> {
            String value = text.getText().toString();
            text.setText("");
            command(() -> remote.type(value));
        }), keyButton("⌫", RemoteDevice.KEY_DELETE), keyButton("⏎", RemoteDevice.KEY_ENTER));
        text.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3));
        screenPane.addView(screenView, fill());
        screenPane.addView(typing);
        screenPane.addView(row(
                keyButton("Back", RemoteDevice.KEY_BACK),
                keyButton("Home", RemoteDevice.KEY_HOME),
                keyButton("Recents", RemoteDevice.KEY_RECENTS)));

        root.addView(appsPane, fill());
        root.addView(screenPane, fill());
        setContentView(root);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row(View... views) {
        LinearLayout layout = new LinearLayout(this);
        for (View view : views) {
            layout.addView(view, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        return layout;
    }

    private static LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
    }

    private Button button(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private Button keyButton(String label, int keyCode) {
        return button(label, () -> command(() -> remote.key(keyCode)));
    }
}
