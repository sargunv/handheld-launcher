package dev.sargunv.handheld.ui.places

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.sargunv.handheld.data.romm.SyncStatus
import dev.sargunv.handheld.ui.design.PageHeader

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

/** What a list with nothing in it says: [synced] once synced, otherwise [label]. */
internal fun SyncStatus.emptyLabel(synced: String): String =
  when (this) {
    // The first sync starts as soon as the app opens.
    SyncStatus.NotStarted -> SyncStatus.Syncing.label
    SyncStatus.Synced -> synced
    else -> label
  }

/**
 * The sync's state as a page header's status, or null when there's nothing to say: before the first
 * sync starts, and once synced.
 */
internal val SyncStatus.headerStatus: String?
  get() = takeIf { it != SyncStatus.NotStarted && it != SyncStatus.Synced }?.label

/** The sync with the server, as a page header shows it; see [SyncStatus.headerStatus]. */
@Composable
fun syncStatus(state: AppState): String? = state.data.romm.sync.collectAsState().value.headerStatus

/**
 * A page's header with the sync's state as its status. Status shows once, so every page that shows
 * it does so through this header and nowhere else.
 */
@Composable
fun SyncPageHeader(
  title: String,
  state: AppState,
  modifier: Modifier = Modifier,
  titleModifier: Modifier = Modifier,
) {
  PageHeader(
    title,
    modifier,
    status = syncStatus(state),
    titleModifier = titleModifier,
    statusModifier = Modifier.testTag("sync:status"),
  )
}
