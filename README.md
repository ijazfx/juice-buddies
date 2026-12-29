# Juice buddies

An Android charging screen. Your phone is a jar creature sharing one straw with whatever is plugged in:
juice flows in when charging and out when another device drains it, faster with more watts. It fans itself
when the battery is hot and shivers when it is cold.

- `app/src/main/assets/index.html`: the whole interface (canvas animation). Opened in a browser it runs a demo.
- `Reading`, `PowerMeter`: battery and USB state to source, direction and watts. No permission needed.
- `WatchService`: notices a cable and opens the screen, once "Display over other apps" is on.

Two versions are built: `play` adds an optional tip through Google Play (`TipJar`, product `tip_1`); `open` is the same app
without tips or internet access, for everywhere else.

**Install:** Releases, newest `juice-buddies.apk`.

**Limits:** current is measured at the battery, not the port. Android does not let apps change the USB power
direction, so the switch explains where the system's own USB option is.

**Signing:** set the secrets `SIDELOAD_KEYSTORE` (base64, alias `sideload`) and `SIDELOAD_PASSWORD` so
updates install in place and each release also carries `juice-buddies-play.aab` for Google Play. Without them each build has a new key and the old app must be uninstalled first.

Fonts: Bagel Fat One and Figtree, both SIL Open Font License 1.1.
