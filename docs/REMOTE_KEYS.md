# Remote app buttons (Netflix, YouTube, Prime Video…)

## When navigation and streaming buttons both miss presses

1. In **Settings → Remote → Remote key test**, tap Right ten times separately. The count beside **Last button** excludes held repeats. Switch to a branded button and repeat. A different button resets the count. The timing measures delivery to this screen only.
2. Compare the arrows in Android TV settings. If **TV Launcher streaming buttons** is enabled under Android Accessibility, temporarily turn just that service off and repeat. This stops the optional shortcuts outside Home. Re-enable it if nothing changes.
3. If Android settings still misses taps, try fresh batteries and compare with the Google TV phone remote. A difference helps isolate the physical remote or its connection. Leave the default Home and Google packages unchanged during this check.

## When only Netflix works

First open **Settings → Remote → Remote key test**. Press each branded button once.
The timing line measures Android event delivery only. A low value followed by a slow launch points to app startup or work after delivery.
For a button that appears, choose **Open with** and select the app. If the screen stays unchanged
and you previously disabled Google TV Home, run this on a computer connected to the TV over ADB.

```bash
TV="<tv-ip>" scripts/set-default-launcher.sh --restore-buttons
```

Replace `<tv-ip>` with the TV address. This enables Google TV Home, requests TV Launcher as Home
again and checks which app Android selected. It leaves the setup wizard alone. Some firmware
restores the stock Home app after a reboot. To return to a previously disabled stock launcher,
use `--disable-stock` again, which can also disable the branded buttons.

Version 4.5.2 launches known apps directly on the first press and recovers when Android delivers
the release event to the app you just opened. Held buttons launch once. Apps still need time to start.

## Why a button can stop working with TV Launcher as Home
On Google TV the app buttons usually never reach the app on screen. Android's window manager takes the press first
and hands it to the TV's home app:

1. The remote sends a keycode (for example 265 `STEM_1`, 190 `BUTTON_3`, 295 `VIDEO_APP_7`, or a maker-only number).
2. The window manager treats it as a *global key* (`dumpsys window policy` lists them) and either broadcasts
   `android.intent.action.GLOBAL_BUTTON` to a system receiver, or the maker's key service consumes it.
3. That receiver asks Google TV's home (`com.google.android.apps.tv.launcherx`) to open the app with
   `com.google.global_button.ACTION_LAUNCH_APP`.

`scripts/set-default-launcher.sh --disable-stock` disables launcherx, so step 3 has no receiver and the press is
dropped without any error. Published reports for Hisense, TCL, Sony and Chromecast Google TV sets show the same thing:
with launcherx off, YouTube, Prime Video, Disney+ (and on some remotes Netflix) do nothing. On many Hisense remotes
Netflix is answered by a separate MediaTek service (`com.mstar.netflixobserver`) and keeps working.

## Optional system-wide buttons in 4.6

In Settings → Remote → Streaming buttons in other apps, open Android Accessibility settings
and enable **TV Launcher streaming buttons** only if you want branded buttons handled outside Home.
Android grants key filtering permission. The service handles recognized streaming keycodes and app buttons you set up yourself (never media, channel, number or color keys),
does not request window content and keeps no key history. It passes through navigation, volume,
power and unknown keys. Disable it if the TV starts skipping D-pad positions or volume stops repeating.
Some firmware handles buttons before even this filter sees them. Double press, hold and
the launcher menus work in other apps too (4.8). On the screensaver only the single press does.

**Remote key test** lets you set a single action, a double press (280 ms window after release)
or a hold (550 ms). Select **Reset** to remove a gesture. Assign **TV inputs / HDMI** for a quick source
picker. Adding a gesture delays the normal tap until release or the end of the double-press window.
The test screen displays the button without triggering the shortcut.

## Sleep timer (4.8)
Press the Sleep timer card, the row under Settings → System, or a button assigned to **Sleep timer** to step through
30, 60 and 90 minutes and off. It runs in the same optional service, because Android lets only that service turn the
screen off. A message shows one minute before; any button then cancels it. Turning the TV off yourself clears the timer.

## Kids mode button (5.0)
Assign **Kids mode on / off** to a button in Remote key test. The first press turns kids mode on and goes Home; the next one
asks for the PIN. Choose the apps and the PIN in Settings → Apps → Kids mode first. The time limit and bedtime run in the same
optional service as the buttons above, and it only counts time: it doesn't see what is on screen.

## What TV Launcher does (v4.5)
* **Never swallows keys it doesn't use.** Only D-pad, OK/Enter, Back and Menu are ever consumed. Waking from ambient
  mode, revealing the Minimal dock and leaving the Arcade attract screen used to eat the first press of *any* key,
  volume and app buttons included. Now those keys wake the screen and still go through.
* **Built-in app buttons** (Settings › Remote, on by default): a button that does reach the launcher and matches a
  known app keycode opens that app. Netflix 265/191/4062, YouTube 190/4065, Prime Video 295/4099, Disney+ 607,
  Apps (284) opens All apps. Only installed apps; Home, volume, power, voice and navigation can never be mapped.
* **Remote key test** (Settings › Remote › Remote key test): shows the keycode, name, scancode and remote of the last
  button. Nothing opens while it's on screen. "Open with …" gives the last pressed button any app (by keycode, or by
  scancode when Android has no keycode for it). Your choices win over the built-in list.

If a button shows **nothing** on the key test screen, the TV consumed it (steps 2–3 above).

## Checking the TV (run these yourself, from a computer on the same network)
```bash
adb connect <tv-ip>:5555
# 1. Does the remote send anything? Press the button; a line with EV_KEY ... DOWN should appear. Ctrl-C to stop.
adb shell getevent -lt
# 2. Which keycode does Android give it, and who handles it? Press the button while this runs.
adb logcat -v time | grep -iE "interceptKey|handleKeyBefore|GlobalKey|global_button|ShortCutKey"
# 3. The global-key table (button -> system receiver).
adb shell dumpsys window policy | grep -i -A30 globalkey
# 4. Input devices and key layout files of the remote.
adb shell dumpsys input | grep -iE "Device [0-9]+:|KeyLayoutFile|Name:"
# 5. Which packages are disabled (look for launcherx, netflixobserver, smartsense, globalkey, partner apps).
adb shell pm list packages -d
# 6. Who would receive the "open this app" broadcast? Empty output means nobody.
adb shell cmd package query-receivers --brief -a com.google.global_button.ACTION_LAUNCH_APP
```
Re-enable a package (any of them, e.g. the Google TV home):
```bash
adb shell pm enable --user 0 com.google.android.apps.tv.launcherx
```
Re-enabling launcherx brings the buttons back on most sets, but Google TV may take over Home again. If it does, run
`scripts/set-default-launcher.sh` (without `--disable-stock`) and press Home; if Google TV still wins, choose between
the buttons and TV Launcher as Home (`scripts/set-default-launcher.sh --disable-stock` puts it back).
