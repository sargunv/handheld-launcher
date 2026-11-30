package dev.sargunv.handheld.launch

import android.app.ActivityOptions
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.exposeTestTags
import dev.sargunv.handheld.giveFocusToFirstDisplay
import dev.sargunv.handheld.handheldApp
import dev.sargunv.handheld.secondaryDisplay
import dev.sargunv.handheld.ui.manual.GameManual
import dev.sargunv.handheld.ui.manual.manualOf
import dev.sargunv.handheld.ui.play.PlayLowerScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A game playing in another app, [game] named [title], as the companion shows it, with the emulator
 * its save syncs under, or null when it doesn't sync.
 */
data class CompanionPlay(val game: GameKey, val title: String, val saveEmulator: String?)

/**
 * The companion on the second display while a game plays in another app, for [Plays.companion]: the
 * black [PlayLowerScreen], which a tap wakes to show the manual and the saves' state. It has no
 * actions: quitting and syncing are the emulator's own menu's and the sync on returning to the
 * launcher. Its own task keeps it apart from the launcher's, so it stays on the second display
 * while the emulator runs on the first. It finishes once the game ends.
 */
class PlayCompanionActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // A focusable window would take the controller from the emulator at the first tap.
    window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    val app = handheldApp
    val companion = app.plays.companion
    lifecycleScope.launch {
      companion.first { it == null }
      finish()
    }
    setContent {
      Box(Modifier.fillMaxSize().exposeTestTags()) {
        companion.collectAsState().value?.let { play ->
          val record by remember(play.game) { app.data.record(play.game) }.collectAsState(null)
          val manual by
            produceState<GameManual?>(null, play.game) { value = app.data.manualOf(play.game) }
          PlayLowerScreen(play.title, record, play.saveEmulator, manual = manual)
        }
      }
    }
  }

  private var topResumed = false

  override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
    super.onTopResumedActivityChanged(isTopResumedActivity)
    // This window can't take the controller, so it goes back to the emulator. After the changes
    // already on their way, such as the emulator starting just after this.
    topResumed = isTopResumedActivity
    if (isTopResumedActivity) window.decorView.post { if (topResumed) giveFocusToFirstDisplay() }
  }

  companion object {
    /**
     * Shows the companion on the second display, when there is one. Call it before starting the
     * emulator, so the emulator's display ends up with the focus.
     */
    fun show(activity: ComponentActivity) {
      val display = activity.secondaryDisplay() ?: return
      try {
        activity.startActivity(
          Intent(activity, PlayCompanionActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
          ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId).toBundle(),
        )
      } catch (e: SecurityException) {
        Logger.withTag("PlayCompanion").w(e) {
          "can't show the companion on display ${display.displayId}"
        }
      }
    }
  }
}
