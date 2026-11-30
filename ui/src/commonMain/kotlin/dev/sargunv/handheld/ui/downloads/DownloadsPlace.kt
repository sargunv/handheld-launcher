package dev.sargunv.handheld.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.downloads.ActiveDownload
import dev.sargunv.handheld.data.downloads.Download
import dev.sargunv.handheld.data.downloads.DownloadManager
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.downloads.StorageSettings
import dev.sargunv.handheld.data.downloads.StorageSpace
import dev.sargunv.handheld.data.downloads.formatSize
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
import dev.sargunv.handheld.ui.labelled
import dev.sargunv.handheld.ui.library.progress
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Description
import dev.sargunv.handheld.ui.places.Focused
import dev.sargunv.handheld.ui.places.GameDescription
import dev.sargunv.handheld.ui.places.SyncHintBar
import dev.sargunv.handheld.ui.places.descriptionOf
import dev.sargunv.handheld.ui.places.rested
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What Downloads' lower screen shows. */
@Immutable
internal sealed interface DownloadsPage {
  /** Each storage's free space, as last read, or null until it's first read. */
  data class Storage(val spaces: List<StorageSpace>?) : DownloadsPage

  /** The focused download's game, and the storage it's going to, when known. */
  data class OfGame(val description: Description.OfGame, val goingTo: StorageSpace?) : DownloadsPage
}

/**
 * Downloads' state holder, in the Places entry's store, as Home's and the Library's are, which both
 * screens read: the queue's games, the focused download, and what the lower screen shows. It's made
 * with the places, so Downloads shows whole the first time it opens.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class DownloadsModel(private val data: HandheldData, scope: CoroutineScope) :
  ViewModel(scope) {
  private val downloads = data.downloads

  /** The library's game of each download in the queue, by ROM id, or null until they're read. */
  val roms: StateFlow<Map<Long, Rom>?> =
    downloads.queue
      .map { queue -> queue.map { it.romId } }
      .distinctUntilChanged()
      .mapLatest { ids -> data.library.roms(ids).associateBy { it.id } }
      .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  private val focusedId = MutableStateFlow<Long?>(null)

  /** The download that last had focus, while it's in the queue. */
  val focused: StateFlow<Download?> =
    combine(focusedId, downloads.queue) { id, queue -> queue.find { it.romId == id } }
      .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  private val spaces = MutableStateFlow<List<StorageSpace>?>(null)

  /** What the lower screen shows: the focused download's game once focus has rested, or storage. */
  val page: StateFlow<DownloadsPage> =
    combine(
        combine(focused, roms) { download, roms -> download?.let { roms?.get(it.romId) } }
          .rested(keyOf = { it?.key })
          .flatMapLatest { data.descriptionOf(it?.let(Focused::OnGame)) },
        focused,
        spaces,
        data.settings.settings,
      ) { description, download, spaces, settings ->
        if (description is Description.OfGame && download != null) {
          DownloadsPage.OfGame(
            description,
            spaces?.let { destination(download, it, settings.storage) },
          )
        } else {
          DownloadsPage.Storage(spaces)
        }
      }
      .stateIn(viewModelScope, SharingStarted.Eagerly, DownloadsPage.Storage(null))

  init {
    viewModelScope.launch { spaces.value = downloads.storageSpace() }
  }

  /** Notes that the download of ROM [romId] has focus. */
  fun focus(romId: Long) {
    focusedId.value = romId
  }

  /**
   * Reads the room each storage target has left every few seconds, since downloads and other apps
   * change it, until cancelled.
   */
  suspend fun followStorage(): Nothing {
    while (true) {
      spaces.value = downloads.storageSpace()
      delay(5.seconds)
    }
  }

  companion object {
    fun factory(state: AppState) = viewModelFactory {
      initializer { DownloadsModel(state.data, state.holderScope()) }
    }
  }
}

/** Downloads' holder, from the current entry's store, the Places entry's. */
@Composable
internal fun downloadsModel(state: AppState): DownloadsModel =
  viewModel(factory = remember(state) { DownloadsModel.factory(state) })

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
  val model = downloadsModel(state)
  val roms by model.roms.collectAsStateWithLifecycle()
  val names by state.data.platformNames.collectAsStateWithLifecycle()
  var menuFor by remember { mutableStateOf<Long?>(null) }
  val focused by model.focused.collectAsStateWithLifecycle()
  val focusedDownload = focused
  val focusedHasMenu = focusedDownload != null && focusedDownload.menu(active).isNotEmpty()

  FocusScope(Modifier.fillMaxSize()) {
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
                top = Space.l,
                bottom = Space.xl,
              ),
            verticalArrangement = Arrangement.spacedBy(Space.xs),
          ) {
            items(queue, key = { it.romId }) { download ->
              DownloadRow(
                download,
                roms?.get(download.romId),
                active,
                names.orEmpty(),
                Modifier.onFocusChanged { if (it.isFocused) model.focus(download.romId) },
                onOpen = { onOpen(download) },
                // Its own, so the menu is this download's however focus came here, as by a press.
                onMenu = { menuFor = download.romId }.takeIf { download.menu(active).isNotEmpty() },
              )
            }
          }
        }
      }
      SyncHintBar(
        state,
        buildList {
          if (focusedDownload != null) add(Hint(Action.Confirm, "Open"))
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
  download: Download,
  rom: Rom?,
  active: ActiveDownload?,
  platformNames: Map<Long, String>,
  modifier: Modifier,
  onOpen: () -> Unit,
  onMenu: (() -> Unit)?,
) {
  val platformName = rom?.let { platformNames[it.platformId] } ?: download.platformFolder
  val status = download.status(active)
  val installing = active?.romId == download.romId && active.installing
  GameRow(
    "download:${download.romId}",
    CoverArt(
      download.title,
      rom?.platformSlug ?: PlatformSlug(download.platformFolder),
      platformName,
      rom?.coverUrl,
    ),
    facts = "$platformName, ${sizeText(download, status)}",
    modifier = modifier,
    status = if (installing) "Installing" else statusText(status),
    failed = status is RomStatus.Failed,
    showsProgress = status is RomStatus.Downloading,
    progress = if (installing) 1f else (status as? RomStatus.Downloading)?.progress,
    onConfirm = onOpen,
    onAction = { action ->
      val menu = action == Action.Menu && onMenu != null
      if (menu) onMenu?.invoke()
      menu
    },
  )
}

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
  val model = downloadsModel(state)
  LaunchedEffect(model) { model.followStorage() }
  when (val page = model.page.collectAsStateWithLifecycle().value) {
    is DownloadsPage.OfGame ->
      GameDescription(state, page.description) {
        page.goingTo?.let { space ->
          Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            Text("Going to", role = TextRole.Small, quiet = true)
            StorageLine(space)
          }
        }
      }
    is DownloadsPage.Storage ->
      LowerPage {
        Text("Storage", Modifier.semantics { heading() }, role = TextRole.Display)
        for (space in page.spaces.orEmpty()) StorageLine(space)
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
