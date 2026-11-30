package dev.sargunv.handheld.ui.places

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.sargunv.handheld.data.romm.SyncStatus
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.saves.ago
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.delay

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
 * The sync's state as the hints' plate shows it, as of [now]: once synced, how long ago the sync
 * that finished at [lastSynced] did, such as "Synced 2 minutes ago". Null before the first sync
 * starts.
 */
internal fun shownStatus(sync: SyncStatus, lastSynced: Instant?, now: Instant): String? =
  when (sync) {
    SyncStatus.NotStarted -> null
    SyncStatus.Synced -> lastSynced?.let { "Synced ${ago(it, now)}" } ?: sync.label
    else -> sync.label
  }

/**
 * The time by [clock], read again every [step] and whenever [since] changes, for a label that says
 * how long ago [since] was.
 */
@Composable
internal fun rememberNow(clock: Clock, since: Instant?, step: Duration = 1.minutes): Instant {
  val now by
    produceState(clock.now(), clock, since) {
      value = clock.now()
      while (true) {
        delay(step)
        value = clock.now()
      }
    }
  return now
}

/**
 * The button [hints] with the sync's state at the plate's start, after the page's [facts], such as
 * how many games it holds. Status shows once, so every page that shows it does so through these
 * hints and nowhere else.
 */
@Composable
fun SyncHintBar(
  state: AppState,
  hints: List<Hint>,
  modifier: Modifier = Modifier,
  facts: String? = null,
) {
  val romm = state.data.romm
  val sync by romm.sync.collectAsState()
  val lastSynced by romm.lastSynced.collectAsState()
  val now = rememberNow(state.data.clock, lastSynced)
  HintBar(
    hints,
    modifier,
    facts = facts,
    status = shownStatus(sync, lastSynced, now),
    statusModifier = Modifier.testTag("sync:status"),
  )
}
