package dev.sargunv.handheld.ui.places

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.sargunv.handheld.data.romm.SyncStatus
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.input.Hint

internal val SyncStatus.label: String
  get() =
    when (this) {
      SyncStatus.NotStarted -> "Not synced"
      SyncStatus.FirstSync,
      SyncStatus.Syncing -> "Syncing"
      SyncStatus.Synced -> "Synced"
      SyncStatus.Failed -> "Offline"
      SyncStatus.Unauthorized -> "Sign-in refused"
    }

/**
 * The sync's state as the hints' plate shows it, or null when there's nothing to say: before the
 * first sync starts, and once synced.
 */
internal val SyncStatus.shownStatus: String?
  get() = takeIf { it != SyncStatus.NotStarted && it != SyncStatus.Synced }?.label

/**
 * The button [hints] with the sync's state at the plate's start. Status shows once, so every page
 * that shows it does so through these hints and nowhere else.
 */
@Composable
fun SyncHintBar(state: AppState, hints: List<Hint>, modifier: Modifier = Modifier) {
  HintBar(
    hints,
    modifier,
    status = state.data.romm.sync.collectAsState().value.shownStatus,
    statusModifier = Modifier.testTag("sync:status"),
  )
}
