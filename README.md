# USB Controller

Android app (Java, no dependencies) that detects USB plug-in/unplug and, when the other device is
Android, lists its apps, shows which are running, and controls them over ADB. Nothing is installed on the target.

- `adb/`: ADB protocol client, plain Java, unit tested
- `usb/`: USB host detection and transport
- `ui/`: device list, app list, live screen

**Install:** every push to `main` publishes an APK under Releases.

**Target device:** enable Developer options > USB debugging, connect by USB-C/OTG, tap Allow.

**Signing:** set the secrets `SIDELOAD_KEYSTORE` (base64, alias `sideload`) and `SIDELOAD_PASSWORD` so
updates install in place. Without them each build has a new key and the old app must be uninstalled first.
