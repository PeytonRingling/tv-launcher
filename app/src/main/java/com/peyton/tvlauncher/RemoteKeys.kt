package com.peyton.tvlauncher

import android.view.KeyEvent as NKey

/**
 * Remote keys: which ones the launcher may consume, and the app-button fallback.
 *
 * The rule that fixes the "dead remote button" class of bugs: the launcher only ever consumes keys it acts on
 * ([isNav]). Everything else (app buttons, volume, media, channel, numbers) passes through to Android, also while
 * the launcher is waking from ambient mode, revealing the Minimal dock or leaving the Arcade attract screen.
 *
 * Most Google TV app buttons never reach any app: the window manager consumes them and asks Google TV's home
 * (launcherx) to open the app. The fallback here only sees buttons that do reach the launcher. See docs/REMOTE_KEYS.md.
 */
object RemoteKeys {
  /** Keys the launcher's own UI acts on. Only these may be swallowed by a wake gate. */
  fun isNav(code: Int): Boolean = when (code) {
    NKey.KEYCODE_DPAD_UP, NKey.KEYCODE_DPAD_DOWN, NKey.KEYCODE_DPAD_LEFT, NKey.KEYCODE_DPAD_RIGHT, NKey.KEYCODE_DPAD_CENTER,
    NKey.KEYCODE_ENTER, NKey.KEYCODE_NUMPAD_ENTER, NKey.KEYCODE_BUTTON_A, NKey.KEYCODE_BACK, NKey.KEYCODE_ESCAPE, NKey.KEYCODE_MENU -> true
    else -> false
  }

  /** Keys that can never be given an app: navigation, Home, volume, power, voice. */
  fun isReserved(code: Int): Boolean = isNav(code) || when (code) {
    NKey.KEYCODE_HOME, NKey.KEYCODE_VOLUME_UP, NKey.KEYCODE_VOLUME_DOWN, NKey.KEYCODE_VOLUME_MUTE, NKey.KEYCODE_MUTE,
    NKey.KEYCODE_POWER, NKey.KEYCODE_TV_POWER, NKey.KEYCODE_SLEEP, NKey.KEYCODE_WAKEUP, NKey.KEYCODE_SEARCH,
    NKey.KEYCODE_VOICE_ASSIST, NKey.KEYCODE_ASSIST -> true
    else -> false
  }

  /** A physical button: by keycode, or by scancode when Android has no keycode for it (keycode 0). */
  @JvmInline value class ButtonId(val id: String) {
    companion object {
      fun of(code: Int, scan: Int): ButtonId? = when {
        code != NKey.KEYCODE_UNKNOWN -> ButtonId("k$code")
        scan > 0 -> ButtonId("s$scan")
        else -> null
      }
    }
  }

  /** Targets that aren't apps. */
  const val ALL_APPS = "@allapps"
  const val INPUTS = "@inputs"
  const val SETTINGS = "@settings"
  const val SLEEP = "@sleep"
  const val KIDS = "@kids"

  /**
   * Built-in map from keycodes published for Hisense, Google, TCL and Sony Google TV remotes. A keycode can list
   * several apps; the first installed one wins. Used only for buttons that reach the launcher.
   */
  val DEFAULTS: Map<ButtonId, List<String>> = mapOf(
    ButtonId("k265") to listOf("com.netflix.ninja"),                    // STEM_1: Netflix on Hisense/MediaTek remotes
    ButtonId("k191") to listOf("com.netflix.ninja"),                    // BUTTON_4: Netflix on Google remotes
    ButtonId("k4062") to listOf("com.netflix.ninja"),                   // TCL Netflix
    ButtonId("k190") to listOf("com.google.android.youtube.tv"),        // BUTTON_3: YouTube (Hisense, Google)
    ButtonId("k4065") to listOf("com.google.android.youtube.tv"),       // TCL YouTube
    ButtonId("k295") to listOf("com.amazon.amazonvideo.livingroom"),    // VIDEO_APP_7: Prime Video on Hisense
    ButtonId("k4099") to listOf("com.amazon.amazonvideo.livingroom"),   // TCL Prime Video
    ButtonId("k607") to listOf("com.disney.disneyplus"),                // Hisense Disney+
    ButtonId("k${NKey.KEYCODE_ALL_APPS}") to listOf(ALL_APPS),          // Hisense "Apps" button
  )

  /** The streaming apps behind [DEFAULTS], for the remote checklist and "isn't installed" hints. */
  val BRANDS: List<Pair<String, String>> = listOf(
    "Netflix" to "com.netflix.ninja", "YouTube" to "com.google.android.youtube.tv",
    "Prime Video" to "com.amazon.amazonvideo.livingroom", "Disney+" to "com.disney.disneyplus",
  )
  /** The streaming app printed on this button, if it's a known one. */
  fun brand(code: Int): Pair<String, String>? = DEFAULTS[ButtonId("k$code")]?.let { apps -> BRANDS.firstOrNull { it.second in apps } }

  /** Android's keycodes for programmable app buttons: STEM_PRIMARY..3, BUTTON_1..16, VIDEO/FEATURED/DEMO_APP. */
  private fun isAppCode(code: Int) = code in NKey.KEYCODE_STEM_PRIMARY..NKey.KEYCODE_STEM_3 ||
    code in NKey.KEYCODE_BUTTON_1..NKey.KEYCODE_BUTTON_16 || code in 289..304
  /** Worth a "no app yet" hint. Maker-only codes stay silent: they can also be source or picture buttons. */
  fun isStreamingButton(code: Int): Boolean = isAppCode(code) || brand(code) != null

  /**
   * May the optional service open this button's app while another app is in front? Known streaming buttons, plus buttons
   * the user set up when nothing else uses them. Media, channel, number and color keys always stay with the app.
   */
  fun worksOutsideHome(code: Int, scan: Int, user: Map<ButtonId, String>): Boolean = when {
    isReserved(code) || code == NKey.KEYCODE_ALL_APPS -> false
    ButtonId("k$code") in DEFAULTS -> true
    code != NKey.KEYCODE_UNKNOWN && code in names && !isAppCode(code) -> false
    else -> ButtonId.of(code, 0)?.let { it in user } == true || (scan > 0 && ButtonId("s$scan") in user)
  }

  /** Persisted user bindings: "k265=com.netflix.ninja,s470=..." (keys are [ButtonId]s, values package names). */
  fun parse(s: String?): Map<ButtonId, String> = s.orEmpty().split(',').mapNotNull { e ->
    val i = e.indexOf('='); if (i <= 1) return@mapNotNull null
    val k = e.substring(0, i); val v = e.substring(i + 1)
    if ((k[0] != 'k' && k[0] != 's') || k.substring(1).toIntOrNull() == null || v.isBlank()) null else ButtonId(k) to v
  }.toMap()
  fun format(m: Map<ButtonId, String>): String = m.entries.joinToString(",") { "${it.key.id}=${it.value}" }

  /**
   * What a key should open, or null to leave it alone. User bindings win over the built-in map; a binding by keycode
   * wins over one by scancode. [installed] answers whether a package can be opened.
   */
  fun target(code: Int, scan: Int, user: Map<ButtonId, String>, defaultsOn: Boolean, installed: (String) -> Boolean): String? {
    if (isReserved(code)) return null
    val ids = listOfNotNull(ButtonId.of(code, 0), if (scan > 0) ButtonId("s$scan") else null)
    for (id in ids) user[id]?.let { t -> if (t.startsWith("@") || installed(t)) return t }
    if (!defaultsOn) return null
    for (id in ids) DEFAULTS[id]?.firstOrNull { it.startsWith("@") || installed(it) }?.let { return it }
    return null
  }

  /** Android's name for a keycode ("STEM_1"), or "Key 607" for codes only the TV maker knows. */
  fun name(code: Int): String = names[code] ?: "Key $code"
  private val names: Map<Int, String> by lazy {
    NKey::class.java.fields.filter { it.name.startsWith("KEYCODE_") && it.type == Int::class.javaPrimitiveType }
      .associate { it.getInt(null) to it.name.removePrefix("KEYCODE_") }
  }
}

/** Last key seen by the launcher (shown on the Remote key test screen). */
data class KeySeen(val code: Int, val scan: Int, val device: String, val at: Long, val deliveryMs: Long? = null, val taps: Int = 1)

/** What [MainActivity.dispatchKeyEvent] does with one key event. Pure, so the whole policy is unit-tested. */
sealed interface KeyRoute {
  /** Let the launcher's UI or Android handle it as usual. */
  data object Pass : KeyRoute
  /** Wake from ambient and also let the key through (app buttons, volume, media...). */
  data object WakeAndPass : KeyRoute
  /** Wake from ambient and consume this navigation key (DOWN and its UP), so OK doesn't also open something. */
  data object WakeAndSwallow : KeyRoute
  /** Consume (DOWN and UP) and open this target. */
  data class Open(val target: String) : KeyRoute
  /** Part of a key already handled (the UP or repeats of a swallowed/opened DOWN). */
  data object Swallow : KeyRoute
}

/** The launcher-wide key policy. Keeps the one piece of state it needs: the presses whose UP must be swallowed. */
class KeyPolicy {
  private val handled = mutableSetOf<RemoteKeys.ButtonId>()
  fun route(code: Int, scan: Int, down: Boolean, repeat: Int, ambient: Boolean, keyTest: Boolean, open: (Int, Int) -> String?): KeyRoute {
    val id = RemoteKeys.ButtonId.of(code, scan)
    // Launching another activity can send UP to a different window. A fresh DOWN always starts a press.
    if (id != null) {
      if (!down) return if (handled.remove(id)) KeyRoute.Swallow else KeyRoute.Pass
      if (repeat > 0 && id in handled) return KeyRoute.Swallow
      if (repeat == 0) handled.remove(id)
    }
    // The key test screen records everything and opens nothing, so a button can be inspected without launching.
    val t = if (keyTest || !down || repeat > 0) null else open(code, scan)
    if (t != null) { if (id != null) handled.add(id); return KeyRoute.Open(t) }
    if (ambient && down) {
      if (RemoteKeys.isNav(code)) { if (id != null) handled.add(id); return KeyRoute.WakeAndSwallow }
      return KeyRoute.WakeAndPass
    }
    return KeyRoute.Pass
  }
}
