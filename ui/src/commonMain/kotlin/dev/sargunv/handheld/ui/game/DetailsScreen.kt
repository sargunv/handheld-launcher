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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.downloads.formatSize
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * A game's Details, the one page that shows its machinery: its file and where it is, what the copy
 * on the device says about itself in its header, and the rule chain that decides where it opens.
 * Nothing on it takes focus, so Up and Down scroll it.
 */
@Composable
internal fun DetailsScreen(state: AppState, screen: Screen.Details) {
  val game by produceState<LibraryGame?>(null, screen.key) { value = state.data.game(screen.key) }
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
        game?.let { DetailsContent(state, it) }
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
private fun DetailsContent(state: AppState, game: LibraryGame) {
  val path = rememberPath(state, game)
  val file = @Composable { FileSection(state, game, path) }
  val header = @Composable { HeaderSection(state, game, path) }
  val launch = @Composable { LaunchSection(state, game) }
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

/** Where [game]'s file is on the device, or null when it isn't there. */
@Composable
private fun rememberPath(state: AppState, game: LibraryGame): String? {
  val status by
    remember(game) {
        when (game) {
          is Rom -> state.data.downloads.status(game)
          is LocalGame -> flowOf(RomStatus.OnDevice(game.path))
        }
      }
      .collectAsState(null)
  return (status as? RomStatus.OnDevice)?.path
}

/** The game's file: its name, size and hashes, and where it is on the device. */
@Composable
private fun FileSection(state: AppState, game: LibraryGame, path: String?) {
  val volume = remember(path) { path?.let { state.data.games.storageOf(it) } }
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
private fun HeaderSection(state: AppState, game: LibraryGame, path: String?) {
  val rom = game as? Rom ?: return
  // A header that can't be read shows nothing.
  val header by
    produceState(emptyList<RomHeaderField>(), rom, path) {
      value = path?.let { state.platform.romHeaders.read(rom, it) }.orEmpty()
    }
  if (header.isEmpty()) return
  Section("Header", Modifier.testTag("details:header")) {
    FactList(header.map { Fact(it.key.label, it.valueText()) })
  }
}

/** Where the game opens, and every level of the rules that decide it. */
@Composable
private fun LaunchSection(state: AppState, game: LibraryGame) {
  val context = rememberOpenWithContext(state, OpenWithScope.Game(game.key)) ?: return
  val launch = state.data.settings.settings.collectAsState().value.launch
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
  val game by produceState<LibraryGame?>(null, screen.key) { value = state.data.game(screen.key) }
  val current = game ?: return
  val context = rememberOpenWithContext(state, OpenWithScope.Game(current.key)) ?: return
  val launch = state.data.settings.settings.collectAsState().value.launch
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
