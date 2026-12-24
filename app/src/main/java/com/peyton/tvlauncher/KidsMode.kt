package com.peyton.tvlauncher

import android.content.SharedPreferences
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.security.MessageDigest

/**
 * Kids mode: Home shows only chosen apps; Settings, inputs, app menus and dock editing ask for a PIN, which ends it.
 * It locks this launcher and the remote buttons it handles, not Google TV's own menus. Stored in the "launcher" prefs, which
 * the optional button service also reads. The PIN is kept as a salted hash and never goes into a phone backup.
 */
object Kids {
  const val ON = "kidsOn"; const val APPS = "kidsApps"; private const val PIN = "kidsPin"
  const val DIGITS = 4
  private const val MAX_MISSES = 5
  private const val LOCK_MS = 60_000L
  private var misses = 0
  private var lockedUntil = 0L

  fun on(sp: SharedPreferences) = sp.getBoolean(ON, false)
  fun apps(sp: SharedPreferences): Set<String> = sp.getStringSet(APPS, emptySet())!!.toSet()
  fun hasPin(sp: SharedPreferences) = sp.contains(PIN)
  /** May this app or launcher menu open right now? All apps only lists the chosen apps; the sleep timer is harmless. */
  fun allows(sp: SharedPreferences, target: String) = !on(sp) || target == RemoteKeys.ALL_APPS || target == RemoteKeys.SLEEP || target == RemoteKeys.KIDS ||
    (target in apps(sp) && KidsTime.stop(sp) == null)

  fun setPin(sp: SharedPreferences, pin: String) {
    val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }.hex()
    sp.edit().putString(PIN, "$salt:${hash(salt, pin)}").apply(); misses = 0; lockedUntil = 0
  }

  enum class Check { OK, WRONG, LOCKED }
  fun check(sp: SharedPreferences, pin: String, now: Long = SystemClock.elapsedRealtime()): Check {
    if (now < lockedUntil) return Check.LOCKED
    val (salt, want) = (sp.getString(PIN, null) ?: return Check.OK).split(':')
    if (MessageDigest.isEqual(hash(salt, pin).toByteArray(), want.toByteArray())) { misses = 0; return Check.OK }
    if (++misses >= MAX_MISSES) { misses = 0; lockedUntil = now + LOCK_MS; return Check.LOCKED }
    return Check.WRONG
  }
  internal fun resetTries() { misses = 0; lockedUntil = 0 }

  private fun hash(salt: String, pin: String) = MessageDigest.getInstance("SHA-256").digest("$salt/$pin".toByteArray()).hex()
  private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}

/** PIN digits typed with number keys, or picked with ▲▼ and OK. */
class PinEntry {
  val digits = IntArray(Kids.DIGITS)
  var pos = 0; private set
  val pin get() = digits.joinToString("")
  fun clear() { digits.fill(0); pos = 0 }

  /** Null = not ours, false = changed, true = complete. */
  fun key(code: Int): Boolean? = when (code) {
    KeyEvent.KEYCODE_DPAD_UP -> { digits[pos] = (digits[pos] + 1) % 10; false }
    KeyEvent.KEYCODE_DPAD_DOWN -> { digits[pos] = (digits[pos] + 9) % 10; false }
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DEL -> { if (pos > 0) pos--; false }
    KeyEvent.KEYCODE_DPAD_RIGHT -> { if (pos < digits.lastIndex) pos++; false }
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> type(code - KeyEvent.KEYCODE_0)
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> type(code - KeyEvent.KEYCODE_NUMPAD_0)
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> next()
    else -> null
  }
  private fun type(d: Int): Boolean { digits[pos] = d; return next() }
  private fun next(): Boolean { if (pos == digits.lastIndex) return true; pos++; return false }
}

fun minutesLabel(m: Int) = if (m < 60) "$m min" else if (m % 60 == 0) "${m / 60} hour${if (m == 60) "" else "s"}" else "${m / 60} h ${m % 60} min"

/** Full-screen PIN prompt. [masked]: digits already passed show as dots. [onPin] returns the message to show, or null when done. */
@Composable
fun PinPad(title: String, sub: String, masked: Boolean, onDismiss: () -> Unit, onPin: (String) -> String?) {
  val entry = remember { PinEntry() }
  var tick by remember { mutableIntStateOf(0) }
  var message by remember { mutableStateOf<String?>(null) }
  // OK opened this prompt: its release must not count as the first digit.
  var armed by remember { mutableStateOf(false) }
  val fr = remember { FocusRequester() }
  LaunchedEffect(Unit) { tryFocus(fr) }
  @Suppress("UNUSED_EXPRESSION") tick
  Box(
    Modifier.fillMaxSize().background(Color(0xCC000000)).focusRequester(fr)
      .spoken("$title. Digit ${entry.pos + 1} of ${Kids.DIGITS}, ${entry.digits[entry.pos]}. ${message ?: ""}", live = true)
      .onPreviewKeyEvent { e ->
        val n = e.nativeKeyEvent; val down = n.action == KeyEvent.ACTION_DOWN
        if (n.keyCode == KeyEvent.KEYCODE_BACK || n.keyCode == KeyEvent.KEYCODE_ESCAPE) { if (!down) onDismiss(); return@onPreviewKeyEvent true }
        if (RemoteKeys.isReserved(n.keyCode) && !RemoteKeys.isNav(n.keyCode)) return@onPreviewKeyEvent false   // volume, power
        if (down && n.repeatCount == 0) armed = true
        if (down && armed && (n.repeatCount == 0 || n.keyCode == KeyEvent.KEYCODE_DPAD_UP || n.keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) when (entry.key(n.keyCode)) {
          true -> { message = onPin(entry.pin); entry.clear(); tick++ }
          false -> { message = null; tick++ }
          null -> {}
        }
        true
      }.focusable(),
    Alignment.Center,
  ) {
    Column(Modifier.width(520.dp).glass(RoundedCornerShape(30.dp), fill = Color(0xF2161923), edge = Color(0x40FFFFFF)).padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      T(title, 26.sp, weight = FontWeight.Medium)
      T(sub, 14.sp, Modifier.padding(top = 4.dp), color = Ink.copy(alpha = 0.65f), maxLines = 2)
      Spacer(Modifier.height(14.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (i in 0 until Kids.DIGITS) ZipDigit(entry.digits[i], selected = i == entry.pos, text = if (masked && i != entry.pos) (if (i < entry.pos) "•" else "–") else null)
      }
      T(message ?: "Number keys type  ·  ▲ ▼ change  ·  OK next  ·  BACK cancels", 14.sp, Modifier.padding(top = 14.dp),
        color = if (message != null) Color(0xFFFFB4A8) else Ink.copy(alpha = 0.7f), weight = FontWeight.Medium, maxLines = 2)
    }
  }
}

/** Asked whenever something locked is opened. The right PIN ends kids mode. */
@Composable
fun KidsPrompt(st: LauncherState) {
  val stop = remember { st.kidsStop() }
  PinPad(stop?.title ?: "Kids mode is on", if (stop != null) "A parent can enter the PIN for more time." else "Enter the PIN to turn it off.", masked = true, onDismiss = { st.kidsPrompt = false }) { st.unlockKids(it) }
}

/** After the PIN, when time is up. */
@Composable
fun KidsMore(st: LauncherState) =
  OverlayMenu("More time?", "Apps close again when it's over", null, listOf(15, 30, 60).map { m -> MenuItem("$m more minutes", Icons.Filled.PlayArrow) { st.giveKids(m) } } +
    MenuItem("Turn off kids mode", Icons.Filled.Clear) { st.stopKids() } + MenuItem("Cancel", Icons.Filled.ArrowBack) { st.kidsMore = false }) { st.kidsMore = false }

@Composable
fun KidsScreen(st: LauncherState) {
  val first = remember { FocusRequester() }
  LaunchedEffect(st.kidsNewPin) { if (!st.kidsNewPin) { delay(50); tryFocus(first) } }
  val apps = remember(st.apps) { st.apps.sortedBy { it.label.lowercase() } }
  val chosen = apps.count { it.pkg in st.kidsApps }
  Box(Modifier.fillMaxSize()) {
    Backdrop(st.backdrop)
    Row(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 44.dp)) {
      Column(Modifier.width(300.dp)) {
        T("Kids mode", 42.sp, weight = FontWeight.ExtraLight)
        T("Home shows only the apps you choose. Settings, inputs and app menus ask for your PIN.", 14.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.75f), maxLines = 5)
        T("To turn it off, open Settings from Home or hold OK on an app, then enter the PIN.", 14.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.75f), maxLines = 5)
        T("When time is up, the TV goes back to Home and apps ask for the PIN. Assign Kids mode to a remote button in Settings › Remote.", 14.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.75f), maxLines = 6)
        T("It can't block the Google TV system menus, voice search or the TV's own input button.", 13.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.55f), maxLines = 4)
      }
      Spacer(Modifier.width(36.dp))
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        SettingRow("Turn on kids mode", when { !st.kidsHasPin -> "Set a PIN first"; chosen == 0 -> "Choose apps first"; else -> "$chosen apps" },
          { if (!st.kidsHasPin) st.kidsNewPin = true else if (chosen > 0) st.startKids() }, fr = first)
        SettingRow(if (st.kidsHasPin) "Change PIN" else "Set PIN", if (st.kidsHasPin) "••••" else "4 digits", { st.kidsNewPin = true })
        val needs = if (st.streamService) "" else " · needs streaming buttons"
        val bed = st.kidsBed
        fun limit(d: Int) { val l = KidsTime.LIMITS; st.changeKidsLimit(l[(l.indexOf(st.kidsLimit).coerceAtLeast(0) + d + l.size) % l.size]) }
        val flipBed = { st.changeKidsBed(bed.copy(on = !bed.on)) }
        SettingRow("Daily time limit", if (st.kidsLimit == 0) "Off" else minutesLabel(st.kidsLimit) + needs, { limit(1) }, { limit(-1) }, { limit(1) })
        SettingRow("Bedtime", if (bed.on) "On$needs" else "Off", flipBed, flipBed, flipBed)
        if (bed.on) {
          fun start(d: Int) = st.changeKidsBed(bed.copy(start = NightLook.shift(bed.start, d)))
          fun end(d: Int) = st.changeKidsBed(bed.copy(end = NightLook.shift(bed.end, d)))
          SettingRow("Bedtime starts", NightLook.label(bed.start, st.use24h), { start(1) }, { start(-1) }, { start(1) })
          SettingRow("Bedtime ends", NightLook.label(bed.end, st.use24h), { end(1) }, { end(-1) }, { end(1) })
        }
        T("APPS", 12.sp, Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp), weight = FontWeight.SemiBold, color = Ink.copy(alpha = 0.5f), spacing = 2.sp)
        apps.forEach { a -> key(a.pkg) { SettingRow(a.label, if (a.pkg in st.kidsApps) "✓  Allowed" else "Not allowed", { st.toggleKidsApp(a.pkg) }) } }
        Spacer(Modifier.height(40.dp))
      }
    }
    if (st.kidsNewPin) PinPad(if (st.kidsHasPin) "New PIN" else "Set a PIN", "Write it down: a forgotten PIN means clearing the launcher's data.",
      masked = false, onDismiss = { st.kidsNewPin = false }) { st.setKidsPin(it); null }
  }
}
