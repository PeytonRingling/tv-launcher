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
  }): Boolean = handle(event, { st.doubleKeys[it] }, { st.holdKeys[it] }) {
    RemoteKeys.target(event.keyCode, event.scanCode, st.appKeys, st.appKeysOn, installed)
  }

  fun handle(event: KeyEvent, doubleOf: (RemoteKeys.ButtonId) -> String?, holdOf: (RemoteKeys.ButtonId) -> String?, singleOf: () -> String?): Boolean {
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
    val double = doubleOf(id)
    val hold = holdOf(id)
    if (double == null && hold == null) return false
    val single = singleOf()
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

/** What a button does outside the launcher (another app or the screensaver is in front). */
internal object StreamingButtons {
  class Buttons(sp: android.content.SharedPreferences) {
    val single = RemoteKeys.parse(sp.getString("appKeys", null))
    val double = RemoteKeys.parse(sp.getString("doubleKeys", null))
    val hold = RemoteKeys.parse(sp.getString("holdKeys", null))
    val builtIn = sp.getBoolean("appKeysOn", true)
    val all get() = single + double + hold
  }
  /** Null for the keys that always stay with the app in front (navigation, volume, power, voice): the common case, kept cheap. */
  fun buttons(ctx: Context, code: Int, scan: Int): Buttons? {
    if (RemoteKeys.isReserved(code)) return null
    return Buttons(ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)).takeIf { RemoteKeys.worksOutsideHome(code, scan, it.all) }
  }
  /** What a normal press opens. Matches Home when a custom app was removed. */
  fun single(ctx: Context, b: Buttons, code: Int, scan: Int): String? =
    RemoteKeys.target(code, scan, b.single, b.builtIn) { Apps.canOpen(ctx, it) }?.takeIf { it != ctx.packageName }

  /** Opens an app, Android settings, or the launcher's own All apps / inputs menu. */
  fun open(ctx: Context, target: String): Boolean {
    if (!Kids.allows(ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE), target)) {
      android.widget.Toast.makeText(ctx, "Kids mode is on", android.widget.Toast.LENGTH_SHORT).show(); return true
    }
    val intent = when (target) {
      RemoteKeys.SLEEP -> { android.widget.Toast.makeText(ctx, SleepTimer.cycle(), android.widget.Toast.LENGTH_LONG).show(); return true }
      RemoteKeys.SETTINGS -> Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      RemoteKeys.KIDS, RemoteKeys.ALL_APPS, RemoteKeys.INPUTS -> Intent(ACTION_MENU).setClass(ctx, MainActivity::class.java).putExtra(EXTRA_MENU, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).also { kidsAsked = target == RemoteKeys.KIDS }
      else -> Apps.intentFor(ctx, target) ?: return false
    }
    return runCatching { ctx.startActivity(intent) }.isSuccess
  }
  const val ACTION_MENU = "com.peyton.tvlauncher.MENU"
  const val EXTRA_MENU = "menu"
  /** The menu another part of the launcher asked for; anything else (the activity is exported) is ignored. */
  fun menuOf(i: Intent?): String? = if (i?.action != ACTION_MENU) null else i.getStringExtra(EXTRA_MENU)?.takeIf { it == RemoteKeys.ALL_APPS || it == RemoteKeys.INPUTS || (it == RemoteKeys.KIDS && kidsAsked) }.also { kidsAsked = false }
  /** Kids mode only answers this process, so no other app can lock the TV. */
  @Volatile private var kidsAsked = false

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

  private val gestures = ShortcutGestures { StreamingButtons.open(this, it) }

  private var kids: KidsWatch? = null

  override fun onServiceConnected() { super.onServiceConnected(); LauncherHealth.install(this); SleepTimer.attach(this); if (kids == null) kids = KidsWatch(this).also { it.attach() } }
  override fun onUnbind(intent: Intent?): Boolean { stopped(); return super.onUnbind(intent) }
  override fun onDestroy() { stopped(); super.onDestroy() }
  private fun stopped() { gestures.cancel(); consumed.clear(); SleepTimer.detach(this); kids?.detach(); kids = null }

  override fun onKeyEvent(event: KeyEvent): Boolean {
    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) SleepTimer.onButton()
    return routeButton(event)
  }

  internal fun routeButton(event: KeyEvent): Boolean {
    if (RemoteKeys.isReserved(event.keyCode)) return false
    val id = RemoteKeys.ButtonId.of(event.keyCode, event.scanCode) ?: return false
    if (event.action == KeyEvent.ACTION_UP) return consumed.remove(id) || gestures.handle(event, { null }, { null }) { null }
    if (event.action != KeyEvent.ACTION_DOWN) return false
    if (event.repeatCount > 0) return id in consumed || gestures.handle(event, { null }, { null }) { null }
    consumed.remove(id)
    // The screensaver opens the app itself: a press consumed here would never wake it.
    if (launcherActive || AmbientDream.showing) return false
    val b = StreamingButtons.buttons(this, event.keyCode, event.scanCode) ?: return false
    if (gestures.handle(event, { b.double[it] }, { b.hold[it] }) { StreamingButtons.single(this, b, event.keyCode, event.scanCode) }) return true
    val target = StreamingButtons.single(this, b, event.keyCode, event.scanCode) ?: return false
    if (!StreamingButtons.open(this, target)) return false
    consumed.add(id)
    return true
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
  override fun onInterrupt() { consumed.clear(); gestures.cancel() }
}
