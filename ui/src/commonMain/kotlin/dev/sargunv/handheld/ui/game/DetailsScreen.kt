package dev.sargunv.handheld.ui.game

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.downloads.formatSize
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.launch.LaunchRules
import dev.sargunv.handheld.ui.AppPlatform
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Fact
import dev.sargunv.handheld.ui.design.FactList
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.InfoRow
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.Section
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.gameInMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * What Details shows of its game: the [game], once read, the [path] of its file on the device and
 * the [volume] it's on, the fields of its [header], and where it opens ([context] under [launch]).
 * [loaded] says once the game and where it opens have been read.
 */
@Immutable
internal data class DetailsState(
  val game: LibraryGame?,
  val path: String?,
  val volume: StorageTarget?,
  val header: List<RomHeaderField>,
  val context: OpenWithContext?,
  val launch: LaunchRules,
  val loaded: Boolean,
)

/**
 * Details' state holder, in the store of its back stack entry, which both screens read. The game
 * comes from memory when a screen had it. [ready] says once the game and where it opens are read,
 * so the lower screen can show whole; the header comes after, as it reads the file.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class DetailsModel(
  data: HandheldData,
  platform: AppPlatform,
  key: GameKey,
  inMemory: LibraryGame?,
  scope: CoroutineScope,
) : ViewModel(scope) {
  private val game = MutableStateFlow(inMemory)
  private val context = MutableStateFlow<Remote<OpenWithContext?>>(Remote.Pending)

  private val path: Flow<String?> =
    combine(game, data.statuses) { game, statuses ->
        when (game) {
          is Rom -> (statuses?.get(game.id) as? RomStatus.OnDevice)?.path
          is LocalGame -> game.path
          null -> null
        }
      }
      .distinctUntilChanged()

  // A header that can't be read shows nothing.
  private val header: Flow<List<RomHeaderField>> =
    combine(game, path) { game, path -> game as? Rom to path }
      .distinctUntilChanged()
      .mapLatest { (rom, path) ->
        if (rom != null && path != null) platform.romHeaders.read(rom, path) else emptyList()
      }
      .onStart { emit(emptyList()) }

  val state: StateFlow<DetailsState> =
    combine(
        combine(game, path, header, ::Triple),
        context,
        data.settings.settings,
      ) { (game, path, header), context, settings ->
        DetailsState(
          game,
          path,
          path?.let(data.games::storageOf),
          header,
          context.read,
          settings.launch,
          context is Remote.Read,
        )
      }
      .stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        DetailsState(
          inMemory,
          null,
          null,
          emptyList(),
          null,
          data.settings.settings.value.launch,
          false,
        ),
      )

  val ready: StateFlow<Boolean> =
    state.map { it.loaded }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

  init {
    viewModelScope.launch {
      game.value = data.game(key) ?: game.value
      context.value = Remote.Read(openWithContext(data, platform.apps, OpenWithScope.Game(key)))
    }
  }

  companion object {
    fun factory(state: AppState, key: GameKey) = viewModelFactory {
      initializer {
        DetailsModel(state.data, state.platform, key, state.gameInMemory(key), state.holderScope())
      }
    }
  }
}

/** The holder of the Details of [key], from the current entry's store. */
@Composable
internal fun detailsModel(state: AppState, key: GameKey): DetailsModel =
  viewModel(factory = remember(state, key) { DetailsModel.factory(state, key) })

/**
 * A game's Details, the one page that shows its machinery: its file and where it is, what the copy
 * on the device says about itself in its header, and the rule chain that decides where it opens.
 * Nothing on it takes focus, so Up and Down scroll it.
 */
@Composable
internal fun DetailsScreen(state: AppState, screen: Screen.Details) {
  val shown by detailsModel(state, screen.key).state.collectAsStateWithLifecycle()
  val game = shown.game
  PlatformTone(game?.platformSlug)
  val scroll = rememberScrollState()
  val scope = rememberCoroutineScope()
  val step = with(LocalDensity.current) { (Space.xxl * 2).toPx() }
  FocusScope(
    Modifier.fillMaxSize().testTag("details").onAction { action ->
      val page = scroll.viewportSize - step
      val distance =
        when (action) {
          Action.Up -> -step
          Action.Down -> step
          Action.PreviousShelf -> -page
          Action.NextShelf -> page
          else -> return@onAction false
        }
      scope.launch { scroll.animateScrollBy(distance) }
      true
    },
  ) {
    Column(Modifier.fillMaxSize()) {
      PageHeader(screen.title, status = "Details")
      val metrics = Design.metrics
      Column(
        Modifier.fillMaxWidth()
          .weight(1f)
          .verticalScroll(scroll)
          .padding(horizontal = metrics.pageMargin, vertical = Space.xl),
      ) {
        game?.let { DetailsContent(it, shown) }
      }
      HintBar(
        buildList {
          if (scroll.maxValue > 0) add(Hint(Action.Down, "Scroll", axis = true))
          add(Hint(Action.Search, "Search"))
          add(Hint(Action.Back, "Back"))
        },
      )
    }
  }
}

/** Details' sections, side by side on a wide screen, one under the other on a narrow one. */
@Composable
private fun DetailsContent(game: LibraryGame, shown: DetailsState) {
  val file = @Composable { FileSection(game, shown.path, shown.volume) }
  val header = @Composable { HeaderSection(shown.header) }
  val launch = @Composable { LaunchSection(game, shown.context, shown.launch) }
  if (Design.metrics.isNarrow) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xxl)) {
      file()
      header()
      launch()
    }
  } else {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xxl)) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxl)) {
        file()
        header()
      }
      Column(Modifier.weight(1f)) { launch() }
    }
  }
}

/** The game's file: its name, size and hashes, and where it is on the device. */
@Composable
private fun FileSection(game: LibraryGame, path: String?, volume: StorageTarget?) {
  val facts = buildList {
    when (game) {
      is Rom -> {
        add(Fact("File", game.fileName))
        if (game.files.size > 1) add(Fact("Files", game.files.size.toString()))
        add(Fact("Size", formatSize(game.sizeBytes)))
      }
      is LocalGame -> {
        add(Fact("File", game.fileName))
        if (game.otherFiles.isNotEmpty()) {
          add(Fact("Disc files", game.otherFiles.joinToString(", ") { it.substringAfterLast('/') }))
        }
        add(Fact("Size", formatSize(game.sizeBytes)))
      }
    }
    if (path == null) {
      add(Fact("On this device", "No"))
    } else {
      // The path within its volume, which names the rest.
      val within = volume?.let { path.removePrefix(it.root).trimStart('/') } ?: path
      add(Fact("Path", within, tag = "details:path"))
      volume?.let { add(Fact("Volume", it.label, tag = "details:volume")) }
    }
    add(Fact("Platform", game.platformSlug.value))
    if (game is Rom) {
      add(Fact("RomM ID", game.id.toString()))
      game.files.singleOrNull()?.let { only ->
        only.crcHash?.let { add(Fact("CRC32", it)) }
        only.md5Hash?.let { add(Fact("MD5", it)) }
        only.sha1Hash?.let { add(Fact("SHA-1", it)) }
      }
    }
  }
  Section("File") { FactList(facts) }
}

/** What the copy on the device says about itself in its header, when there's one to read. */
@Composable
private fun HeaderSection(header: List<RomHeaderField>) {
  if (header.isEmpty()) return
  Section("Header", Modifier.testTag("details:header")) {
    FactList(header.map { Fact(it.key.label, it.valueText()) })
  }
}

/** Where the game opens, and every level of the rules that decide it. */
@Composable
private fun LaunchSection(game: LibraryGame, context: OpenWithContext?, launch: LaunchRules) {
  context ?: return
  val chain = context.chain(launch)
  Section("Opens in", fact = decidingRule(chain, context.collections, context.platformName)) {
    Text(
      context.opensIn(launch) ?: noEmulator(game.platformSlug),
      Modifier.testTag("details:opensIn").semantics { heading() },
      role = TextRole.Item,
    )
    Spacer(Modifier.height(Space.xs))
    for (line in
      chainLines(chain.steps, context.collections, context.platformName, context::name)) {
      InfoRow(line.text, Modifier.testTag("chain"), detail = line.status, quiet = !line.wins)
    }
    Text("Game, then collection, then platform", role = TextRole.Body, quiet = true)
  }
}

/** The lower screen for Details: what the game's file says of its platform, and where it opens. */
@Composable
internal fun DetailsSecondary(state: AppState, screen: Screen.Details) {
  val shown by detailsModel(state, screen.key).state.collectAsStateWithLifecycle()
  val context = shown.context ?: return
  val launch = shown.launch
  Text(screen.title, Modifier.semantics { heading() }, role = TextRole.Title, maxLines = 2)
  FactList(
    listOfNotNull(
      Fact("Platform", context.platformName),
      Fact("Opens in", context.opensIn(launch) ?: "No app"),
      decidingRule(context.chain(launch), context.collections, context.platformName)?.let {
        Fact("Decided by", it)
      },
    ),
  )
}
