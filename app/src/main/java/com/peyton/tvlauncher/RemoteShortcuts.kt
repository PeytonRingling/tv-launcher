package com.peyton.tvlauncher

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/** Only explicitly configured gestures delay a normal tap. Each physical button owns its timers. */
internal class ShortcutGestures(private val open: (String) -> Unit) {
  private val handler = Handler(Looper.getMainLooper())
  private class Press(val single: String?, val double: String?, val hold: String?) {
    var released = false
    var fired = false
  }
  private val presses = mutableMapOf<RemoteKeys.ButtonId, Press>()

  fun cancel() {
    handler.removeCallbacksAndMessages(null)
    presses.clear()
  }

  fun handle(event: KeyEvent, st: LauncherState, installed: (String) -> Boolean = { pkg ->
    (if (st.appsLoaded) st.apps else st.dockSnapshot).any { it.pkg == pkg }
  }): Boolean {
    val code = event.keyCode
    if (RemoteKeys.isReserved(code)) return false
    val id = RemoteKeys.ButtonId.of(code, event.scanCode) ?: return false
    val old = presses[id]
    if (event.action == KeyEvent.ACTION_UP) {
      if (old == null) return false
      if (event.isCanceled || old.fired) { presses.remove(id); return true }
      old.released = true
      if (old.double == null) {
        presses.remove(id)
        old.single?.let(open)
      } else handler.postDelayed({
        if (presses[id] === old && !old.fired) { presses.remove(id); old.single?.let(open) }
      }, 280)
      return true
    }
    if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return old != null
    if (old?.released == true && old.double != null) {
      old.fired = true
      old.released = false
      open(old.double)
      return true
    }
    val double = st.doubleKeys[id]
    val hold = st.holdKeys[id]
    if (double == null && hold == null) return false
    val single = RemoteKeys.target(code, event.scanCode, st.appKeys, st.appKeysOn, installed)
    val press = Press(single, double, hold)
    presses[id] = press
    if (hold != null) handler.postDelayed({
      if (presses[id] === press && !press.released && !press.fired) {
        press.fired = true
        open(hold)
      }
    }, 550)
    return true
  }
}

/** Opens the app for a button pressed outside the launcher (another app or the screensaver is in front). */
internal object StreamingButtons {
  fun intentFor(ctx: Context, code: Int, scan: Int): Intent? {
    val prefs = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)
    val user = RemoteKeys.parse(prefs.getString("appKeys", null))
    if (!RemoteKeys.worksOutsideHome(code, scan, user)) return null
    // Match Home when a custom app was removed. Launcher-only actions still pass through.
    var resolved: Intent? = null
    val target = RemoteKeys.target(code, scan, user, prefs.getBoolean("appKeysOn", true)) { pkg ->
      resolved = Apps.intentFor(ctx, pkg)
      resolved != null
    } ?: return null
    return if (target.startsWith("@") || target == ctx.packageName) null else resolved
  }

  /** Is the optional service switched on in Android's Accessibility settings? */
  fun serviceOn(ctx: Context): Boolean {
    val me = ComponentName(ctx, RemoteShortcutService::class.java)
    return runCatching { Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) }.getOrNull()
      .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
  }
}

/** Explicit Android opt-in. No window content, accessibility event subscription or key history. */
class RemoteShortcutService : AccessibilityService() {
  /** [launcherActive]: the launcher has the key focus and handles its own buttons. */
  companion object { @Volatile var launcherActive = false }
  private val consumed = mutableSetOf<RemoteKeys.ButtonId>()

  override fun onKeyEvent(event: KeyEvent) = routeButton(event)

  internal fun routeButton(event: KeyEvent): Boolean {
    val id = RemoteKeys.ButtonId.of(event.keyCode, event.scanCode) ?: return false
    if (event.action == KeyEvent.ACTION_UP) return consumed.remove(id)
    if (event.action != KeyEvent.ACTION_DOWN) return false
    if (event.repeatCount > 0) return id in consumed
    consumed.remove(id)
    // The screensaver opens the app itself: a press consumed here would never wake it.
    if (launcherActive || AmbientDream.showing) return false
    val intent = StreamingButtons.intentFor(this, event.keyCode, event.scanCode) ?: return false
    if (runCatching { startActivity(intent) }.isFailure) return false
    consumed.add(id)
    return true
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
  override fun onInterrupt() { consumed.clear() }
}
