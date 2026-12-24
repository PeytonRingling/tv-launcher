# TV Launcher — a clean home screen for Google TV (built for a Hisense Google TV)

A D-pad Home screen for Hisense Google TV. Android still runs your apps, the Play Store, updates and Chromecast. Follow the [Hisense setup guide](#1-install-tv-launcher-on-hisense-google-tv) to install it and select Home.

## 5.8 (build 35)

- **My photos keeps your place**: after deleting a photo the next one is selected, and Cancel goes back to the same one. Before, nothing was selected and the next button press started over at the top.
- New automated test that presses random remote buttons on every home style and screen, to catch crashes and lost focus.

## 5.7 (build 34)

- **New apps stand out**: an app you just installed comes first in All apps, tagged NEW, until you open it or a week has passed. **Settings → Home screen → Recent row in All apps** turns the row off; the tag stays.
- **What's new** now lists changing the ambient photo with Left and Right, which arrived in 5.6.
- The last photo of a batch sent from your phone always shows up in My photos.
- Files left behind by an interrupted photo upload are cleaned up.
- The daily update check keeps working after the TV's clock was wrong.

## 5.6 (build 33)

- **Fixed a crash on the ambient screen and screensaver**: a group photo with faces across most of the picture could close the launcher. This bug was in 4.7 too.
- **Change the photo on the ambient screen** with Left and Right. Any other button still returns to Home. In the system screensaver, every button still closes it.
- The same photo no longer shows twice in a row when the photos start over.
- A photo preview that was cut off while being saved no longer stays broken.
- Also new since 4.7, the last public release:
  - **Calendar card**, and a row of recent apps in All apps.
  - **Kids mode** with a PIN, a daily time limit and a bedtime.
  - **Night mode**, a **sleep timer** and **severe weather alerts**.
  - **Back up, restore and edit from your phone**. Your API.Bible key and calendar links are encrypted on the way when you scan the code.
  - **Settings has sections** and remembers your place. **Settings → System → What's new** lists the new features and opens each one's setting.
  - **Settings → System → Privacy** shows everything the launcher contacts, with a switch for each.
  - **Plain Home**: a simple app list opens if the launcher keeps closing unexpectedly.

## 5.5 (build 32)

- **Settings → System → What's new** lists the features added since 4.7. Press OK on one to go straight to its setting. After an update, features added since your last version are marked. The list is built into the app, so nothing is downloaded.
- Also new since 4.7, the last public release:
  - **Calendar card**, and a row of recent apps in All apps.
  - **Kids mode** with a PIN, a daily time limit and a bedtime.
  - **Night mode**, a **sleep timer** and **severe weather alerts**.
  - **Back up, restore and edit from your phone**. Your API.Bible key and calendar links are encrypted on the way when you scan the code.
  - **Settings has sections** and remembers your place. **Settings → System → Privacy** shows everything the launcher contacts, with a switch for each.
  - **Plain Home**: a simple app list opens if the launcher keeps closing unexpectedly.

## 5.4 (build 31)

- **Settings has sections**: Home screen, Ambient screen, Display, Night mode, Verse of the day, Apps, Remote and System are listed on the left, with their rows on the right. Before, it was one list of about 50 rows.
- Press Right or OK to go into a section, and Back to return to the list. Left also goes back, except on rows where Left and Right change the value.
- Settings remembers your place: closing Home cards, Diagnostics or any other screen returns to the row you opened it from.
- A green dot next to System shows when an update is available.
- Updating from 4.7 or earlier? This version also includes everything listed under 4.8 to 5.3 in the README.

## 5.3 (build 30)

- **Plain Home**: if TV Launcher closes unexpectedly and does so again within a minute of restarting, it opens a simple list of your apps, with Update launcher, Diagnostics and settings on top. Nothing you set up is changed. **Open my normal Home** goes back, and so does installing an update.
- Refreshing the calendar no longer does any work on the thread that draws Home.
- A damaged backup can no longer set a bedtime that makes the launcher close.
- Also new since 4.7, the last public release:
  - **Calendar card**, and a row of recent apps in All apps.
  - **Kids mode** with a PIN, a daily time limit and a bedtime.
  - **Night mode**, a **sleep timer** and **severe weather alerts**.
  - **Back up, restore and edit from your phone**. Your API.Bible key and calendar links are encrypted on the way when you scan the code.
  - **Settings → System → Privacy** shows everything the launcher contacts, with a switch for each.

## 5.2 (build 29)

- **Encrypted from your phone**: scan the code on the TV and your API.Bible key and calendar links are encrypted before they cross your Wi-Fi. If you type the address instead, the page warns you that they aren't. Other settings, photos and backups are still sent unencrypted inside your home network.
- A server can no longer redirect a request to one that isn't allowed. Update downloads may only go to GitHub's own file servers.

## 5.1 (build 28)

- **Settings → System → Privacy** lists every service the launcher contacts, what each one gets and when it was last used. Turn off one service, or all internet use at once. The switches stop the requests themselves, and restoring a backup never turns them back on.
- Every request now goes through one check that allows only HTTPS and the servers listed for that service. Your API.Bible key is never sent on if API.Bible redirects a request.

## 5.0 (build 27)

- **Calendar card**: your next events on Home, today first. Paste a private calendar link in **Settings → System → Back up, restore & edit from phone → Calendar**. Google calls it the secret address in iCal format; iCloud and Outlook give you one when you publish a calendar. The TV holds up to four, reads them every 30 minutes and keeps two weeks of events. The links stay on the TV: they aren't in backups or Diagnostics. Remove them in **Settings → Home screen → Calendar**.
- **Kids mode time limit and bedtime**: set both in **Settings → Apps → Kids mode**. Time counts while an app is open. When it's up, the TV goes back to Home and apps ask for the PIN, which can also give 15, 30 or 60 more minutes. A message shows five minutes and one minute before. This needs **Streaming buttons in other apps** to be on.
- **Kids mode on a remote button**: assign **Kids mode on / off** in **Settings → Remote → Remote key test**. It turns on with one press. Turning it off asks for the PIN.
- **All apps** starts with a row of recent apps. **Settings → Home screen** turns the row off or puts your most used apps first.

- **Privacy**: Android no longer backs the launcher up to a Google account; use the phone backup instead. Weather services now get your location rounded to about 1 km, and you can remove the location or turn off the daily update check. See [What leaves the TV](#what-leaves-the-tv).

## 4.9 (build 26)

- **Settings → Apps → Kids mode**: Home shows only the apps you choose. Settings, inputs, app menus and dock editing ask for a 4-digit PIN, and remote buttons open only the chosen apps. To turn it off, open Settings from Home and enter the PIN. It can't block the Google TV system menus, voice search or the TV's own input button. If you forget the PIN, clear the launcher's data in Android settings. Kids mode's app list is in backups; the PIN isn't.
- **Settings → Night mode** dims Home, the ambient screen and the screensaver on a schedule. It can also offer the sleep timer once a night.
- **Severe weather alerts**: severe and extreme US National Weather Service alerts for your ZIP code show at the top of Home, the ambient screen and the screensaver. Turn them off in **Settings → Display**. The launcher checks every 5 minutes while it is on screen, so don't rely on it as your only warning.
- **Back up, restore & edit from phone** now also changes the layout, wallpaper, clock, cards, ambient delay and night mode, and shows Diagnostics as text you can copy.
- **Diagnostics** counts late frames for each screen and shows the time from process start to first draw.
- Screen readers such as TalkBack now read out buttons, menus and code entry.
- Also new since 4.7: back up, restore and edit from your phone, a sleep timer, and double press and hold inside other apps. See 4.8 below.

## 4.8 (build 25, released as part of 4.9)

- **Settings → System → Back up, restore & edit from phone**: scan the code to edit the note, countdown and dock on your phone. Download a backup of your settings, buttons and uploaded photos, and restore it on this TV or a new one. Your API.Bible key is never in a backup. The file does hold your ZIP code and photos, so keep it private.
- **Sleep timer**: turns the TV off in 30, 60 or 90 minutes. Use the new Home card, a remote button or Settings → System. A reminder shows one minute before, and any button cancels it. It needs **Streaming buttons in other apps** and Android 9 or later.
- Double press and hold now work inside other apps too when **Streaming buttons in other apps** is on, including All apps, inputs and Android settings.

## 4.7 (build 23)
- The release build is now shrunk and optimized with R8. Class names are kept, so error reports stay readable.
- Streaming buttons open their app straight from the TV Launcher screensaver, and keep working while a system panel covers Home (with the optional service on).
- A streaming button with no installed app now says so. Press it again to choose an app for it.
- Buttons you set up yourself also work inside other apps when **Streaming buttons in other apps** is on. Media, channel, number and color keys always stay with the app in front.
- **Remote key test** ticks off Netflix, YouTube, Prime Video and Disney+ as they arrive, and Settings shows whether the optional service is on.

## 4.6.3 (build 21)

- Weather: a forecast restored after a restart is refreshed right away instead of passing for a new one, failed fetches are retried within a minute, and the screensaver keeps its forecast current.
- Dock: moving an app skips favorites that are hidden or uninstalled, those no longer count toward a full dock, and an app stays in place while the Play Store updates it. A one-off countdown whose date has passed counts the days since.
- Phone uploads: browser icon requests no longer use up code attempts, and the API.Bible key screen starts its server again if you leave and quickly come back.
- Security: the launcher only opens the system's own install prompt when Android reports on an update.
- Smoother: the ambient slideshow keeps one full-screen photo layer between fades (it was two), styled homes do less work per animation frame, app icons aren't re-decoded when memory runs low, and Recent apps reads only new activity.

## 4.6.2 (build 20)

- All apps takes focus when the app list arrives late. Minimal layout recovers if Android sends a key release to another window.
- Normal taps on buttons with extra gestures work while apps reload. The optional streaming button service can fall back to the built-in app if a custom app was removed.
- **Settings → Remote → Remote key test** counts consecutive taps of the same button. See [troubleshooting](docs/REMOTE_KEYS.md) for missed presses.

## 4.6.1 (build 19)

- Home draws the saved dock before starting background refreshes. Unchanged dock artwork and wallpaper blur can be reused across launches.
- To check startup and app refresh times after a reboot, see **Settings → System → Diagnostics**. The first-draw timer starts when Android creates the activity and excludes the earlier part of TV boot.

## 4.6 (build 18)

- **Settings → Remote → Remote key test** lets you assign a press, double press or hold to an app, Android settings, All apps or the HDMI input menu. Single presses are immediate by default.
- Optional **Streaming buttons in other apps** opens Android Accessibility settings. Read [remote setup](docs/REMOTE_KEYS.md) before enabling the filter.
- **Settings → System → Diagnostics** shows activity startup and app refresh timings, storage, RAM, network status and the last uncaught Java exception type. Clear the local record from this screen.
- Home reuses cached activities. Package changes refresh the app list, and the launcher can free artwork under memory pressure while keeping the dock ready.

### Also included from the 4.5.2 development build

- [Remote setup and recovery](docs/REMOTE_KEYS.md) for TVs where only Netflix opens.
- Home closes dock editing. A full dock offers editing instead of silently ignoring a new app.
- The updater refreshes its QR code after a trip to Android settings. Leaving ZIP entry cancels the lookup.
- Daily photos and wallpapers follow the TV calendar. Deleting photos clears the daily preview.

## What's in it
- **Home**: big clock + date, live weather (Open-Meteo, no account/key; location from a ZIP code entered in Settings › Display › Weather location), a **Favorites** row and an
  **All apps** grid with each app's TV banner (or icon). Frosted-glass background made from your ambient photos.
  Smooth scale-and-glow focus animation. No ads, no "recommended for you" rows.
- **Hold OK** (or press the Menu button) on any app → Open · Add/Remove Favorite · **Move** (◀ ▶ to reorder, OK to finish)
  · Hide app · App info.
- Top-right shortcuts: **Inputs** (lists HDMI sources and switches to them; falls back to the TV's input/Live TV screen),
  **Ambient**, **Settings** (idle timer, clock 12/24 h, °F/°C, weather on/off, hidden apps, Android TV settings).
- **Ambient screen**: after 5 min idle on the home screen (change in Settings, or start it on demand) a slow Ken Burns
  slideshow with clock and weather. Any button returns (volume still works). Choose uploaded photos, built-in landscapes or both.
- **Optional system screensaver**: the same ambient screen can replace Google's screensaver (`scripts/ambient-screensaver.sh on`).

## What leaves the TV

There is no account, analytics, ads or crash reporting. The launcher only contacts these services, always over HTTPS. **Settings → System → Privacy** shows them on the TV and can turn off any of them, or all internet use. Each one also sees your internet address, as with any request.

| Feature | Service | What it gets | To delete what it uses, or stop it |
|---|---|---|---|
| ZIP lookup | api.zippopotam.us | Your ZIP code, once when you enter it | Settings → Display → Weather location |
| Weather | api.open-meteo.com | Location rounded to about 1 km | Settings → Display → Weather location → Remove |
| Severe weather alerts | api.weather.gov | Location rounded to about 1 km | Settings → Display → Severe weather alerts |
| Verse of the day | rest.api.bible, fums.api.bible | Your API key, and an anonymous report each time a verse is shown, which API.Bible requires | Remove the key |
| Calendar | The host in your link | The link itself. Events are only read | Remove the calendar |
| Update check, once a day | api.github.com | Nothing about you or the TV | Settings → System → Check for updates once a day |
| Update download, when you ask for it | github.com and its githubusercontent.com file servers | Nothing about you or the TV | Don't use Update launcher |

Everything else stays on the TV: apps, usage counts, kids mode, notes, photos, calendar events and Diagnostics. Your phone talks to the TV directly over your home network. Your API.Bible key and calendar links are encrypted on the way if you scan the code; everything else on that page isn't. That page needs the code on the TV and runs only while its screen is open.

## 1. Install TV Launcher on Hisense Google TV

1. On the TV open **Settings → System → About → Android TV OS build**. Press OK about seven times until developer mode is enabled. Open **Settings → System → Developer options** and turn on **USB debugging** for ADB.
2. Get the APK from [the latest GitHub release](https://github.com/PeytonRingling/tv-launcher/releases/latest). Sideload it with **Downloader** or **Send Files to TV** and a file manager. Allow the installer under **Settings → Apps → Security & restrictions → Unknown sources** if prompted. You can also install with ADB below.
3. On a computer with [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) on the same trusted network, replace `<tv-ip>` with the TV address from **Settings → Network & Internet**. Accept the TV's debugging prompt for your computer.

```bash
adb connect "<tv-ip>:5555"
adb devices
# Only if you have not installed it yet. Substitute the downloaded APK filename.
adb install -r "tv-launcher-v<version>-vc<code>.apk"
```

If your TV requires **Wireless debugging**, use **Pair device with pairing code**, run `adb pair <tv-ip>:<pairing-port>` and enter the code. Then use `adb connect <tv-ip>:<connection-port>` with the separate port on the Wireless debugging screen.

Open TV Launcher once from **Apps**. Check that the D-pad works and that you can reach Android TV settings from the gear. For future updates, use **Settings → System → Update launcher** in TV Launcher. It checks GitHub directly. The same screen has a QR code for uploading the APK from a phone on the same network.

## 2. Make it the default Home screen (Hisense Google TV)

Start with both Google packages enabled. Run these commands from the computer connected to the TV over ADB.

```bash
adb shell cmd package set-home-activity com.peyton.tvlauncher/.MainActivity
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

Confirm the result starts with `com.peyton.tvlauncher/`. Press Home and choose **TV Launcher → Always** if prompted. Reboot and test Home again. If TV Launcher stays selected, stop here.

### If Hisense switches back to Google TV after reboot

On the Hisense setup used for this project, disabling Google TV Home (`launcherx`) kept TV Launcher selected. Keep the ADB connection available for recovery. **Repeat the two commands above and verify TV Launcher is Home before disabling anything.** These commands assume the primary TV user (user 0).

```bash
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
```

Reboot and test Home. Only if Google takes Home back again, reconnect ADB, reselect and verify TV Launcher, then try disabling the setup component too.

```bash
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
```

**Script alternative.** From the repository root run `TV="<tv-ip>" scripts/set-default-launcher.sh` to select Home. The `--disable-stock` option selects TV Launcher, verifies Home and disables **both** Google packages in one pass. For wireless debugging supply `TV="<tv-ip>:<connection-port>"`.

Disabling Google TV Home removes its recommendations, quick settings and smart-home panel. Some Hisense remotes still launch Netflix but lose other branded buttons. See [remote diagnostics](docs/REMOTE_KEYS.md) or try `TV="<tv-ip>" scripts/set-default-launcher.sh --restore-buttons` to re-enable Google TV Home and reselect TV Launcher. Firmware updates can reset the Home selection.

### Restore Google TV Home

**Restore and test the stock Home screen before uninstalling TV Launcher.** Run `TV="<tv-ip>" scripts/restore-stock-launcher.sh` or use these commands, skipping the setup component if you left it alone.

```bash
adb shell pm enable --user 0 com.google.android.apps.tv.launcherx
adb shell pm enable --user 0 com.google.android.tungsten.setupwraith
adb shell cmd package set-home-activity com.google.android.apps.tv.launcherx/.home.HomeActivity
adb shell input keyevent KEYCODE_HOME
```

Once Home works after reboot, disconnect ADB and turn off debugging if you no longer need it. In-app updates work with debugging off.

## 3. Debloat (optional, reversible)
`scripts/debloat.sh` only **disables** packages for the main user (`pm disable-user --user 0`), logs every change to
`debloat-log.txt`, skips names not present on your TV, and refuses protected system packages (settings, remote, HDMI/
inputs, Play services/Store, keyboard, Live TV, MediaTek TV services, Hisense source/key handlers).

```
cd scripts
TV=192.168.x.x ./inventory.sh                    # read-only: saves model + package list (send it back to tailor the list)
TV=192.168.x.x ./debloat.sh --dry-run --optional # preview
TV=192.168.x.x ./debloat.sh                      # SAFE tier
TV=192.168.x.x ./debloat.sh --optional           # + OPTIONAL tier
TV=192.168.x.x ./restore.sh                      # undo everything from the log  (or ./restore.sh <package>)
```

| Tier | Package | What it is / what you lose |
|---|---|---|
| SAFE | com.google.android.tvrecommendations | Recommendation/ad feed (may not exist on Google TV) |
| SAFE | com.google.android.partnersetup | Partner promo + usage stats setup |
| SAFE | com.google.android.feedback, com.android.tv.feedbackconsent, com.google.android.tv.bugreportsender | Crash/feedback reporting |
| SAFE | tv.samba.ssm | Samba TV ad tracking, if present |
| SAFE (verify) | com.hisense.hireport, com.hisense.hitv.das | Hisense telemetry / analytics |
| SAFE (verify) | com.hisense.service.ad, com.hisense.business.ad, com.hisense.tv.advertisementproxy, com.hisense.magic.ad | Hisense ad services |
| SAFE (verify) | com.hisense.demonstrate, com.hisense.electronictutorial | Store demo, tutorial |
| SAFE | com.android.printspooler | Printing |
| OPTIONAL | com.google.android.videos, com.google.android.play.games, com.google.android.youtube.tvmusic, com.google.android.youtube.tvkids | Google TV Shop/Movies, Play Games, YouTube Music, YouTube Kids |
| OPTIONAL | com.google.android.apps.tv.dreamx | Google Ambient Mode screensaver (also hosts the Google Home panel) |
| OPTIONAL | com.android.dreams.basic | Basic screensavers |
| OPTIONAL (verify) | com.mediatek.AirplayAPK, com.mediatek.airplaydaemon, com.mediatek.partner.airplay_sys | AirPlay receiver |
| OPTIONAL | com.android.adservices.api, com.android.ondevicepersonalization.services, com.android.federatedcompute.services | Ad measurement / personalization |
| OPTIONAL (off by default, uncomment) | Prime Video, Pluto TV, Tubi, Xumo Play, Fandango at Home, Sling, Peacock, Netflix, YouTube | Preinstalled partner apps — the matching remote button stops working |
| RISKY | com.google.android.katniss | Google Assistant: voice search on the remote stops |
| RISKY | com.vt.tv.ota (U8K/U8N confirmed), com.hisense.tv.ota | Hisense firmware updates stop |
| **NEVER** | com.android.tv.settings, systemui, gms/gsf, com.android.vending, tv.remote.service, keyboards, com.android.tv, com.mediatek.tis / dtv / wwtv, anything Hisense with source / hdmi / tvinput / remote / bluetooth / pair / tiletransition / prism | Boot loops, dead remote, or no HDMI inputs |

"(verify)" names come from Hisense Android/VIDAA-era firmware reports; Hisense Google TV firmware differs by model and
year (e.g. U6/U7/U8 K/N/Q series use `com.vt.*` names), which is why `inventory.sh` exists.

## 4. Your photos on the ambient screen

Open **Settings → Ambient screen → Add photos from phone**. Connect your phone to the same network, scan the QR code, enter the code shown on the TV and choose photos. Keep the upload screen open until the transfer finishes.

Under **Ambient photos**, choose **My photos**, **Built-in** or **Both**. Use **Manage my photos** to remove uploads. TV Launcher keeps photos in its private storage and does not scan shared folders on the TV.

## 5. Verse of the day (NIV via API.Bible, optional)
The **Verse of the day** home card (Settings › Home screen › Home cards, or Settings › Verse of the day › Show on home) shows one short verse a
day from the NIV, fetched from [API.Bible](https://api.bible) with your own free key. No Scripture text is in this app or repo;
only a list of 366 references (`VerseRefs.kt`).
1. Sign up at **api.bible**, create an app, choose the free **Starter** plan (non-commercial), and add **New International
   Version** to it (Customize your app → "+"). Copy the app's API key. Keep it private: don't paste it into chats, issues or this repo.
2. On the TV: Settings › Verse of the day › **Add API.Bible key**, scan the QR with your phone (same Wi-Fi), enter the code,
   paste the key and press Save. The TV checks it once, finds the NIV, and stores the key only in the launcher's private
   storage (excluded from backups and device transfer). (A private build can carry the key instead; see RELEASING.md.)
3. The TV fetches today + the next 14 days at once (about one API call a day, far under Starter's 5,000/month), keeps them for
   at most 30 days, and shows the verse and its reference with the short-form notice API.Bible allows when space is limited
   (e.g. "Psalm 46:10 · NIV © 2011 Biblica, Inc. All rights reserved."). The full copyright text and "Powered by API.Bible —
   api.bible" are always in Settings › Verse of the day (About & credits). **Show copyright on card** (default **On**) controls
   the short notice; API.Bible's terms expect it, so leave it on unless the TV is purely for your own use. Each time the
   verse is shown it sends API.Bible's anonymous FUMS usage report. Without a key the card says "Add your API.Bible key in Settings."

## Build
`./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.
Screenshots (Robolectric, 1920×1080, no emulator): `./gradlew testDebugUnitTest` → `screens/`.
Releases, signing key and delivery: see [RELEASING.md](RELEASING.md). Notes for coding agents: [AGENTS.md](AGENTS.md).
Built-in wallpapers (`app/src/main/assets/wallpapers/`) and the photos in `mockups/img/` and `app/src/test/resources/photos/` are
stock photos from Unsplash via Lorem Picsum (picsum.photos), used under the [Unsplash License](https://unsplash.com/license).
`tools/landscapes.py` is an older procedural landscape generator (original artwork, free to use).
App names/logos in `mockups/` and `app/src/test/resources/fake/` are simplified stand-ins used only as test/design fixtures;
all trademarks belong to their owners.

## v3 (3.0)
- Release build (not debuggable), same signing key as v1/v2 → installs over them as an update. Baseline profile via profileinstaller.
- Smoother motion: dock/grid focus uses springs in graphicsLayer only; All Apps panel is prewarmed and slides via graphicsLayer (emphasized easing); LazyVerticalGrid with stable keys; held D-pad paced to ~9 steps/s; 900 ms wallpaper crossfade; clock isolated so it no longer recomposes the whole home screen every second.
- Uniform icons: every app is normalized to a full-bleed square tile (adaptive layers, trimmed legacy icons on their own edge colour, bare logos on a contrasting tile, banner-only apps).
- Readable glass: card darkness adapts to the wallpaper luminance under each card (targets ~4.5:1 for white text), adaptive top scrim, larger secondary text with shadows.
- Photos from phone: Settings → Ambient → "Add photos from phone" shows a QR code + URL with a 6-digit code. A LAN-only server (ports 8765-8775) runs only while that screen is open; photos are resized on the phone to 2560 px, stored in app-private storage, and can be deleted under "Manage my photos". The TV's shared storage is no longer read (storage permissions removed).
- Google Photos Picker API: not implemented — it requires an OAuth client in a Google Cloud project. The phone page's file picker can already pick from Google Photos on Android.

## v3.1 (versionCode 4) — drawer/animation smoothness
- Drawer slide is a pure translation of one layer: no fractional alpha on large layers (no offscreen buffers), glass sampling pinned to its resting spot (no per-frame re-record/re-sample), background darkened in the same bitmap pass via a cached colour filter.
- Scrim only covers the strip above/beside the drawer; open 320 ms (emphasized decelerate), close 200 ms.
- Static home background (wallpaper, scrims, clock, cards) is one cached hardware layer.
- Ambient/bubble fades use ModulateAlpha (no offscreen). Brushes/outlines cached via drawWithCache (no per-frame allocations).
- Banners/icons decoded at exact on-screen pixel size for the TV's density and pre-uploaded with prepareToDraw.

## v4 (versionCode 5, "4.0")
- Settings → **Update launcher**: starts the PIN-protected LAN server (only while the screen is open, private-network clients only, locks after 15 bad PINs). Scan the QR on the phone, pick an .apk (Drive/Downloads).
- Phone page: upload progress bar, then live TV status (verifying → allow installs → confirm on TV → done / error with reason).
- Checks before install: package == com.peyton.tvlauncher, same signing cert (SHA-256), versionCode higher than installed.
- Install: PackageInstaller session (create/commit on main, byte copy on IO, abandoned on failure). First time: "Allow installs first" deep-links to the per-app Unknown-sources page; on return the install starts automatically. The TV shows the system confirm; the launcher is restarted on the new version and shows a toast.
- Settings title shows the current version ("4.0 (build 5)").
- Drawer: Offscreen layer only while sliding + focus visuals snapped during the slide (no added delay). All v3.1 smoothness work retained.
- Fixed a race where the screen effect and another start call could open two LAN servers (photo + update).
- Tests: UpdaterE2ETest drives MainActivity with local testapks/ (v4.0, dummy v4.1, v4.1 other-key; not shipped).

## v4.1 (versionCode 6)
Install through the v4 updater: Settings → Update launcher → scan the QR with the phone → pick `TV Launcher v4.1.apk`.

- **Faster phone uploads**: the phone resizes to exactly what the TV needs (landscape 2560 wide, portrait 2160 tall, JPEG 0.85) in Web Workers/OffscreenCanvas, sends 5 at a time, shows "X of N", per-photo status and retries. The TV stores phone JPEGs without re-encoding; thumbnails and analysis happen in a background worker. The upload server keeps going for a moment after you leave the screen so a batch can finish.
- **Better fit**: face detection (android.media.FaceDetector) + sharpness at ingest, saved once per photo. Face-aware 16:9 crops, Ken Burns toward faces, portraits paired side by side, single portraits over a blurred copy, tiny/blurry photos skipped. Optional auto-enhance.
- **Edit dock**: hold OK on a dock icon → Edit dock, the pencil at the end of the dock, or Settings. OK picks up / drops, ◀ ▶ move, ▼ then OK (or MENU) removes, ↑ undoes, "+ Add apps" opens a checklist, BACK/Done exits. Up to 24 apps.
- **Home layouts**: Glass dock, Cinematic, Side rail, Minimal (Settings → Home layout).
- **Home cards**: Settings → Home cards (weather, 3-day, inputs, date, recent apps, photo of the day, quick buttons, countdown, note).
- **Clock style**: 6 styles, 6 bundled OFL fonts, weights; optional on the ambient screen.

Recent-apps card with the system's real history (optional, otherwise it uses apps opened from the launcher):

    adb shell appops set com.peyton.tvlauncher GET_USAGE_STATS allow

## v4.2 (versionCode 7) — no dock pop-in at startup
Install through the updater: Settings → Update launcher → pick `TV Launcher v4.2.apk`.

- **Dock is complete on the first frame.** The dock (labels, tints and the exact tile/banner bitmaps) is snapshotted to app storage
  (`files/dock_v1/`) and read synchronously in onCreate, so a cold start no longer shows an empty dock with only "All apps" while
  every installed app's icon is decoded. The live PackageManager load swaps in pixel-identical entries: nothing moves.
- The last frosted backdrop is cached too (`files/backdrop_v1.png`): glass cards and the dock have their real tint from the first
  frame, and the sharp wallpaper crossfades in over its blurred copy instead of over black. Wallpaper loading no longer waits for the
  photo backfill scan.
- Returning home: app reloads reuse unchanged entries (same activity, label and update time), so no icons are re-decoded and an
  unchanged list causes no recomposition.
- Very first run (no snapshot yet): the whole dock fades in as one unit when apps are ready, never "All apps" alone.
- Renders: `screens/v42/` (before: `screens/v42/before/`).
