package com.ijazfx.usbdetector.adb;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** App listing and remote control, expressed as shell commands on the target. */
public final class RemoteDevice {
    public static final int KEY_HOME = 3;
    public static final int KEY_BACK = 4;
    public static final int KEY_ENTER = 66;
    public static final int KEY_DELETE = 67;
    public static final int KEY_RECENTS = 187;
    public static final int KEY_WAKEUP = 224;

    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*");
    private static final Pattern RESUMED = Pattern.compile("ResumedActivity.*?\\s([A-Za-z0-9_.]+)/");

    public static final class InstalledApp {
        public final String packageName;
        public final boolean system;
        public final boolean running;
        public final boolean foreground;

        InstalledApp(String packageName, boolean system, boolean running, boolean foreground) {
            this.packageName = packageName;
            this.system = system;
            this.running = running;
            this.foreground = foreground;
        }
    }

    private final AdbConnection adb;

    public RemoteDevice(AdbConnection adb) {
        this.adb = adb;
    }

    public List<InstalledApp> listApps() throws IOException {
        String user = adb.shell("pm list packages -3");
        String system = adb.shell("pm list packages -s");
        Set<String> running = parseProcesses(adb.shell("ps -A -o NAME 2>/dev/null || ps"));
        String foreground = parseForeground(adb.shell("dumpsys activity activities | grep ResumedActivity"));
        List<InstalledApp> apps = new ArrayList<>();
        addApps(apps, user, false, running, foreground);
        addApps(apps, system, true, running, foreground);
        apps.sort((a, b) -> {
            int byState = Boolean.compare(b.running, a.running);
            return byState != 0 ? byState : a.packageName.compareTo(b.packageName);
        });
        return apps;
    }

    private static void addApps(List<InstalledApp> into, String listing, boolean system,
                                Set<String> running, String foreground) {
        for (String line : listing.split("\n")) {
            if (!line.startsWith("package:")) continue;
            String name = line.substring("package:".length()).trim();
            into.add(new InstalledApp(name, system, running.contains(name), name.equals(foreground)));
        }
    }

    /** Process names are the last column; "pkg:service" belongs to pkg. */
    static Set<String> parseProcesses(String ps) {
        Set<String> names = new HashSet<>();
        for (String line : ps.split("\n")) {
            String[] columns = line.trim().split("\\s+");
            names.add(columns[columns.length - 1].split(":")[0]);
        }
        return names;
    }

    static String parseForeground(String dumpsys) {
        Matcher matcher = RESUMED.matcher(dumpsys);
        return matcher.find() ? matcher.group(1) : "";
    }

    public void launch(String packageName) throws IOException {
        String output = adb.shell("monkey -p " + checked(packageName)
                + " -c android.intent.category.LAUNCHER 1 2>&1");
        if (output.contains("No activities found")) {
            throw new IOException(packageName + " has no screen to open");
        }
    }

    public void forceStop(String packageName) throws IOException {
        requireSilent(adb.shell("am force-stop " + checked(packageName) + " 2>&1"));
    }

    public void tap(int x, int y) throws IOException {
        requireSilent(adb.shell(String.format(Locale.ROOT, "input tap %d %d 2>&1", x, y)));
    }

    public void swipe(int x1, int y1, int x2, int y2, long millis) throws IOException {
        requireSilent(adb.shell(String.format(Locale.ROOT, "input swipe %d %d %d %d %d 2>&1",
                x1, y1, x2, y2, millis)));
    }

    public void key(int keyCode) throws IOException {
        requireSilent(adb.shell("input keyevent " + keyCode + " 2>&1"));
    }

    public void type(String text) throws IOException {
        for (char c : text.toCharArray()) {
            if (c < 0x20 || c > 0x7e) throw new IOException("Only plain ASCII text can be sent");
        }
        if (!text.isEmpty()) requireSilent(adb.shell("input text " + quoteInput(text) + " 2>&1"));
    }

    static String quoteInput(String text) {
        return "'" + text.replace(" ", "%s").replace("'", "'\\''") + "'";
    }

    public byte[] screenshotPng() throws IOException {
        return adb.exec("screencap -p");
    }

    /** "input" and "am" print nothing on success; vendor restrictions show up as an exception dump. */
    private static void requireSilent(String output) throws IOException {
        if (output.contains("INJECT_EVENTS")) {
            throw new IOException("Blocked by the device. On Xiaomi/Redmi/POCO enable "
                    + "\"USB debugging (Security settings)\" in Developer options");
        }
        if (output.contains("Exception") || output.contains("Error")) {
            throw new IOException(output.trim().split("\n")[0]);
        }
    }

    private static String checked(String packageName) {
        if (!PACKAGE.matcher(packageName).matches()) {
            throw new IllegalArgumentException("Invalid package name");
        }
        return packageName;
    }
}
