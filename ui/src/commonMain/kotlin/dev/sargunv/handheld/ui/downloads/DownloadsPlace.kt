package dev.sargunv.handheld.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.downloads.ActiveDownload
import dev.sargunv.handheld.data.downloads.Download
import dev.sargunv.handheld.data.downloads.DownloadManager
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.downloads.StorageSettings
import dev.sargunv.handheld.data.downloads.StorageSpace
import dev.sargunv.handheld.data.downloads.formatSize
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.design.CoverArt
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.GameRow
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.focus.FocusLazyColumn
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.labelled
import dev.sargunv.handheld.ui.library.progress
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Focused
import dev.sargunv.handheld.ui.places.GameDescription
import dev.sargunv.handheld.ui.places.SyncHintBar
import dev.sargunv.handheld.ui.places.describes
import dev.sargunv.handheld.ui.places.rememberGameDescription
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/**
 * Downloads: the queue, in the order it downloads, each game with its cover, platform and progress.
 * Confirm opens a game with [onOpen], and its menu retries a failed download, or cancels one that
 * can still stop.
 */
@Composable
internal fun DownloadsPlace(state: AppState, onOpen: (Download) -> Unit) {
  val downloads = state.data.downloads
  val queue by downloads.queue.collectAsState()
  val active by downloads.active.collectAsState()
  val platforms by
    remember(state.data.library) { state.data.library.platforms() }.collectAsState(emptyList())
  var focusedId by remember { mutableStateOf<Long?>(null) }
  var menuFor by remember { mutableStateOf<Long?>(null) }
  val focused = queue.find { it.romId == focusedId }
  val focusedHasMenu = focused != null && focused.menu(active).isNotEmpty()

  FocusScope(
    Modifier.fillMaxSize().onAction { action ->
      if (action == Action.Menu && focused != null && focusedHasMenu) {
        menuFor = focused.romId
        true
      } else {
        false
      }
    },
  ) {
    Column(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxWidth().weight(1f)) {
        if (queue.isEmpty()) {
          EmptyState("Queue empty", detail = "Games download from their page")
        } else {
          val metrics = Design.metrics
          FocusLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
              PaddingValues(
                start = metrics.listMargin,
                end = metrics.listMargin,
                top = Space.s,
                bottom = Space.xl,
              ),
            verticalArrangement = Arrangement.spacedBy(Space.xs),
          ) {
            items(queue, key = { it.romId }) { download ->
              DownloadRow(
                state,
                download,
                active,
                platforms,
                Modifier.onFocusChanged { if (it.isFocused) focusedId = download.romId },
                onOpen = { onOpen(download) },
              )
            }
          }
        }
      }
      SyncHintBar(
        state,
        buildList {
          if (focused != null) add(Hint(Action.Confirm, "Open"))
          if (focusedHasMenu) add(Hint(Action.Menu, "Menu"))
          add(Hint(Action.Back, "Home"))
        },
      )
    }
    val menuDownload = queue.find { it.romId == menuFor }
    val choices = menuDownload?.menu(active).orEmpty()
    LaunchedEffect(choices.isEmpty()) { if (choices.isEmpty()) menuFor = null }
    if (menuDownload != null && choices.isNotEmpty()) {
      val close = { menuFor = null }
      Dialog(close, title = menuDownload.title) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
          for (choice in choices) {
            ListRow(
              "menu:${choice.key}",
              choice.label,
              onConfirm = {
                when (choice) {
                  DownloadChoice.Retry -> downloads.retry(menuDownload.romId)
                  DownloadChoice.Cancel -> downloads.cancel(menuDownload.romId)
                }
                close()
              },
            )
          }
        }
      }
    }
  }
}

/** What a download's menu offers. */
private enum class DownloadChoice(val key: String, val label: String) {
  Retry("retry", "Retry"),
  Cancel("cancel", "Cancel download"),
}

/**
 * The choices of this download's menu, with [active] the running download: retry once it's failed,
 * and cancel until its game is moving into place, when it can no longer stop.
 */
private fun Download.menu(active: ActiveDownload?): List<DownloadChoice> = buildList {
  if (failed) add(DownloadChoice.Retry)
  if (!(active?.romId == romId && active.installing)) add(DownloadChoice.Cancel)
}

@Composable
private fun DownloadRow(
  state: AppState,
  download: Download,
  active: ActiveDownload?,
  platforms: List<Platform>,
  modifier: Modifier,
  onOpen: () -> Unit,
) {
  val rom by rememberRom(state, download.romId)
  val platform = platforms.find { it.id == rom?.platformId }
  val platformName = platform?.name ?: download.platformFolder
  val status = download.status(active)
  val installing = active?.romId == download.romId && active.installing
  val shown = rom
  GameRow(
    "download:${download.romId}",
    CoverArt(
      download.title,
      platform?.slug ?: PlatformSlug(download.platformFolder),
      platformName,
      shown?.coverSmallUrl,
    ),
    facts = "$platformName, ${sizeText(download, status)}",
    modifier = if (shown != null) modifier.describes(state, Focused.OnGame(shown)) else modifier,
    status = if (installing) "Installing" else statusText(status),
    failed = status is RomStatus.Failed,
    showsProgress = status is RomStatus.Downloading,
    progress = if (installing) 1f else (status as? RomStatus.Downloading)?.progress,
    onConfirm = onOpen,
  )
}

/** The game of the library with RomM id [romId], once it's read from the cache. */
@Composable
private fun rememberRom(state: AppState, romId: Long): State<Rom?> =
  produceState<Rom?>(null, state.data.library, romId) { value = state.data.library.rom(romId) }

/** How much of the game there is to download, and how much has come when it's under way. */
private fun sizeText(download: Download, status: RomStatus): String =
  when (status) {
    is RomStatus.Downloading -> {
      val (bytes, total) = status
      "${formatSize(bytes)} of ${formatSize(total)}"
    }
    else -> formatSize(download.sizeBytes)
  }

/** Where the download stands, at the end of its row. */
private fun statusText(status: RomStatus): String =
  when (status) {
    is RomStatus.Downloading -> status.progress?.let { "${(it * 100).toInt()}%" } ?: "Starting"
    is RomStatus.Failed -> downloadFailedLabel(status.error)
    else -> "Queued"
  }

internal fun downloadFailedLabel(error: String?): String = labelled("Download failed", error)

/**
 * The room each storage target has left, read again every few seconds while [active], since
 * downloads and other apps change it.
 */
@Composable
internal fun rememberStorageSpaces(
  downloads: DownloadManager,
  active: Boolean,
): State<List<StorageSpace>> =
  produceState(emptyList(), downloads, active) {
    while (active) {
      value = downloads.storageSpace()
      delay(5.seconds)
    }
  }

/**
 * The lower screen on Downloads: the focused download's game, and the storage it's going to with
 * that storage's free space. With nothing focused, each storage's free space.
 */
@Composable
internal fun DownloadsSecondary(state: AppState) {
  val downloads = state.data.downloads
  val queue by downloads.queue.collectAsState()
  val settings by state.data.settings.settings.collectAsState()
  val spaces by rememberStorageSpaces(downloads, active = true)
  val game = (state.focused as? Focused.OnGame)?.game as? Rom
  val download = game?.let { queue.find { download -> download.romId == it.id } }
  if (game != null && download != null) {
    GameDescription(state, rememberGameDescription(state, game)) {
      destination(download, spaces, settings.storage)?.let { space ->
        Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
          Text("Going to", role = TextRole.Small, quiet = true)
          StorageLine(space)
        }
      }
    }
  } else {
    LowerPage {
      Text("Storage", Modifier.semantics { heading() }, role = TextRole.Display)
      for (space in spaces) StorageLine(space)
    }
  }
}

/** A storage target's name and its free space. */
@Composable
private fun StorageLine(space: StorageSpace) {
  Column(
    Modifier.semantics(mergeDescendants = true) {},
    verticalArrangement = Arrangement.spacedBy(Space.xxs),
  ) {
    Text(space.target.label, role = TextRole.Item)
    Text("${formatSize(space.freeBytes)} free", role = TextRole.Body, quiet = true)
  }
}

/**
 * The storage [download] goes to: the one it picked when it started, or else the first of [spaces]
 * that [storage] lets downloads go to and that has room for it, as the queue will pick.
 */
private fun destination(
  download: Download,
  spaces: List<StorageSpace>,
  storage: StorageSettings,
): StorageSpace? {
  download.storageRoot?.let { root ->
    return spaces.find { it.target.root == root }
  }
  val on =
    storage.enabled(spaces.map { it.target }).mapNotNull { target ->
      spaces.find { it.target.id == target.id }
    }
  return on.firstOrNull { it.freeBytes >= download.sizeBytes } ?: on.firstOrNull()
}
