package com.peyton.tvlauncher

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.view.doOnPreDraw
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity(), Actions {
  internal lateinit var st: LauncherState
  private var lastInput = SystemClock.uptimeMillis()
  private val gestures = ShortcutGestures { target ->
    stopAmbient()
    openKeyTarget(target, shortcutApp(target)?.let { shortcutIntent(it) })
  }
  private val keys = KeyPolicy()
  private var ambientJob: Job? = null
  private var loadJob: Job? = null
  private val firstFrame = CompletableDeferred<Unit>()
  private var backdropKey: String? = null


  @OptIn(kotlinx.coroutines.FlowPreview::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    val createdAt = SystemClock.uptimeMillis()
    super.onCreate(savedInstanceState)
    LauncherHealth.install(this)
    WindowCompat.setDecorFitsSystemWindows(window, false)
    WindowInsetsControllerCompat(window, window.decorView).apply {
      hide(WindowInsetsCompat.Type.systemBars())
      systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
    VerseSeed.applyNoticeDefault(Prefs(this).sp, BuildConfig.VERSE_NOTICE_OFF_BY_DEFAULT)   // before the first frame: no flip
    st = LauncherState(Prefs(this))
    if (Prefs(this).lastVersionCode != BuildConfig.VERSION_CODE.toLong()) LauncherHealth.forgive(this)   // an update may have fixed it
    st.plain = LauncherHealth.keepsCrashing(this)
    // Cold start: last dock + frosted backdrop from app storage, before the first frame (a few small PNGs), so the dock
    // and glass are complete immediately; the live app load below swaps in identical entries without any reflow.
    if (!st.plain) st.dockSnapshot = DockCache.load(this)
    if (!st.plain) DockCache.loadBackdrop(this)?.let {
      backdropKey = getSharedPreferences("launcher", MODE_PRIVATE).getString("backdropKey", null)
      st.backdrop = it; st.wallpaper = it
    }   // sharp wallpaper crossfades in over it
    if (savedInstanceState == null) StreamingButtons.menuOf(intent)?.let { openKeyTarget(it, null) }   // a remote button started the launcher
    setContent { LauncherRoot(st, this) }
    window.decorView.doOnPreDraw {
      val drawn = SystemClock.uptimeMillis()
      st.drawMs = drawn - createdAt
      val born = android.os.Process.getStartUptimeMillis()
      if (createdAt - born in 0L until 15_000L) st.processMs = drawn - born
      // Resume deferred work after traversal, outside the first draw.
      it.post { firstFrame.complete(Unit) }
    }
    val filter = android.content.IntentFilter().apply {
      addAction(Intent.ACTION_PACKAGE_ADDED)
      addAction(Intent.ACTION_PACKAGE_REMOVED)
      addAction(Intent.ACTION_PACKAGE_CHANGED)
      addAction(Intent.ACTION_PACKAGE_REPLACED)
      addDataScheme("package")
    }
    androidx.core.content.ContextCompat.registerReceiver(this, packages, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
      override fun handleOnBackPressed() {
        when {
          st.ambient -> stopAmbient()
          st.kidsPrompt -> st.kidsPrompt = false
          st.kidsNewPin -> st.kidsNewPin = false
          st.kidsMore -> st.kidsMore = false
          st.sleepOffer -> st.sleepOffer = false
          st.dockEdit != null -> st.dockEdit = null
          st.menuFor != null -> st.menuFor = null
          st.inputsOpen -> st.inputsOpen = false
          st.allApps -> st.allApps = false
          st.moving != null -> st.moving = null
          st.remotePick -> st.remotePick = false
          st.screen in setOf(Screen.LAYOUT, Screen.CARDS, Screen.CLOCK, Screen.PHONE_UPLOAD, Screen.MY_PHOTOS, Screen.UPDATE, Screen.WEATHER_ZIP, Screen.VERSE_KEY, Screen.REMOTE_KEYS, Screen.HEALTH, Screen.PHONE_SETTINGS, Screen.KIDS, Screen.PRIVACY, Screen.WHATS_NEW) -> st.screen = Screen.SETTINGS
          st.screen == Screen.SETTINGS && st.settings.inRows -> st.settings.inRows = false
          st.screen != Screen.HOME -> st.screen = Screen.HOME
          else -> st.homeTick++ // a launcher never "exits"; BACK just returns to the top
        }
      }
    })

    // BuildConfig has the installed version without a PackageManager round trip during boot.
    val code = BuildConfig.VERSION_CODE.toLong()
    st.versionLabel = "${BuildConfig.VERSION_NAME} (build $code)"
    val prefs = Prefs(this)
    val last = prefs.lastVersionCode
    if (last != code) {
      prefs.lastVersionCode = code
      if (last in 1 until code) {
        st.noteUpdate(last)
        val tip = if (st.newsFrom != null) ". See Settings › System › What's new" else ""
        lifecycleScope.launch { firstFrame.await(); Toast.makeText(this@MainActivity, "TV Launcher updated to ${BuildConfig.VERSION_NAME}$tip", Toast.LENGTH_LONG).show() }
      }
    }
    Updater.pendingFile(this).delete()

    // Background photo worker finished one photo → refresh thumbnails / ambient plan.
    Ingest.onDone = ingestDone
    // Quiet GitHub update check: at most once a day, well after the cold start, never installs anything by itself.
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        delay(20_000)
        while (true) { quietGitHubCheck(); delay(60 * 60_000L) }
      }
    }
    if (!st.plain) startExtras()
  }

  /** Everything beyond opening apps, settings and updates. Skipped after repeated crashes. */
  private fun startExtras() {
    @Suppress("DEPRECATION")
    frames = FrameStats.attach(window, windowManager.defaultDisplay.refreshRate)
    lifecycleScope.launch {
      androidx.compose.runtime.snapshotFlow {
        when {
          st.ambient -> "Ambient"
          st.screen != Screen.HOME -> st.screen.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
          st.allApps -> "All apps"
          else -> "Home, ${st.layout.title}"
        }
      }.collect { FrameStats.screen(it) }
    }
    // Keep the snapshot in step with the live dock (after loads, edits, installs/uninstalls), off the main thread.
    lifecycleScope.launch {
      // Retain metadata only, so a memory trim can release the original bitmaps.
      var saved = DockCache.keys(st.dockSnapshot)
      androidx.compose.runtime.snapshotFlow { if (st.appsLoaded) st.favoriteApps else null }
        .filterNotNull().distinctUntilChanged().debounce(1500L)
        .collect { favs ->
          val current = DockCache.keys(favs)
          if (current == null || current != saved) {
            withContext(Dispatchers.IO) { DockCache.save(this@MainActivity, favs) }
            saved = current
          }
        }
    }
    loadPhotos()
    lifecycleScope.launch { firstFrame.await(); weather.start(); weather.startAlerts(); CalendarController(this@MainActivity, st, calendar).start() }
    // Private builds only: move a compiled-in API.Bible key into private storage once (retries on network errors).
    if (BuildConfig.API_BIBLE_SEED.isNotEmpty()) lifecycleScope.launch {
      while (!st.verseKey) {
        val r = withContext(Dispatchers.IO) { VerseSeed.migrate(Prefs(this@MainActivity).verse, Prefs(this@MainActivity).sp, BuildConfig.API_BIBLE_SEED, installedVc()) }
        if (r == VerseSeed.Result.SAVED) { val s = Prefs(this@MainActivity).verse; st.verseKey = true; st.verseAbbr = s.abbr; st.verseStatus = null; syncVerse() }
        if (r != VerseSeed.Result.RETRY_LATER) break
        delay(15 * 60_000L)
      }
    }
    // Verse of the day: show the cached day at once; sync today + 14 days every 6 h (15 min while today is missing).
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        firstFrame.await()
        st.verseSession++; fumsSession = java.util.UUID.randomUUID().toString(); fumsSent.clear()
        var lastPass = 0L; var lastDay: java.time.LocalDate? = null
        while (true) {
          val today = java.time.LocalDate.now(); val now = System.currentTimeMillis()
          val store = Prefs(this@MainActivity).verse
          val v = withContext(Dispatchers.IO) { store.get(today, now) }
          if (v != st.verse) st.verse = v
          val every = if (st.verse == null) 15 * 60_000L else 6 * 60 * 60_000L
          if (st.verseKey && (today != lastDay || now - lastPass > every)) { syncVerse(); lastPass = now; lastDay = today }
          delay(60_000)
        }
      }
    }
    lifecycleScope.launch {
      firstFrame.await()
      delay(1200) // leave the first wallpaper decode and remote input some headroom
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
          dailyPhoto.refresh()
          if (st.wallpaperChoice < 0 && lastWallDay != java.time.LocalDate.now().toEpochDay() && st.wallpapers.isNotEmpty()) wallpaperChanged()
          delay(60_000)
        }
      }
    }
    // Idle → ambient.
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.RESUMED) {
        lastInput = SystemClock.uptimeMillis()
        while (true) {
          delay(5_000)
          val m = st.idleMinutes
          if (!st.ambient && m > 0 && SystemClock.uptimeMillis() - lastInput > m * 60_000L) startAmbient()
          offerSleep()
        }
      }
    }
    lifecycleScope.launch { delay(LauncherHealth.QUICK_MS); LauncherHealth.forgive(this@MainActivity) }
  }

  override fun onResume() {
    super.onResume()
    lastInput = SystemClock.uptimeMillis()
    RemoteShortcutService.launcherActive = hasWindowFocus()
    st.streamService = StreamingButtons.serviceOn(this)
    st.screenReader = screenReaderOn(this)
    if (KidsTime.stopped) { KidsTime.stopped = false; if (st.kidsStop() != null) st.kidsPrompt = true }
    if (loadJob?.isActive != true && (!st.appsLoaded || dirtyApps || SystemClock.uptimeMillis() - lastScan > 300_000L)) reloadApps()
    if (trimmed) {
      trimmed = false
      wallpaperChanged()
      if (!st.plain) dailyPhoto.refresh()
    }
    inputJob?.cancel()
    inputJob = lifecycleScope.launch {
      firstFrame.await()
      st.inputs = withContext(Dispatchers.IO) { loadInputs() }
    }
    loadRecents()
    st.canInstall = Updater.canInstall(this)
    if (st.update?.phase == UpdatePhase.NEEDS_PERMISSION && st.canInstall) installPending()

  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    if (intent.action == Updater.ACTION_STATUS) { onInstallStatus(intent); return }
    StreamingButtons.menuOf(intent)?.let { stopAmbient(); gestures.cancel(); openKeyTarget(it, null); return }
    if (intent.action == Intent.ACTION_MAIN) {
      // onNewIntent runs before onResume when HOME brings the launcher back from an app.
      val inFront = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
      stopAmbient()
      gestures.cancel()
      st.goHome(inFront)
    }
  }

  private var inputJob: Job? = null
  private var lastScan = 0L
  private var dirtyApps = true
  private var trimmed = false
  private val packages = object : android.content.BroadcastReceiver() {
    override fun onReceive(ctx: android.content.Context, intent: Intent) {
      // First half of an app update: ADDED/REPLACED follows. Reloading now would blink the app out of the dock.
      if (intent.action == Intent.ACTION_PACKAGE_REMOVED && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
      dirtyApps = true
      if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) reloadApps(250) else loadJob?.cancel()
    }
  }

  /** A system panel over the launcher takes the keys, so the optional service handles streaming buttons until it closes. */
  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    RemoteShortcutService.launcherActive = hasFocus && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
  }

  override fun onPause() {
    RemoteShortcutService.launcherActive = false
    gestures.cancel()
    super.onPause()
  }

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level < android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
      level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
    // While visible the UI holds the same bitmaps: dropping the memo would free nothing and force a full icon re-decode.
    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
      lifecycleScope.launch(Dispatchers.IO) { Apps.trim() }
      loadJob?.cancel()
      wallJob?.cancel()
      dailyPhoto.invalidate()
      st.releaseArtwork()
      trimmed = true
    }
  }

  private fun reloadApps(debounce: Long = 0) {
    loadJob?.cancel()
    loadJob = lifecycleScope.launch {
      delay(debounce)
      val snapshot = st.dockSnapshot
      if (snapshot.isNotEmpty()) firstFrame.await()
      val started = SystemClock.uptimeMillis()
      val priority = (st.favorites + st.recents).toSet()
      val list = withContext(Dispatchers.IO) { Apps.load(this@MainActivity, priority, snapshot) { ensureActive() } }
      lastScan = SystemClock.uptimeMillis()
      st.refreshMs = lastScan - started
      dirtyApps = false
      st.updateApps(list)
    }
  }

  // ------------------------------------------------------------ input / idle

  private fun shortcutApp(pkg: String) =
    (if (st.appsLoaded) st.apps else st.dockSnapshot).firstOrNull { it.pkg == pkg }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    lastInput = SystemClock.uptimeMillis()
    val keyTest = st.screen == Screen.REMOTE_KEYS
    if (keyTest) gestures.cancel()
    if (keyTest && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
      val previous = st.lastKey
      val device = event.device?.name ?: ""
      val taps = previous?.takeIf { it.code == event.keyCode && it.scan == event.scanCode && it.device == device }?.taps ?: 0
      val seen = KeySeen(event.keyCode, event.scanCode, device, event.eventTime,
        (lastInput - event.eventTime).coerceAtLeast(0L), taps + 1)
      st.lastKey = seen
      if (!st.remotePick && !RemoteKeys.isReserved(event.keyCode) && RemoteKeys.ButtonId.of(event.keyCode, event.scanCode) != null) st.lastBindable = seen
      val opens = RemoteKeys.target(event.keyCode, event.scanCode, st.appKeys, true) { true }
      RemoteKeys.BRANDS.firstOrNull { it.second == opens }?.let { st.testedBrands += it.second }
    }
    if (st.ambient && !keyTest && (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
      if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) st.ambientStep += if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
      return true
    }
    if (!keyTest && gestures.handle(event, st) { pkg ->
        shortcutApp(pkg)?.component != null || Apps.canOpen(this, pkg)
      }) { stopAmbient(); return true }
    var resolved: Intent? = null
    val route = keys.route(event.keyCode, event.scanCode, event.action == KeyEvent.ACTION_DOWN, event.repeatCount, st.ambient, keyTest) { c, s ->
      RemoteKeys.target(c, s, st.appKeys, st.appKeysOn) { pkg ->
        val app = shortcutApp(pkg)
        resolved = app?.let { shortcutIntent(it) } ?: Apps.intentFor(this, pkg)
        resolved != null
      }
    }
    if (!keyTest && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
      (route == KeyRoute.Pass || route == KeyRoute.WakeAndPass) && offerSetup(event)) return true
    return when (route) {
      KeyRoute.Swallow -> true
      KeyRoute.WakeAndSwallow -> { stopAmbient(); true }
      KeyRoute.WakeAndPass -> { stopAmbient(); super.dispatchKeyEvent(event) }
      is KeyRoute.Open -> { stopAmbient(); openKeyTarget(route.target, resolved); true }
      KeyRoute.Pass -> super.dispatchKeyEvent(event)
    }
  }

  private var offered: RemoteKeys.ButtonId? = null
  private var offeredAt = 0L
  /** A streaming button with nothing to open says why; a second press within 6 s goes straight to choosing its app. */
  private fun offerSetup(event: KeyEvent): Boolean {
    val code = event.keyCode
    if (st.kidsOn || !st.appKeysOn || !RemoteKeys.isStreamingButton(code)) return false
    val id = RemoteKeys.ButtonId.of(code, event.scanCode) ?: return false
    feedback?.cancel()
    if (id == offered && lastInput - offeredAt < 6_000L) {
      offered = null
      stopAmbient()
      st.goHome(false)
      st.lastBindable = KeySeen(code, event.scanCode, event.device?.name ?: "", event.eventTime)
      st.remotePick = true
      st.screen = Screen.REMOTE_KEYS
      return true
    }
    offered = id; offeredAt = lastInput
    val why = RemoteKeys.brand(code)?.let { "${it.first} isn't installed" } ?: "This button has no app yet"
    feedback = Toast.makeText(this, "$why. Press again to choose an app.", Toast.LENGTH_LONG).also { it.show() }
    return false
  }

  private fun labelOf(pkg: String): String = shortcutApp(pkg)?.label
    ?: runCatching { packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString() }.getOrDefault(pkg)

  /** A remote app button that reached the launcher: open its app (or All apps / Settings). */
  private fun openKeyTarget(t: String, resolved: Intent?) {
    if (!Kids.allows(Prefs(this).sp, t)) { st.unlocked(); return }
    when (t) {
      RemoteKeys.KIDS -> when {
        st.kidsOn -> { st.goHome(false); st.unlocked() }
        !st.kidsHasPin || st.kidsApps.isEmpty() -> say("Set up kids mode in Settings › Apps first.")
        else -> { st.startKids(); say("Kids mode is on") }
      }
      RemoteKeys.ALL_APPS -> { st.goHome(false); st.allApps = !st.plain }
      RemoteKeys.INPUTS -> { st.goHome(false); st.inputsOpen = !st.plain }
      RemoteKeys.SETTINGS -> systemSettings()
      RemoteKeys.SLEEP -> sleepTimer()
      else -> {
        // A package upgrade may have changed the cached launcher activity.
        if ((resolved != null && start(resolved)) || Apps.intentFor(this, t)?.let { start(it) } == true)
          launched(t, labelOf(t))
        else Toast.makeText(this, "Couldn't open that app", Toast.LENGTH_SHORT).show()
      }
    }
  }

  override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
    lastInput = SystemClock.uptimeMillis(); return super.dispatchGenericMotionEvent(ev)
  }

  override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
    lastInput = SystemClock.uptimeMillis()
    if (st.ambient) { if (ev.action == MotionEvent.ACTION_UP) stopAmbient(); return true }
    return super.dispatchTouchEvent(ev)
  }

  // ------------------------------------------------------------ Actions

  override fun startAmbient() {
    if (st.plain) return
    st.menuFor = null; st.inputsOpen = false; st.moving = null; st.allApps = false; st.kidsPrompt = false; st.kidsMore = false; st.sleepOffer = false
    st.ambient = true
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    ambientJob?.cancel()
    // Don't keep the TV awake forever: after 4 h let the system's own sleep / screensaver policy take over.
    ambientJob = lifecycleScope.launch { delay(4 * 60 * 60_000L); window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
  }

  private fun stopAmbient() {
    if (!st.ambient) return
    st.ambient = false
    lastInput = SystemClock.uptimeMillis()
    ambientJob?.cancel()
    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  }

  override fun launch(app: AppEntry) {
    if (st.kidsOn && !Kids.allows(Prefs(this).sp, app.pkg)) { st.unlocked(); return }
    val i = shortcutIntent(app) ?: Apps.launchIntent(this, app)
    if (i != null && (start(i) || Apps.intentFor(this, app.pkg)?.let { start(it) } == true)) launched(app.pkg, app.label)
    else Toast.makeText(this, "Couldn't open ${app.label}", Toast.LENGTH_SHORT).show()
  }

  /** Recent apps: system usage stats if usage access was granted (adb appops), else what was opened from this launcher. */
  private var feedback: Toast? = null
  private fun launched(pkg: String, label: String) {
    st.noteLaunch(pkg)
    feedback?.cancel()
    val left = if (st.kidsOn) KidsTime.left(Prefs(this).sp) else null
    feedback = Toast.makeText(this, "Opening $label" + if (left != null) " · ${minutesLabel(left)} left" else "", Toast.LENGTH_SHORT).also { it.show() }
  }

  private fun shortcutIntent(app: AppEntry) = app.component?.let {
    Intent(Intent.ACTION_MAIN).setComponent(it)
      .addCategory(if (app.leanback) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
  }

  private fun loadRecents() {
    lifecycleScope.launch {
      firstFrame.await()
      val list = withContext(Dispatchers.IO) { Recents.query(this@MainActivity) }
      st.usageAccess = list != null
      if (list != null && list.isNotEmpty()) { st.recents = (list + st.recents).distinct().take(8); st.opened(list); st.refreshDrawer() }
    }
  }

  private val calendar by lazy { Prefs(this).calendar }
  override fun normalHome() { LauncherHealth.forgive(this); recreate() }
  override fun removeCalendar() { calendar.clear(); st.calendar = null }
  private val dailyPhoto by lazy { DailyPhoto(this, st) }

  override fun appInfo(app: AppEntry) {
    if (!st.unlocked()) return
    start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  override fun remoteSettings() {
    if (!st.unlocked()) return
    if (!start(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) systemSettings()
  }

  override fun systemSettings() {
    if (!st.unlocked()) return
    if (!start(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)))
      Toast.makeText(this, "Settings unavailable", Toast.LENGTH_SHORT).show()
  }

  override fun homeSettings() {
    if (!st.unlocked()) return
    val ok = start(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    if (!ok) Toast.makeText(this, "Google TV hides this screen. Use the adb steps in the README to make TV Launcher the default.", Toast.LENGTH_LONG).show()
  }

  override fun inputs(): List<MenuItem> =
    st.inputs.map { MenuItem(it.label, Icons.Filled.PlayArrow, it.sub) { st.inputsOpen = false; it.action() } } +
      MenuItem("All inputs & Live TV", Icons.Filled.ExitToApp) { st.inputsOpen = false; openInputsPanel() }

  private fun loadInputs(): List<InputUi> {
    val out = ArrayList<InputUi>()
    try {
      val tim = getSystemService(TV_INPUT_SERVICE) as? TvInputManager
      tim?.tvInputList?.filter { it.isPassthroughInput && !it.isHidden(this) }?.forEach { info ->
        val base = info.loadLabel(this).toString()
        val custom = info.loadCustomLabel(this)?.toString()?.takeIf { it.isNotBlank() && it != base }
        val num = Regex("\\d+").find(base)?.value ?: ""
        val short = when (info.type) {
          TvInputInfo.TYPE_HDMI -> "H$num"; TvInputInfo.TYPE_COMPOSITE -> "AV"; TvInputInfo.TYPE_COMPONENT -> "YP"; else -> "IN"
        }
        val sub = if (custom != null) base else if (info.type == TvInputInfo.TYPE_HDMI) "HDMI input" else "External input"
        out += InputUi(short, custom ?: base, sub) {
          if (!start(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(info.id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) openInputsPanel()
        }
      }
    } catch (_: Exception) {}
    out += InputUi("TV", "Live TV", "Antenna & channels") { openInputsPanel() }
    return out
  }

  private fun openInputsPanel() {
    val tries = listOf(
      Intent("com.android.tv.action.VIEW_INPUTS"),
      packageManager.getLeanbackLaunchIntentForPackage("com.mediatek.wwtv.tvcenter"),
      packageManager.getLeanbackLaunchIntentForPackage("com.android.tv"),
      packageManager.getLeanbackLaunchIntentForPackage("com.google.android.tv"),
      Intent(Intent.ACTION_VIEW, TvContract.Channels.CONTENT_URI),
    )
    for (i in tries) if (i != null && start(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) return
    Toast.makeText(this, "Use the Input button on your remote", Toast.LENGTH_SHORT).show()
  }

  private val ingestDone: () -> Unit = {
    runOnUiThread {
      if (!isDestroyed) {
        st.photoMetaTick++
        if (!Ingest.busy) refreshMine()
      }
    }
  }

  private var frames: android.view.Window.OnFrameMetricsAvailableListener? = null

  override fun onDestroy() {
    frames?.let { runCatching { window.removeOnFrameMetricsAvailableListener(it) } }
    unregisterReceiver(packages)
    updateServer.stop()
    if (Ingest.onDone === ingestDone) Ingest.onDone = null
    super.onDestroy()
  }

  private fun loadPhotos() {
    lifecycleScope.launch {
      firstFrame.await()
      val (mine, builtin) = withContext(Dispatchers.IO) { MyPhotos.list(this@MainActivity) to Photos.builtins(this@MainActivity) }
      st.myPhotos = mine
      st.photos = builtin
      st.wallpapers = builtin
      wallpaperChanged()   // first: the wallpaper must not wait for the photo backfill scan
      delay(4000) // metadata and face detection are not needed to navigate Home
      withContext(Dispatchers.IO) { MyPhotos.clean(this@MainActivity); Ingest.backfill(this@MainActivity, mine + builtin) }
    }
  }

  // ------------------------------------------------------------ photos from phone (LAN server)

  private var server: PhotoServer? = null

  private var photoStarting = false
  private var photoGen = 0

  override fun startPhotoServer() {
    if (server != null) { linger?.cancel(); st.upload = st.upload?.copy(background = false); return }
    if (photoStarting) return
    photoStarting = true
    val gen = photoGen
    lifecycleScope.launch(kotlinx.coroutines.NonCancellable) {
      val srv = withContext(Dispatchers.IO) {
        PhotoServer.start(this@MainActivity) { batch, total ->
          // Called on a server thread after each saved photo (several may run in parallel).
          runOnUiThread {
            if (gen != photoGen) return@runOnUiThread
            st.upload = st.upload?.let { u ->
              val same = batch != null && batch == curBatch
              if (!same) curBatch = batch
              u.copy(received = u.received + 1, batchDone = if (same) u.batchDone + 1 else 1, batchTotal = total)
            }
            refreshMine()
          }
        }
      }
      val ip = withContext(Dispatchers.IO) { PhotoServer.lanAddress() }
      if (gen == photoGen) photoStarting = false
      if (gen != photoGen || st.screen != Screen.PHONE_UPLOAD) { withContext(Dispatchers.IO) { srv?.stop() }; return@launch }   // user already left
      server = srv
      st.upload = when {
        srv == null -> UploadUi(null, "", error = "Couldn't start sharing on this TV (ports 8765-8775 busy).")
        ip == null -> { srv.stop(); server = null; UploadUi(null, "", error = "The TV isn't connected to a network.") }
        else -> UploadUi("http://$ip:${srv.listeningPort}/${srv.pin}", srv.pin)
      }
    }
  }

  private var curBatch: String? = null
  private var refreshJob: Job? = null
  private var refreshAgain = false
  /** Coalesces list refreshes while a burst of photos arrives. */
  private fun refreshMine() {
    refreshAgain = true   // a photo that lands while the list is being read needs another look
    if (refreshJob?.isActive == true) return
    refreshJob = lifecycleScope.launch {
      while (refreshAgain) { delay(400); refreshAgain = false; st.myPhotos = withContext(Dispatchers.IO) { MyPhotos.list(this@MainActivity) } }
    }
  }

  private var linger: Job? = null
  /**
   * Leaving "Add photos" mid-batch: keep accepting that batch (same PIN, same LAN rules) until it has been idle for
   * 12 s, with a small "Receiving photos" pill on the home screen. Never while the launcher is in the background.
   */
  override fun stopPhotoServer() {
    val srv = server
    if (srv != null && (srv.active.get() > 0 || System.currentTimeMillis() - srv.lastActivity < 8_000) && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
      st.upload = st.upload?.copy(background = true)
      linger?.cancel()
      linger = lifecycleScope.launch {
        while (srv.active.get() > 0 || System.currentTimeMillis() - srv.lastActivity < 12_000) delay(1000)
        if (server === srv && st.screen != Screen.PHONE_UPLOAD) stopPhotoServerNow()
      }
      return
    }
    stopPhotoServerNow()
  }

  private fun stopPhotoServerNow() {
    linger?.cancel(); photoGen++; photoStarting = false
    server?.stop(); server = null; st.upload = null
  }

  override fun deletePhoto(p: Photo) = removePhotos(p)
  override fun deleteAllPhotos() = removePhotos(null)

  private fun removePhotos(photo: Photo?) {
    dailyPhoto.invalidate()
    lifecycleScope.launch {
      st.myPhotos = withContext(Dispatchers.IO) {
        (photo?.let { listOf(it) } ?: MyPhotos.list(this@MainActivity)).forEach { MyPhotos.delete(this@MainActivity, it) }
        MyPhotos.list(this@MainActivity)
      }
      dailyPhoto.invalidate()
      dailyPhoto.refresh()
    }
  }

  override fun loadThumb(p: Photo): ImageBitmap? = try {
    val t = MyPhotos.thumbOf(this, p)
    (if (t.exists()) android.graphics.BitmapFactory.decodeFile(t.path) else Photos.decodeCover(this, p, 320, 200))?.also { it.prepareToDraw() }?.asImageBitmap()
  } catch (_: Throwable) { null }

  override fun photoMeta(p: Photo): PhotoMeta? = PhotoMetaStore.get(this, p)
  override fun loadCover(p: Photo, w: Int, h: Int): android.graphics.Bitmap? = Photos.decodeCover(this, p, w, h)

  override fun onStart() {
    super.onStart()
    if (st.screen == Screen.PHONE_UPLOAD) startPhotoServer()
    if (st.screen == Screen.VERSE_KEY) startKeyServer()
    if (st.screen == Screen.PHONE_SETTINGS) startPhoneServer()
    if (st.screen == Screen.UPDATE) startUpdateServer()
  }

  override fun onStop() {
    stopPhotoServerNow()   // never leave the server running in the background
    closeKeyServer()
    stopPhoneServer()
    // Keep the update server only while the system install prompt is covering us, so the phone sees the result.
    if (st.update?.phase != UpdatePhase.CONFIRM && st.update?.phase != UpdatePhase.INSTALLING) stopUpdateServer()
    super.onStop()
  }

  // ------------------------------------------------------------ self-update from phone

  private val updateServer by lazy { UpdateServer(this, hooks) { change -> setUpdate(change) } }
  @Volatile private var updSnap = UpdateUi()

  private fun setUpdate(f: (UpdateUi) -> UpdateUi) {
    val run = { val n = f(st.update ?: updSnap); st.update = n; updSnap = n }
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) run() else runOnUiThread(run)
  }

  private val hooks = object : UpdateHooks {
    override fun onProgress(read: Long, total: Long) =
      setUpdate { it.copy(phase = UpdatePhase.RECEIVING, message = "Receiving update… ${read * 100 / total}%", progress = read / total.toFloat()) }

    override fun onApk(file: java.io.File): Pair<Boolean, String> {
      val why = verifyAndStage(file) { meta, cur -> Updater.check(meta, cur) }
      return if (why != null) false to why
      else true to "Version ${updSnap.pending?.versionName ?: ""} checks out (same app, same key, newer). Look at the TV to confirm the install."
    }

    override fun statusJson(): String {
      val u = updSnap
      return "{\"phase\":\"${u.phase}\",\"message\":${PhotoServer.q(u.message)},\"progress\":${u.progress ?: "null"}}"
    }
  }

  /**
   * Shared by the phone/QR path and the GitHub path: inspect the APK, run [rules] (null = OK), then stage it as the
   * pending update and hand it to PackageInstaller (or wait for the "install unknown apps" permission). Blocking; IO thread.
   */
  private fun verifyAndStage(file: java.io.File, rules: (ApkMeta?, ApkMeta) -> String?): String? {
    setUpdate { it.copy(phase = UpdatePhase.VERIFYING, message = "Checking the file…", progress = null) }
    val meta = Updater.inspect(this, file)
    val cur = Updater.installed(this)
    rules(meta, cur)?.let { why ->
      file.delete(); setUpdate { it.copy(phase = UpdatePhase.ERROR, message = why, progress = null, pending = null) }
      return why
    }
    val dest = Updater.pendingFile(this); dest.delete()
    if (!file.renameTo(dest)) { file.copyTo(dest, true); file.delete() }
    val v = meta!!.versionName ?: meta.versionCode.toString()
    updSnap = updSnap.copy(pending = meta)
    runOnUiThread {
      if (Updater.canInstall(this)) { setUpdate { it.copy(pending = meta) }; installPending() }
      else setUpdate { it.copy(phase = UpdatePhase.NEEDS_PERMISSION, pending = meta,
        message = "Version $v is ready. Allow installs for TV Launcher on the TV, then press Install.") }
    }
    return null
  }

  // ------------------------------------------------------------ weather location (ZIP entered on the TV)

  private val weather by lazy { WeatherController(this, st) }
  override fun setZip(zip: String) = weather.submit(zip)
  override fun cancelZip() = weather.cancel()

  // ------------------------------------------------------------ verse of the day (API.Bible)

  private var verseJob: Job? = null
  private var fumsSession = java.util.UUID.randomUUID().toString()
  private val fumsSent = java.util.Collections.synchronizedSet(HashSet<String>())

  /** One sync pass (purge + fetch what's missing). Errors keep whatever is cached and show on the card only if today is missing. */
  override fun netChanged() { syncVerse() }
  internal fun syncVerse(): Job? {
    if (!st.online(Net.Service.VERSE)) return null
    if (verseJob?.isActive == true) return verseJob
    val store = Prefs(this).verse
    val cred = store.cred ?: return null
    if (st.verse == null) st.verseStatus = null   // "Getting today's verse…" while the first pass runs
    verseJob = lifecycleScope.launch {
      val err = withContext(Dispatchers.IO) { VerseSync.run(store, cred, java.time.LocalDate.now()) { isActive && store.cred == cred && st.online(Net.Service.VERSE) } }
      if (!st.online(Net.Service.VERSE)) return@launch
      st.verseStatus = err
      st.verse = withContext(Dispatchers.IO) { store.get(java.time.LocalDate.now()) }
    }
    return verseJob
  }

  override fun reportFums(token: String) {
    if (!fumsSent.add(token)) return
    val dId = Prefs(this).verse.deviceId; val sId = fumsSession
    lifecycleScope.launch(Dispatchers.IO) { if (!VerseApi.reportFums(token, dId, sId)) fumsSent.remove(token) }
  }

  override fun removeVerseKey() {
    verseJob?.cancel()
    Prefs(this).verse.clearAll()
    VerseSeed.turnOff(Prefs(this).sp)
    st.verseKey = false; st.verse = null; st.verseStatus = null
  }

  private var keyServer: PhotoServer? = null
  private var keyStarting = false
  private var keyGen = 0

  private fun setKeyUi(f: (KeyUi) -> KeyUi) {
    val run = { st.keyUi = f(st.keyUi ?: KeyUi()) }
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) run() else runOnUiThread(run)
  }

  internal val keyHooks = object : KeyHooks {
    /** Server thread. Validates once against API.Bible (finds the NIV id), then stores key + id privately. Never logs the key. */
    override fun onKey(key: String): Pair<Boolean, String> {
      setKeyUi { it.copy(phase = KeyPhase.CHECKING, message = "Checking the key with API.Bible…") }
      return when (val r = VerseApi.validate(key)) {
        is KeyCheck.Valid -> {
          val store = Prefs(this@MainActivity).verse
          val old = store.cred
          store.cred = VerseCred(key, r.bibleId, r.abbr)
          if (old != null && old.bibleId != r.bibleId) store.clearVerses()
          val msg = "Saved. ${r.name} (${r.abbr}) found; today's verse is on its way."
          runOnUiThread {
            st.verseKey = true; st.verseAbbr = r.abbr; st.verseStatus = null
            setKeyUi { it.copy(phase = KeyPhase.SAVED, message = msg) }
            verseJob?.cancel(); syncVerse()
          }
          true to msg
        }
        is KeyCheck.Invalid -> { setKeyUi { it.copy(phase = KeyPhase.ERROR, message = r.reason) }; false to r.reason }
      }
    }
  }

  override fun startKeyServer() {
    if (keyServer != null || keyStarting) return
    keyStarting = true
    val gen = keyGen
    lifecycleScope.launch(kotlinx.coroutines.NonCancellable) {
      val (srv, ip) = withContext(Dispatchers.IO) { PhotoServer.startKey(this@MainActivity, keyHooks) to PhotoServer.lanAddress() }
      if (gen == keyGen) keyStarting = false   // else stopKeyServer already reset it (and a new start may be running)
      if (gen != keyGen || st.screen != Screen.VERSE_KEY) { withContext(Dispatchers.IO) { srv?.stop() }; return@launch }
      keyServer = srv
      setKeyUi {
        when {
          srv == null -> it.copy(url = null, serverError = "Couldn't start sharing on this TV (ports 8765-8775 busy).")
          ip == null -> { srv.stop(); keyServer = null; it.copy(url = null, serverError = "The TV isn't connected to a network.") }
          else -> it.copy(url = "http://$ip:${srv.listeningPort}/${srv.pin}", qr = "http://$ip:${srv.listeningPort}/${srv.pin}#${srv.sealCode}", pin = srv.pin, serverError = null)
        }
      }
    }
  }

  // ------------------------------------------------------------ set up from phone: edit, back up, restore

  private var phoneServer: PhotoServer? = null
  private var phoneStarting = false
  private var phoneGen = 0

  /** Runs [block] on the main thread and waits for it (the caller is a server thread). */
  private fun <R> onMain(block: () -> R): R {
    val task = java.util.concurrent.FutureTask(block)
    runOnUiThread(task)
    return task.get(10, java.util.concurrent.TimeUnit.SECONDS)
  }

  private val phoneHooks = object : PhoneHooks {
    override fun state() = onMain { PhoneEdit.state(st) }.put("diag", LauncherHealth.report(this@MainActivity, st)).toString()
    override fun save(o: org.json.JSONObject): String? {
      // A new calendar link is tried once before anything is saved. This is a server thread, so it may wait.
      val raw = o.optString("calendar").trim(); var link: String? = null; var events = emptyList<CalEvent>()
      if (raw.isNotEmpty()) {
        link = CalendarFeed.clean(raw) ?: return "That calendar link isn't valid. It should start with https:// or webcal://."
        val have = if (o.optBoolean("calendarClear")) emptyList() else calendar.links
        if (link in have) return "That calendar is already on the TV."
        if (have.size >= CalendarStore.MAX_LINKS) return "The TV holds ${CalendarStore.MAX_LINKS} calendars. Remove them first."
        events = try { CalendarFeed.fetch(link) } catch (e: CalendarFeed.Bad) { return e.message }
      }
      return onMain {
        val wall = st.wallpaperChoice
        PhoneEdit.save(st, o)?.let { return@onMain it }
        if (st.wallpaperChoice != wall) wallpaperChanged()
        if (o.optBoolean("calendarClear")) calendar.clear()
        if (link != null) {
          calendar.add(link, events)
          // A new calendar with no card would look like nothing happened.
          if ((st.cards[HomeCard.CALENDAR] ?: CardSlot.OFF) == CardSlot.OFF) st.changeCards(LinkedHashMap(st.cards).apply {
            put(HomeCard.CALENDAR, if (Look.inSlot(st.cards, CardSlot.LEFT).size <= Look.inSlot(st.cards, CardSlot.RIGHT).size) CardSlot.LEFT else CardSlot.RIGHT) })
        }
        st.calendar = calendar.events()
        null
      }
    }
    override fun restoreSettings(o: org.json.JSONObject): String? {
      Backup.apply(Prefs(this@MainActivity).sp, o)?.let { return it }
      onMain { st.reload(); wallpaperChanged() }
      return null
    }
    override fun onProgress(message: String, done: Boolean) = runOnUiThread {
      st.phoneUi = st.phoneUi?.copy(message = message, ok = done)
      if (done || message.contains("photo")) refreshMine()
    }
  }

  override fun startPhoneServer() {
    if (phoneServer != null || phoneStarting) return
    phoneStarting = true
    val gen = phoneGen
    lifecycleScope.launch(kotlinx.coroutines.NonCancellable) {
      val (srv, ip) = withContext(Dispatchers.IO) { PhotoServer.startPhone(this@MainActivity, phoneHooks) to PhotoServer.lanAddress() }
      if (gen == phoneGen) phoneStarting = false
      if (gen != phoneGen || st.screen != Screen.PHONE_SETTINGS) { withContext(Dispatchers.IO) { srv?.stop() }; return@launch }
      st.phoneUi = when {
        srv == null -> PhoneUi(error = "Couldn't start sharing on this TV (ports 8765-8775 busy).")
        ip == null -> { srv.stop(); PhoneUi(error = "The TV isn't connected to a network.") }
        else -> { phoneServer = srv; PhoneUi("http://$ip:${srv.listeningPort}/${srv.pin}", srv.pin, qr = "http://$ip:${srv.listeningPort}/${srv.pin}#${srv.sealCode}") }
      }
    }
  }

  override fun stopPhoneServer() { phoneGen++; phoneStarting = false; phoneServer?.stop(); phoneServer = null; st.phoneUi = null }

  override fun sleepTimer() = say(SleepTimer.cycle())
  override fun startSleep(minutes: Int) = say(SleepTimer.start(minutes))
  private fun say(text: String) {
    feedback?.cancel()
    feedback = Toast.makeText(this, text, Toast.LENGTH_LONG).also { it.show() }
  }

  /** Night mode's optional question, once a night and only over an idle Home, never over something being used. */
  private fun offerSleep() {
    val now = java.time.LocalDateTime.now()
    if (!st.night.offerSleep || !st.night.active(now) || !SleepTimer.available || SleepTimer.deadline != 0L) return
    if (st.ambient || st.screen != Screen.HOME || st.allApps || st.menuFor != null || st.inputsOpen || st.dockEdit != null || st.moving != null || st.kidsPrompt || st.kidsMore) return
    if (SystemClock.uptimeMillis() - lastInput < 4_000L) return
    val sp = Prefs(this).sp; val night = st.night.night(now).toEpochDay()
    if (sp.getLong("nightOffered", 0L) == night) return
    sp.edit().putLong("nightOffered", night).apply()
    st.sleepOffer = true
  }

  private fun closeKeyServer() { keyGen++; keyStarting = false; keyServer?.stop(); keyServer = null }

  override fun stopKeyServer() {
    closeKeyServer()
    st.keyUi = null
  }

  // ------------------------------------------------------------ self-update from GitHub Releases

  private var ghJob: Job? = null
  private fun installedVc() = runCatching { Updater.installed(this).versionCode }.getOrDefault(Long.MAX_VALUE)

  /** Background check (see onCreate): quiet, at most once a day; only ever shows the "update available" badge. */
  private suspend fun quietGitHubCheck() {
    if (!st.online(Net.Service.UPDATES)) return
    val prefs = Prefs(this)
    if (st.gh.phase in setOf(GhPhase.AVAILABLE, GhPhase.CHECKING, GhPhase.DOWNLOADING)) return
    if (System.currentTimeMillis() - prefs.ghLastCheck in 0 until 24 * 60 * 60_000L) return   // a check from "the future" means the clock was wrong
    val vc = installedVc()
    val r = withContext(Dispatchers.IO) { GitHubReleases.fetchLatest(Updater.GH_REPO, Updater.GH_ASSET_PREFIX, vc) }
    // An available update isn't recorded, so a restart re-checks once and the badge comes back.
    if (r !is GhCheck.Available) prefs.ghLastCheck = System.currentTimeMillis()
    if (st.gh.phase == GhPhase.CHECKING || st.gh.phase == GhPhase.DOWNLOADING) return   // a manual check won the race
    if (r !is GhCheck.Failed) st.gh = GhUi.of(r)   // errors stay silent in the background
  }

  override fun checkGitHub() {
    if (st.gh.phase == GhPhase.CHECKING || st.gh.phase == GhPhase.DOWNLOADING) return
    st.gh = GhUi(GhPhase.CHECKING, "Checking GitHub for updates…", st.gh.release)
    ghJob = lifecycleScope.launch {
      val vc = installedVc()
      val r = withContext(Dispatchers.IO) { GitHubReleases.fetchLatest(Updater.GH_REPO, Updater.GH_ASSET_PREFIX, vc) }
      if (r !is GhCheck.Available) Prefs(this@MainActivity).ghLastCheck = System.currentTimeMillis()
      st.gh = GhUi.of(r)
    }
  }

  override fun installFromGitHub() {
    val rel = st.gh.release?.takeIf { st.gh.phase == GhPhase.AVAILABLE } ?: return checkGitHub()
    st.gh = GhUi(GhPhase.DOWNLOADING, "Downloading version ${rel.versionName}…", rel)
    setUpdate { it.copy(phase = UpdatePhase.RECEIVING, message = "Downloading ${rel.versionName} from GitHub…", progress = 0f, pending = null) }
    ghJob = lifecycleScope.launch {
      val f = Updater.downloadFile(this@MainActivity)
      val why = withContext(Dispatchers.IO) {
        try {
          GitHubReleases.download(rel, f) { read, total ->
            if (total > 0) setUpdate { it.copy(phase = UpdatePhase.RECEIVING, message = "Downloading ${rel.versionName}… ${read * 100 / total}%", progress = read / total.toFloat()) }
          }
          verifyAndStage(f) { meta, cur -> Updater.checkGitHub(meta, cur, rel) }
        } catch (e: java.io.IOException) {
          f.delete(); (e.message ?: "Download failed.").also { m -> setUpdate { it.copy(phase = UpdatePhase.ERROR, message = m, progress = null) } }
        }
      }
      st.gh = if (why == null) GhUi(GhPhase.AVAILABLE, "Version ${rel.versionName} downloaded and verified.", rel) else GhUi(GhPhase.ERROR, why, rel)
    }
  }

  override fun startUpdateServer() {
    st.canInstall = Updater.canInstall(this)
    updateServer.start()
  }

  override fun stopUpdateServer() {
    updateServer.stop()
    if (st.screen != Screen.UPDATE) { st.update = null; updSnap = UpdateUi() }
    else setUpdate { it.copy(url = null, pin = "", serverError = null) }
  }

  override fun openInstallPermission() {
    for (i in Updater.permissionIntents(this)) if (start(i)) return
    Toast.makeText(this, "Open Settings → Apps → Security & restrictions → Unknown sources, and allow TV Launcher", Toast.LENGTH_LONG).show()
  }

  override fun installPending() {
    val f = Updater.pendingFile(this)
    if (!f.exists()) { setUpdate { it.copy(phase = UpdatePhase.ERROR, message = "No update file is waiting. Send the .apk again.", pending = null) }; return }
    if (!Updater.canInstall(this)) { setUpdate { it.copy(phase = UpdatePhase.NEEDS_PERMISSION, message = "Allow installs for TV Launcher first, then press Install.") }; return }
    setUpdate { it.copy(phase = UpdatePhase.INSTALLING, message = "Preparing the install…", progress = null) }
    lifecycleScope.launch {
      val err = try { Updater.install(this@MainActivity, f); null } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("TvLauncher", "install failed", e); e.message ?: e.javaClass.simpleName }
      if (err != null) setUpdate { it.copy(phase = UpdatePhase.ERROR, message = "Couldn't start the install: $err") }
    }
  }

  private fun onInstallStatus(intent: Intent) {
    val status = intent.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, -999)
    val msg = intent.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE)
    when (status) {
      android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        @Suppress("DEPRECATION") val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { Updater.confirmIntent(it, packageName) }
        setUpdate { it.copy(phase = UpdatePhase.CONFIRM, message = "Confirm the update on the TV: choose Update / Install.") }
        if (confirm == null || !start(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) setUpdate { it.copy(phase = UpdatePhase.ERROR, message = "The TV didn't show the install prompt.") }
      }
      android.content.pm.PackageInstaller.STATUS_SUCCESS -> { Updater.pendingFile(this).delete(); st.gh = GhUi(); setUpdate { it.copy(phase = UpdatePhase.DONE, message = "Updated! The launcher restarts on the new version.", pending = null) } }
      android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED -> setUpdate { it.copy(phase = UpdatePhase.ERROR, message = "Install was cancelled on the TV. Press Install to try again.") }
      android.content.pm.PackageInstaller.STATUS_FAILURE_STORAGE -> setUpdate { it.copy(phase = UpdatePhase.ERROR, message = "Not enough storage on the TV for the update.") }
      android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT, android.content.pm.PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
        setUpdate { it.copy(phase = UpdatePhase.ERROR, message = "The TV refused the update (${msg ?: "conflict"}).") }
      else -> setUpdate { it.copy(phase = UpdatePhase.ERROR, message = "Install failed: ${msg ?: "status $status"}") }
    }
  }

  private var wallJob: Job? = null
  private var lastWallDay = -1L
  override fun wallpaperChanged() {
    wallJob?.cancel()
    wallJob = lifecycleScope.launch {
      val wp = st.wallpapers; if (wp.isEmpty()) return@launch
      lastWallDay = java.time.LocalDate.now().toEpochDay()
      val pick = if (st.wallpaperChoice in wp.indices) wp[st.wallpaperChoice] else wp[(lastWallDay % wp.size).toInt()]
      // Decode at screen size + blur entirely off the main thread; HomeV2 crossfades when these change.
      val key = pick.asset?.let { "${BuildConfig.VERSION_CODE}:$it" }
      val cached = st.backdrop?.takeIf { key != null && key == backdropKey }
      val full = withContext(Dispatchers.Default) { Photos.decode(this@MainActivity, pick, 1920) } ?: return@launch
      if (cached == null) {
        val blur = withContext(Dispatchers.Default) { Photos.frosted(full).also { it.prepareToDraw() } }
        st.backdrop = blur.asImageBitmap()
        backdropKey = key
        st.wallpaper = full.asImageBitmap()
        withContext(Dispatchers.IO) { DockCache.storeBackdrop(this@MainActivity, blur, key) }
      } else st.wallpaper = full.asImageBitmap()
    }
  }


  private fun start(i: Intent): Boolean = try { startActivity(i); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
}
