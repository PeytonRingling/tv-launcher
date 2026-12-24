package com.peyton.tvlauncher

import android.view.KeyEvent as NKey
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

enum class SettingsTab(val title: String) {
  HOME("Home screen"), AMBIENT("Ambient screen"), DISPLAY("Display"), NIGHT("Night mode"), VERSE("Verse of the day"), APPS("Apps"), REMOTE("Remote"), SYSTEM("System")
}

/** Where Settings was left: coming back from one of its screens returns to the same row. Going Home forgets it. */
class SettingsSpot {
  var tab by mutableStateOf(SettingsTab.HOME); private set
  /** The focus is in the rows on the right, not in the list of sections. */
  var inRows by mutableStateOf(false)
  var row: String? = null
  var scroll by mutableStateOf(ScrollState(0)); private set
  fun open(t: SettingsTab) { if (t != tab) { tab = t; row = null; scroll = ScrollState(0) } }
  /** Opens Settings on one row. */
  fun go(t: SettingsTab, id: String) { open(t); row = id; inRows = true }
  fun reset() { tab = SettingsTab.HOME; inRows = false; row = null; if (scroll.value != 0) scroll = ScrollState(0) }
}

/** The rows of the open section by id, so the focus can be put back on one of them. */
private class Rows(val spot: SettingsSpot) {
  val all = LinkedHashMap<String, FocusRequester>()
  fun focus(id: String? = spot.row) = tryFocus(all[id] ?: all.values.firstOrNull())
}

@Composable
private fun Rows.Row(title: String, value: String?, id: String = title, onLeft: (() -> Unit)? = null, onRight: (() -> Unit)? = null, onClick: () -> Unit) {
  val fr = remember { FocusRequester() }
  DisposableEffect(id) { all[id] = fr; onDispose { if (all[id] === fr) all.remove(id) } }
  SettingRow(title, value, onClick, onLeft, onRight, fr, onFocus = { spot.row = id })
}
/** A row that Left and Right change too. */
@Composable private fun Rows.Cycle(title: String, value: String, change: (Int) -> Unit) = Row(title, value, onLeft = { change(-1) }, onRight = { change(1) }) { change(1) }
@Composable private fun Rows.Switch(title: String, on: Boolean, value: String = if (on) "On" else "Off", change: (Boolean) -> Unit) = Cycle(title, value) { change(!on) }

@Composable
private fun Note(text: String, color: Color = Ink.copy(alpha = 0.62f), maxLines: Int = 4) = T(text, 13.sp, Modifier.padding(start = 20.dp, end = 12.dp, top = 8.dp), color = color, maxLines = maxLines)

private enum class SettingsMenu { PLACE, CALENDAR, KEY }

/** Sections on the left, the open section's rows on the right. BACK goes from the rows to the sections, then Home. */
@Composable
fun SettingsScreen(st: LauncherState, actions: Actions) {
  val spot = st.settings
  val rows = remember { Rows(spot) }
  val tabs = remember { SettingsTab.values().associateWith { FocusRequester() } }
  var menu by remember { mutableStateOf<SettingsMenu?>(null) }
  fun toRows() { spot.inRows = true; rows.focus() }
  fun toTabs() { spot.inRows = false; tryFocus(tabs[spot.tab]) }
  // The row takes the focus before the menu goes away, so it's never lost in between.
  fun closeMenu(to: String? = spot.row) { rows.focus(to); menu = null }
  val back = remember { arrayOf(spot.row) }   // read before another row can take the focus
  LaunchedEffect(spot.inRows) { delay(50); if (menu == null) { if (spot.inRows) rows.focus(back[0] ?: spot.row) else tryFocus(tabs[spot.tab]) }; back[0] = null }
  Box(Modifier.fillMaxSize()) {
    Backdrop(st.backdrop)
    Row(Modifier.fillMaxSize().padding(start = 52.dp, end = 64.dp)) {
      Column(Modifier.width(250.dp).padding(top = 40.dp)) {
        T("Settings", 40.sp, Modifier.padding(start = 16.dp), weight = FontWeight.ExtraLight)
        // From the daily GitHub check; installing stays a deliberate choice under System.
        val new = st.gh.release?.takeIf { st.gh.phase == GhPhase.AVAILABLE }
        T(if (new != null) "●  Update ${new.versionName} available" else "TV Launcher ${st.versionLabel}", 13.sp, Modifier.padding(start = 16.dp, top = 4.dp, bottom = 14.dp),
          color = if (new != null) Color(0xFF7BE0A0) else Ink.copy(alpha = 0.62f), weight = if (new != null) FontWeight.Medium else FontWeight.Normal)
        val inTabs = remember { booleanArrayOf(false) }
        Column(Modifier.onFocusChanged { inTabs[0] = it.hasFocus }.onKeyEvent { e ->
          val n = e.nativeKeyEvent
          if (n.keyCode == NKey.KEYCODE_DPAD_RIGHT) { if (n.action == NKey.ACTION_DOWN) toRows(); true } else false
        }) {
          SettingsTab.values().forEach { t ->
            // Coming from the rows, only the open section can take the focus.
            TabRow(t.title, spot.tab == t, (new != null || st.newsFrom != null) && t == SettingsTab.SYSTEM,
              Modifier.focusRequester(tabs.getValue(t)).focusProperties { canFocus = !spot.inRows && (inTabs[0] || spot.tab == t) }, { spot.open(t) }) { spot.open(t); toRows() }
          }
        }
      }
      Spacer(Modifier.width(34.dp))
      Column(Modifier.weight(1f).fillMaxHeight()
        .onKeyEvent { e ->
          val n = e.nativeKeyEvent; val down = n.action == NKey.ACTION_DOWN
          when (n.keyCode) {
            NKey.KEYCODE_DPAD_LEFT -> { if (down) toTabs(); true }
            NKey.KEYCODE_BACK, NKey.KEYCODE_ESCAPE -> { if (!down) toTabs(); true }
            else -> false
          }
        }
        .verticalScroll(spot.scroll).focusProperties { canFocus = spot.inRows }.padding(vertical = 42.dp)) {
        key(spot.tab) {
          with(rows) {
            when (spot.tab) {
              SettingsTab.HOME -> HomeRows(st, actions) { menu = SettingsMenu.CALENDAR }
              SettingsTab.AMBIENT -> AmbientRows(st, actions)
              SettingsTab.DISPLAY -> DisplayRows(st) { menu = SettingsMenu.PLACE }
              SettingsTab.NIGHT -> NightRows(st)
              SettingsTab.VERSE -> VerseRows(st) { menu = SettingsMenu.KEY }
              SettingsTab.APPS -> AppRows(st)
              SettingsTab.REMOTE -> RemoteRows(st, actions)
              SettingsTab.SYSTEM -> SystemRows(st, actions)
            }
          }
        }
      }
    }
    when (menu) {
      SettingsMenu.PLACE -> OverlayMenu("Weather location", st.place?.fullLabel ?: "", null, listOf(
        MenuItem("Change ZIP code", Icons.Filled.LocationOn) { closeMenu(); st.zipStatus = null; st.screen = Screen.WEATHER_ZIP },
        MenuItem("Remove location and forecast", Icons.Filled.Delete) { st.changePlace(null); closeMenu() },
        MenuItem("Cancel", Icons.Filled.ArrowBack) { closeMenu() },
      )) { closeMenu() }
      SettingsMenu.CALENDAR -> OverlayMenu("Remove your calendar?", "Its private link is deleted from this TV", null, listOf(
        MenuItem("Remove", Icons.Filled.Delete) { actions.removeCalendar(); closeMenu() },
        MenuItem("Cancel", Icons.Filled.ArrowBack) { closeMenu() },
      )) { closeMenu() }
      // The row that opens this menu goes away with the key.
      SettingsMenu.KEY -> OverlayMenu("Remove the API.Bible key?", "Cached verses are deleted from the TV too", null, listOf(
        MenuItem("Remove", Icons.Filled.Delete) { closeMenu(KEY_ROW); actions.removeVerseKey() },
        MenuItem("Cancel", Icons.Filled.ArrowBack) { closeMenu() },
      )) { closeMenu() }
      null -> {}
    }
  }
}

@Composable
private fun TabRow(title: String, open: Boolean, dot: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
  var focused by remember { mutableStateOf(false) }
  Row(modifier.onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }.dpadClick(onClick, label = title).focusable()
    .fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(14.dp))
    .background(if (focused) Color(0xF2FFFFFF) else if (open) Color(0x24FFFFFF) else Color.Transparent).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    T(title, 16.sp, color = if (focused) Color(0xFF0B0D14) else Ink.copy(alpha = if (open) 1f else 0.75f), weight = FontWeight.Medium)
    Spacer(Modifier.weight(1f))
    if (dot) Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(if (focused) Color(0xFF1B8F4D) else Color(0xFF7BE0A0)))
  }
}

@Composable
private fun Rows.HomeRows(st: LauncherState, actions: Actions, removeCalendar: () -> Unit) {
  Row("Home layout", st.layout.title) { st.screen = Screen.LAYOUT }
  Row("Home cards", "${st.cards.count { it.value != CardSlot.OFF }} shown") { st.screen = Screen.CARDS }
  Row("Clock style", "${st.clock.style.title.substringBefore(" ·")} · ${st.clock.font.title}") { st.screen = Screen.CLOCK }
  Row("Edit dock", "${st.favoriteApps.size} apps") { st.screen = Screen.HOME; enterDockEdit(st) }
  val wp = st.wallpapers
  Cycle("Wallpaper", if (st.wallpaperChoice !in wp.indices) "Rotate daily" else Photos.nameOf(wp[st.wallpaperChoice])) { d ->
    if (wp.isNotEmpty()) { val n = wp.size + 1; st.changeWallpaper(((st.wallpaperChoice + 1 + d + n) % n) - 1); actions.wallpaperChanged() }
  }
  Row("Calendar", if (st.calendar == null) "Set up from phone" else "Connected · remove") { if (st.calendar == null) st.screen = Screen.PHONE_SETTINGS else removeCalendar() }
  Cycle("All apps order", if (st.drawerByUse) "Most used first" else "By name") { st.changeDrawer(byUse = !st.drawerByUse) }
  Switch("Recent row in All apps", st.drawerRecents) { st.changeDrawer(recentRow = it) }
}

@Composable
private fun Rows.AmbientRows(st: LauncherState, actions: Actions) {
  Cycle("Start after idle", when (st.idleMinutes) { 0 -> "Never"; 60 -> "1 hour"; 1 -> "1 minute"; else -> "${st.idleMinutes} minutes" }) { d ->
    st.setIdle(IDLE[(IDLE.indexOf(st.idleMinutes).coerceAtLeast(0) + d + IDLE.size) % IDLE.size])
  }
  Row("Start ambient now", null) { actions.startAmbient() }
  Cycle("Ambient photos", listOf("My photos", "Built-in", "Both")[st.ambientSource.coerceIn(0, 2)] + if (st.ambientSource == 0 && st.myPhotos.isEmpty()) " (none yet → built-in)" else "") {
    st.changeAmbientSource((st.ambientSource + it + 3) % 3)
  }
  Row("Add photos from phone", "Scan QR") { st.screen = Screen.PHONE_UPLOAD }
  Row("Manage my photos", "${st.myPhotos.size}") { st.screen = Screen.MY_PHOTOS }
  Switch("Auto-enhance photos", st.autoEnhance) { st.changeEnhance(it) }
  Switch("Clock style in ambient", st.clock.inAmbient) { st.changeClock(st.clock.copy(inAmbient = it)) }
  Switch("Weather in ambient", st.showWeather) { st.changeShowWeather(it) }
  Note("Your photos are stored privately in the launcher. It never reads the TV's file storage.")
}

private val IDLE = listOf(0, 1, 2, 5, 10, 15, 30, 60)

@Composable
private fun Rows.DisplayRows(st: LauncherState, placeMenu: () -> Unit) {
  Row("Weather location", st.place?.fullLabel ?: "Set ZIP code") { if (st.place == null) { st.zipStatus = null; st.screen = Screen.WEATHER_ZIP } else placeMenu() }
  Cycle("Temperature", if (st.celsius) "°C" else "°F") { st.changeCelsius(!st.celsius) }
  Switch("Severe weather alerts", st.alertsOn, if (!st.alertsOn) "Off" else if (st.place == null) "On · needs a ZIP code" else "On") { st.changeAlertsOn(it) }
  Cycle("Clock", if (st.use24h) "24-hour" else "12-hour") { st.set24h(!st.use24h) }
  Note(st.place?.let { "Weather for ${it.label} by Open-Meteo. Alerts by the US National Weather Service." } ?: "Set your ZIP code for the forecast.")
}

@Composable
private fun Rows.NightRows(st: LauncherState) {
  val nt = st.night
  Switch("Dim at night", nt.on) { st.changeNight(nt.copy(on = it)) }
  if (nt.on) {
    Cycle("Starts", NightLook.label(nt.start, st.use24h)) { st.changeNight(nt.copy(start = NightLook.shift(nt.start, it))) }
    Cycle("Ends", NightLook.label(nt.end, st.use24h)) { st.changeNight(nt.copy(end = NightLook.shift(nt.end, it))) }
    Cycle("Dimming", NightLook.LEVELS[nt.dim.coerceIn(NightLook.LEVELS.indices)].first) { st.changeNight(nt.copy(dim = (nt.dim + it + NightLook.LEVELS.size) % NightLook.LEVELS.size)) }
    Switch("Offer the sleep timer once a night", nt.offerSleep, if (!nt.offerSleep) "Off" else if (st.streamService) "On" else "On · needs streaming buttons") { st.changeNight(nt.copy(offerSleep = it)) }
  }
  Note("Dims Home, the ambient screen and the screensaver. Other apps aren't dimmed.")
}

private const val KEY_ROW = "key"

@Composable
private fun Rows.VerseRows(st: LauncherState, removeKey: () -> Unit) {
  Row(if (st.verseKey) "Replace API.Bible key" else "Add API.Bible key", if (st.verseKey) "Saved · ${st.verseAbbr}" else "Scan QR", KEY_ROW) { st.keyUi = null; st.screen = Screen.VERSE_KEY }
  val slot = st.cards[HomeCard.VERSE] ?: CardSlot.OFF
  Cycle("Show on home", slot.title) { d -> val all = CardSlot.values(); val m = LinkedHashMap(st.cards); m[HomeCard.VERSE] = all[(all.indexOf(slot) + d + all.size) % all.size]; st.changeCards(m) }
  Switch("Show copyright on card", st.verseNotice) { st.changeVerseNotice(it) }
  if (st.verseKey) Row("Remove API.Bible key", null, onClick = removeKey)
  Note(when {
    !st.verseKey -> "NIV text from API.Bible with your own free key (api.bible). Nothing is bundled in the app."
    st.verse != null -> "Today: ${st.verse!!.reference} · ${st.verseAbbr}. Kept on this TV for at most 30 days."
    else -> (st.verseStatus ?: VerseStatus.LOADING).message
  }, if (st.verseStatus != null && st.verse == null) Color(0xFFFFB4A8) else Ink.copy(alpha = 0.62f), 2)
  // Credits: the full copyright line from API.Bible and the Starter plan's required citation of api.bible.
  Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 6.dp)) {
    T("ABOUT & CREDITS", 11.sp, weight = FontWeight.SemiBold, color = Ink.copy(alpha = 0.5f), spacing = 1.5.sp)
    T("Powered by API.Bible — api.bible", 14.sp, Modifier.padding(top = 4.dp), weight = FontWeight.Medium, color = Ink.copy(alpha = 0.85f))
    T(st.verse?.copyright?.takeIf { it.isNotBlank() } ?: if (st.verseKey) "The publisher's copyright notice appears here once today's verse has been fetched."
      else "Scripture text comes from API.Bible with your key; its copyright notice appears here.", 12.5.sp, Modifier.padding(top = 4.dp), color = Ink.copy(alpha = 0.62f), maxLines = 5)
  }
}

@Composable
private fun Rows.AppRows(st: LauncherState) {
  Row("Kids mode", if (st.kidsHasPin) "${st.kidsApps.size} apps" else "Set up") { st.screen = Screen.KIDS }
  val hidden = st.apps.filter { it.pkg in st.hidden }
  if (hidden.isEmpty()) Row("Hidden apps", "None") {}
  hidden.forEachIndexed { i, app ->
    // This row goes away, so its neighbour takes the focus first.
    key(app.pkg) { Row("Unhide ${app.label}", "Hidden", app.pkg) { focus((hidden.getOrNull(i + 1) ?: hidden.getOrNull(i - 1))?.pkg ?: "Kids mode"); st.unhide(app.pkg) } }
  }
  Note("To hide an app, hold OK on it.")
}

@Composable
private fun Rows.RemoteRows(st: LauncherState, actions: Actions) {
  Switch("Built-in app buttons", st.appKeysOn) { st.changeAppKeysOn(it) }
  Row("Remote key test", if (st.appKeys.isEmpty()) "Set up buttons" else "${st.appKeys.size} set up") { st.screen = Screen.REMOTE_KEYS }
  Row("Streaming buttons in other apps", if (st.streamService) "On" else "Off") { actions.remoteSettings() }
  Note("Optional • Opens Accessibility settings. TV Launcher streaming buttons opens your apps from inside other apps and runs the sleep timer. Turn off if volume or navigation repeats change.")
}

@Composable
private fun Rows.SystemRows(st: LauncherState, actions: Actions) {
  val new = st.gh.release?.takeIf { st.gh.phase == GhPhase.AVAILABLE }
  Row("Update launcher", if (new != null) "●  ${new.versionName} available" else st.versionLabel.ifEmpty { "From phone" }) { st.screen = Screen.UPDATE }
  Switch("Check for updates once a day", st.autoCheck) { st.changeAutoCheck(it) }
  Row("What's new", if (st.newsFrom != null) "●  Since your last version" else null) { st.screen = Screen.WHATS_NEW }
  Row("Privacy", if (st.netOn) "What leaves this TV" else "Internet use is off") { st.screen = Screen.PRIVACY }
  Row("Back up, restore & edit from phone", "Scan QR") { st.screen = Screen.PHONE_SETTINGS }
  val left = remember(rememberNow() / 5_000, SleepTimer.deadline) { SleepTimer.minutesLeft() }
  Row("Sleep timer", if (!st.streamService) "Needs streaming buttons service" else if (left == 0) "Off" else "$left min left") { actions.sleepTimer() }
  Row("Diagnostics", "Performance & storage") { st.screen = Screen.HEALTH }
  Row("Android TV settings", null) { actions.systemSettings() }
  Row("Default home app", "Open") { actions.homeSettings() }
}
