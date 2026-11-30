package dev.sargunv.handheld.ui.design

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Whether animations are removed: Android's "Remove animations" accessibility setting, and the
 * developer option, set the animator duration scale to zero.
 */
@Composable
internal actual fun systemReducesMotion(): Boolean {
  val resolver = LocalContext.current.contentResolver
  return remember(resolver) {
    Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
  }
}
