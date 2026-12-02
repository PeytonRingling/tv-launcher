# Remote app buttons (Netflix, YouTube, Prime Video…)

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

No launcher can catch a press the window manager consumed, short of an accessibility key filter. TV Launcher doesn't
use one: on Hisense they cause a double-jump D-pad bug and stop a held volume key from repeating.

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
