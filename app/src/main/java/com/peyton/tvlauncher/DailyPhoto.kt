package com.peyton.tvlauncher

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.asImageBitmap
import java.time.LocalDate

internal class DailyPhoto(private val activity: MainActivity, private val st: LauncherState) {
  private var job: Job? = null

  fun invalidate() {
    job?.cancel()
    st.photoOfDay = null
  }

  private var podDay = -1L
  fun refresh() {
    val day = LocalDate.now().toEpochDay()
    if (day == podDay && st.photoOfDay != null) return
    job?.cancel()
    job = activity.lifecycleScope.launch {
      val img = withContext(Dispatchers.IO) {
        val mine = MyPhotos.list(activity).filter { PhotoMetaStore.get(activity, it)?.flag == null }
        val pool = mine.ifEmpty { Photos.builtins(activity) }
        if (pool.isEmpty()) null else pool[(day % pool.size).toInt()].let { p ->
          if (p.file != null) MyPhotos.thumbOf(activity, p).takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path) }
            ?: Photos.decodeCover(activity, p, 480, 300)
          else Photos.decodeCover(activity, p, 480, 300)
        }?.also { it.prepareToDraw() }?.asImageBitmap()
      }
      if (img != null) { st.photoOfDay = img; podDay = day }
    }
  }
}
