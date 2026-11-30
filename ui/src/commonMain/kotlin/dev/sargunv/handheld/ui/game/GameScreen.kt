package dev.sargunv.handheld.ui.game

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.downloads.LocalGameState
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.downloads.UploadPhase
import dev.sargunv.handheld.data.downloads.formatSize
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.ButtonKind
import dev.sargunv.handheld.ui.design.CoverArt
import dev.sargunv.handheld.ui.design.CoverMark
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.ProgressBar
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.StandingCover
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.downloads.downloadFailedLabel
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.navigation.BackHandler
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.NOT_ON_SERVER
import dev.sargunv.handheld.ui.places.ON_THIS_DEVICE
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.where
import dev.sargunv.handheld.ui.saves.SaveConflictScreen
import dev.sargunv.handheld.ui.saves.StillRunningDialog
import dev.sargunv.handheld.ui.saves.playedLines
import kotlin.time.Clock
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** What the Game screen knows of its game. */
private sealed interface ShownGame {
  data object Loading : ShownGame

  data class Found(val game: LibraryGame) : ShownGame

  /** A local game whose file is gone. */
  data object Gone : ShownGame
}

/**
 * The game [key] names: a ROM from the library, or a local game while its file matches nothing. A
 * local game that a scan matches to a ROM shows as it was until the ROM's screen takes its place.
 */
@Composable
private fun rememberShownGame(state: AppState, key: GameKey): ShownGame {
  val shown by
    produceState<ShownGame>(ShownGame.Loading, key) {
      when (key) {
        is GameKey.Romm -> state.data.library.rom(key.romId)?.let { value = ShownGame.Found(it) }
        is GameKey.Local ->
          state.data.games.localGame(key.path).collect {
            when (it) {
              is LocalGameState.Local -> value = ShownGame.Found(it.game)
              LocalGameState.Gone -> value = ShownGame.Gone
              is LocalGameState.Matched,
              null -> Unit
            }
          }
      }
    }
  return shown
}

/** The name of [game]'s platform, as the server names it. */
@Composable
internal fun rememberPlatformName(state: AppState, game: LibraryGame?): String {
  val platforms by
    remember(state.data.library) { state.data.library.platforms() }.collectAsState(emptyList())
  if (game == null) return ""
  return platforms.find { it.id == game.platformId }?.name ?: game.platformSlug.value
}

/**
 * A game: its cover, its title and facts, and one primary action, focused first, that plays the
 * game when it's on the device and downloads it when it isn't, with the player's record with the
 * game beside it. Below, the page scrolls through About, Saves and Achievements, which Up and Down
 * scroll while the primary action keeps focus. Everything else is in the menu. When
 * [Screen.Game.play] asks, it plays the game as it opens, if the game is on the device. A local
 * game is always on the device, and isn't on the server, so its saves stay on the device.
 *
 * A launch runs while the screen shows, so while one is under way, leaving the screen asks first,
 * and the menu, search and the main menu wait. An upload goes on when the screen goes away.
 */
@Composable
internal fun GameScreen(state: AppState, screen: Screen.Game) {
  val scope = rememberCoroutineScope()
  val actions = remember { GameActions(state, scope) }
  val shown = rememberShownGame(state, screen.key)
  val current = (shown as? ShownGame.Found)?.game
  val status by
    remember(current) {
        when (current) {
          is Rom -> state.data.downloads.status(current)
          is LocalGame -> flowOf(RomStatus.OnDevice(current.path))
          null -> flowOf(null)
        }
      }
      .collectAsState(null)
  // Whether the play the screen was opened for has started, so it starts only once.
  var autoPlayed by rememberSaveable { mutableStateOf(false) }

  val currentStatus = status
  LaunchedEffect(current, currentStatus) {
    if (!screen.play || autoPlayed || current == null || currentStatus == null) {
      return@LaunchedEffect
    }
    autoPlayed = true
    // A game that isn't on the device shows its page, where it can download.
    if (currentStatus is RomStatus.OnDevice) actions.play(current, currentStatus.path)
  }
  LaunchedEffect(actions) { actions.showUploads(screen.key) }
  // A local game removed here leaves with its file.
  LaunchedEffect(shown, actions.removedLocalGame) {
    if (shown == ShownGame.Gone && actions.removedLocalGame) state.navigator.back()
  }
  val gameBusy = state.platform.launcher.playing.collectAsState().value != null
  // The game's own play stays under way until its save has synced.
  val playing = gameBusy || screen.key in state.data.adopter.unfinished.collectAsState().value
  val latestUpload by state.data.uploads.upload.collectAsState()
  val uploading = latestUpload?.isRunning == true
  val upload = latestUpload?.takeIf { it.game.key == screen.key }
  val primary =
    when (val phase = upload?.phase) {
      is UploadPhase.Sending -> PrimaryAction.StopUpload(phase.percent)
      UploadPhase.Finishing -> PrimaryAction.Waiting("Adding to your library")
      is UploadPhase.Ended,
      null -> current?.let { primaryAction(it, status, playing, actions.playProgress) }
    }
  val hasMenu =
    current != null &&
      status != null &&
      !playing &&
      !actions.checkingUploads &&
      upload?.isRunning != true
  // Play on the lower screen plays the game here, as the primary action would.
  val playable by
    rememberUpdatedState(
      (primary as? PrimaryAction.Play)?.let { play -> current?.let { it to play.path } },
    )
  LaunchedEffect(state, screen.key, actions) {
    state.plays.collect { key ->
      val (game, path) = playable ?: return@collect
      // Not while the page asks something, such as whether to remove the game.
      val asking =
        actions.saveConflict != null || actions.dialog != null || actions.stillRunning != null
      if (key == screen.key && !asking) actions.play(game, path)
    }
  }
  PlatformTone(current?.platformSlug)
  val sections = rememberScrollState()
  val step = with(LocalDensity.current) { (Space.xxl * 2).toPx() }
  BackHandler(onBack = actions::back, Modifier.fillMaxSize(), enabled = gameBusy) {
    FocusScope(
      Modifier.fillMaxSize().onAction { action ->
        when {
          action == Action.Menu && hasMenu -> actions.dialog = GameDialog.Menu
          // The main menu and search wait for the launch, as they would leave the screen.
          (action == Action.MainMenu || action == Action.Search) && gameBusy -> Unit
          else -> return@onAction false
        }
        true
      },
    ) {
      val conflict = actions.saveConflict
      if (conflict != null) {
        SaveConflictScreen(
          conflict.question,
          onChoose = { conflict.answer.complete(it) },
          onCancel = { conflict.answer.complete(null) },
        )
        return@FocusScope
      }
      Column(Modifier.fillMaxSize()) {
        GamePage(
          state,
          screen,
          current,
          shown == ShownGame.Gone,
          status,
          primary,
          actions,
          sections,
          Modifier.fillMaxWidth().weight(1f),
          // The primary action is the page's one control, so Up and Down on it scroll what's below.
          onScroll = { down ->
            scope.launch { sections.animateScrollBy(if (down) step else -step) }
          },
        )
        HintBar(
          buildList {
            if (primary?.isAction == true) add(Hint(Action.Confirm, primary.hint))
            if (hasMenu) add(Hint(Action.Menu, "Menu"))
            if (sections.maxValue > 0) add(Hint(Action.Down, "Scroll", axis = true))
            if (!gameBusy) add(Hint(Action.Search, "Search"))
            add(Hint(Action.Back, "Back"))
          },
        )
      }
      GameDialogs(state, screen, current, status, uploading, actions)
      actions.stillRunning?.let { asking ->
        StillRunningDialog(asking.question, onChoose = { asking.answer.complete(it) })
      }
    }
  }
}

/**
 * The page itself: the cover standing on the ground with its catalogue card under it, and beside it
 * the title, the facts, the primary action with the record line, what the last thing done here came
 * to, and the sections, which scroll with [sections] under the hints' plate.
 */
@Composable
private fun GamePage(
  state: AppState,
  screen: Screen.Game,
  game: LibraryGame?,
  gone: Boolean,
  status: RomStatus?,
  primary: PrimaryAction?,
  actions: GameActions,
  sections: ScrollState,
  modifier: Modifier,
  onScroll: (down: Boolean) -> Unit,
) {
  val metrics = Design.metrics
  val platformName = rememberPlatformName(state, game)
  BoxWithConstraints(modifier) {
    // A wide box, such as a Nintendo 64's, shrinks to leave the rest room on a narrow screen.
    val coverRoom = maxWidth * 0.34f
    Row(
      Modifier.fillMaxSize()
        .padding(start = metrics.pageMargin, end = metrics.pageMargin, top = Space.xl + Space.s),
      horizontalArrangement = Arrangement.spacedBy(Space.xxl + Space.l),
    ) {
      StandingCover(
        CoverArt(
          screen.title,
          game?.platformSlug,
          platformName,
          (game as? Rom)?.let { it.coverLargeUrl ?: it.coverSmallUrl },
        ),
        height = metrics.pageCoverHeight,
        modifier = Modifier.widthIn(max = coverRoom),
        mark = coverMark(game, status),
      ) {
        if (game != null) CatalogueCard(game)
      }
      Column(Modifier.weight(1f).fillMaxHeight()) {
        Text(
          screen.title,
          Modifier.semantics { heading() },
          role = TextRole.Display,
          maxLines = 2,
        )
        if (game != null) {
          Spacer(Modifier.height(Space.s))
          for (line in gameFacts(game, platformName)) {
            Text(line, role = TextRole.Body, quiet = true, maxLines = 1)
          }
        }
        if (gone) {
          Spacer(Modifier.height(Space.s))
          Text(
            "File no longer on this device",
            Modifier.testTag("note"),
            role = TextRole.Body,
            quiet = true,
          )
        }
        if (game != null && primary != null) {
          Spacer(Modifier.height(Space.xl))
          PrimaryRow(state, game, status, primary, actions, onScroll)
        }
        val lines = statusLines(status)
        val notes = lines + actions.notes
        if (notes.isNotEmpty()) Spacer(Modifier.height(Space.m))
        for ((index, line) in notes.withIndex()) {
          // A screen reader says how the last thing the player did here went, such as a play, and a
          // failed download, when they appear. Progress changes too often to announce.
          val failed = status is RomStatus.Failed && index < lines.size
          Text(
            line,
            Modifier.testTag("note").semantics {
              if (failed || index >= lines.size) liveRegion = LiveRegionMode.Polite
            },
            role = TextRole.Body,
            color = if (failed) Design.colors.fail else Design.colors.quiet,
          )
        }
        if (game != null) {
          Spacer(Modifier.height(Space.xl))
          Column(
            Modifier.weight(1f).verticalScroll(sections),
            verticalArrangement = Arrangement.spacedBy(Space.xxl),
          ) {
            GameSections(state, game)
            Spacer(Modifier.height(Space.s))
          }
        }
      }
    }
  }
}

/** The primary action, with how far it's come under it and the player's record beside it. */
@Composable
private fun PrimaryRow(
  state: AppState,
  game: LibraryGame,
  status: RomStatus?,
  primary: PrimaryAction,
  actions: GameActions,
  onScroll: (down: Boolean) -> Unit,
) {
  val record by remember(game.key) { state.data.record(game.key) }.collectAsState(null)
  Row(
    horizontalArrangement = Arrangement.spacedBy(Space.l),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(Space.s)) {
      Button(
        "primary",
        primary.label,
        onConfirm = {
          when (primary) {
            is PrimaryAction.Download -> if (game is Rom) state.data.downloads.enqueue(game)
            PrimaryAction.Retry -> if (game is Rom) state.data.downloads.retry(game.id)
            is PrimaryAction.Play -> actions.play(game, primary.path)
            is PrimaryAction.StopUpload -> state.data.uploads.stop()
            is PrimaryAction.Waiting -> Unit
          }
        },
        kind = ButtonKind.Primary,
        detail = primary.detail,
        enabled = primary.isAction,
        onAction = { action ->
          when (action) {
            Action.Down -> onScroll(true)
            Action.Up -> onScroll(false)
            else -> return@Button false
          }
          true
        },
      )
      if (primary.showsProgress) ProgressBar(primary.progress)
    }
    val where = if (game is LocalGame) ON_THIS_DEVICE else status?.where
    val now = remember(record) { Clock.System.now() }
    val lines = listOfNotNull(where) + record?.let { playedLines(it, now) }.orEmpty()
    if (lines.isNotEmpty()) {
      Column(Modifier.weight(1f, fill = false)) {
        lines.forEachIndexed { index, line ->
          Text(line, role = TextRole.Small, quiet = index > 0 || where == null)
        }
      }
    }
  }
}

/** The cover's mark for [game] in [status]. */
private fun coverMark(game: LibraryGame?, status: RomStatus?): CoverMark? =
  when {
    game is LocalGame -> CoverMark.NotOnServer
    else ->
      when (status) {
        is RomStatus.OnDevice -> CoverMark.OnDevice
        RomStatus.Queued -> CoverMark.Queued
        is RomStatus.Downloading -> CoverMark.Downloading(status.fraction)
        is RomStatus.Failed -> CoverMark.Failed
        RomStatus.NotOnDevice,
        null -> null
      }
  }

/**
 * The game's facts, as catalogue lines of one kind each: who made it and when, as in "Intelligent
 * Systems, 2001", then its platform and players, as in "Game Boy Advance, 1–4 players". Its
 * catalogue card under the cover has the rest. A local game has its platform, and that it isn't on
 * the server.
 */
internal fun gameFacts(game: LibraryGame, platformName: String): List<String> =
  when (game) {
    is Rom ->
      listOf(
          // An ISO instant starts with its year.
          listOfNotNull(game.makers.firstOrNull(), game.releaseDate?.toString()?.take(4)),
          listOfNotNull(platformName, game.playerCount?.let(::players)),
        )
        .filter { it.isNotEmpty() }
        .map { it.joinToString(", ") }
    is LocalGame -> listOf(platformName, NOT_ON_SERVER)
  }

/** A player count as the metadata gives it, such as "1-4", in words: "1–4 players". */
private fun players(count: String): String {
  val shown = count.trim().replace('-', '–')
  return if (shown == "1") "1 player" else "$shown players"
}

/** Who made the game: its developers when the metadata says, else every company it names. */
internal val Rom.makers: List<String>
  get() = developers.ifEmpty { companies }

/** The collections [game] is in, as launch rules name them. A local game is in none. */
internal suspend fun collectionsOf(data: HandheldData, game: LibraryGame) =
  when (game) {
    is Rom -> data.library.collectionsOf(game.id).mapTo(mutableSetOf()) { it.launchId }
    is LocalGame -> emptySet()
  }

/** How far a download has come, or null before its size is known. */
private val RomStatus.Downloading.fraction: Float?
  get() = if (totalBytes > 0) bytesDownloaded.toFloat() / totalBytes else null

/** What the primary action does, by the game's [RomStatus]. */
internal sealed interface PrimaryAction {
  val label: String

  /** A fact after the label, such as a download's size or how far it's come. */
  val detail: String?
    get() = null

  /** What the hint bar calls it. */
  val hint: String
    get() = label

  /** Whether pressing it does something now. */
  val isAction: Boolean
    get() = true

  /** Whether a bar under it shows how far it's come, which is [progress], when known. */
  val showsProgress: Boolean
    get() = false

  val progress: Float?
    get() = null

  data class Download(val sizeBytes: Long) : PrimaryAction {
    override val label = "Download"
    override val detail = formatSize(sizeBytes)
    override val hint = "Download"
  }

  data object Retry : PrimaryAction {
    override val label = "Retry download"
    override val hint = "Retry"
  }

  data class Play(val path: String) : PrimaryAction {
    override val label = "Play"
  }

  /** The upload is sending the file, [percent] of it once the server says. */
  data class StopUpload(val percent: Int?) : PrimaryAction {
    override val label = "Stop upload"
    override val detail = percent?.let { "$it%" }
    override val showsProgress = true
    override val progress = percent?.let { it / 100f }
  }

  /** The game is on its way or running, so the action waits. */
  data class Waiting(
    override val label: String,
    override val detail: String? = null,
    override val showsProgress: Boolean = false,
    override val progress: Float? = null,
  ) : PrimaryAction {
    override val isAction = false
  }
}

/** The primary action for [game], with [progress] saying what a launch underway is doing. */
internal fun primaryAction(
  game: LibraryGame,
  status: RomStatus?,
  playing: Boolean,
  progress: String? = null,
): PrimaryAction? =
  when (status) {
    null -> null
    RomStatus.NotOnDevice -> PrimaryAction.Download(game.sizeBytes)
    RomStatus.Queued -> PrimaryAction.Waiting("Queued", showsProgress = true)
    is RomStatus.Downloading -> {
      val fraction = status.fraction
      PrimaryAction.Waiting(
        "Downloading",
        fraction?.let { "${(it * 100).toInt()}%" },
        showsProgress = true,
        progress = fraction,
      )
    }
    is RomStatus.Failed -> PrimaryAction.Retry
    is RomStatus.OnDevice ->
      if (playing) PrimaryAction.Waiting(progress ?: "Playing") else PrimaryAction.Play(status.path)
  }

/** The lines under the primary action that say how a download went. */
private fun statusLines(status: RomStatus?): List<String> =
  when (status) {
    is RomStatus.Failed -> listOf(downloadFailedLabel(status.error))
    else -> emptyList()
  }
