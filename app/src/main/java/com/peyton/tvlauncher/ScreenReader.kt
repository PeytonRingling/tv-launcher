package com.peyton.tvlauncher

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

/**
 * True while a screen reader (TalkBack) is on. Labels are only added then: the launcher's own button service also counts as
 * "accessibility on", and extra semantics would be processed on every change for nobody.
 */
val LocalScreenReader = staticCompositionLocalOf { false }

fun screenReaderOn(ctx: Context): Boolean = runCatching {
  ctx.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isNotEmpty()
}.getOrDefault(false)

/** One button to a screen reader: [label], or the texts inside when it is null. */
internal fun Modifier.button(label: String?, onClick: () -> Unit, onLong: (() -> Unit)?) = semantics(mergeDescendants = true) {
  role = Role.Button
  label?.let { contentDescription = it }
  onClick { onClick(); true }
  if (onLong != null) onLongClick("Options") { onLong(); true }
}

/** Text read for something that draws its own selection; [live] reads it again whenever it changes. */
fun Modifier.spoken(text: String, live: Boolean = false, onClick: (() -> Unit)? = null): Modifier = composed {
  if (!LocalScreenReader.current) this else semantics {
    contentDescription = text
    if (live) liveRegion = LiveRegionMode.Polite
    if (onClick != null) onClick { onClick(); true }
  }
}
