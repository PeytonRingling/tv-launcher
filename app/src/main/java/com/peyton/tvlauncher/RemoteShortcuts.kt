package com.peyton.tvlauncher

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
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

  fun handle(event: KeyEvent, st: LauncherState): Boolean {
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
    val single = RemoteKeys.target(code, event.scanCode, st.appKeys, st.appKeysOn) { pkg -> st.apps.any { it.pkg == pkg } }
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

/** Explicit Android opt-in. No window content, accessibility event subscription or key history. */
class RemoteShortcutService : AccessibilityService() {
  companion object { @Volatile var launcherActive = false }
  private val consumed = mutableSetOf<Int>()

  override fun onKeyEvent(event: KeyEvent) = routeButton(event)

  internal fun routeButton(event: KeyEvent): Boolean {
    val code = event.keyCode
    if (event.action == KeyEvent.ACTION_UP) return consumed.remove(code)
    if (event.action != KeyEvent.ACTION_DOWN) return false
    if (event.repeatCount > 0) return code in consumed
    consumed.remove(code)
    if (launcherActive || RemoteKeys.isReserved(code) || code == KeyEvent.KEYCODE_ALL_APPS) return false
    val id = RemoteKeys.ButtonId.of(code, 0) ?: return false
    if (id !in RemoteKeys.DEFAULTS) return false
    val prefs = getSharedPreferences("launcher", MODE_PRIVATE)
    val user = RemoteKeys.parse(prefs.getString("appKeys", null))
    val target = user[id] ?: RemoteKeys.DEFAULTS[id]?.firstOrNull()?.takeIf { prefs.getBoolean("appKeysOn", true) }
    if (target == null || target.startsWith("@") || target == packageName) return false
    val intent = Apps.intentFor(this, target) ?: return false
    if (runCatching { startActivity(intent) }.isFailure) return false
    consumed.add(code)
    return true
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
  override fun onInterrupt() { consumed.clear() }
}
