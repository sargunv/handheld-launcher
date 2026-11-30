package dev.sargunv.handheld.ui.manual

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Cover
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.PageNote
import dev.sargunv.handheld.ui.design.PageTrack
import dev.sargunv.handheld.ui.design.PlateSlot
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.dualscreen.LocalHasLowerScreen
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.SERVER_PART
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.coverArt
import dev.sargunv.handheld.ui.places.gameInMemory
import dev.sargunv.handheld.ui.places.platformName
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The [ManualReaderState] of ROM [romId]'s manual, which both screens share. */
internal fun AppState.manualReader(romId: Long): ManualReaderState =
  manualReaders.getOrPut(GameKey.Romm(romId)) { ManualReaderState() }

/**
 * What the Manual screen shows: the ROM's [manual] at the place both screens share, and the name of
 * its [platform], once [loaded], or nulls while the ROM is read.
 */
@Immutable
internal data class ManualState(val manual: GameManual?, val platform: String?, val loaded: Boolean)

/**
 * The Manual screen's state holder, in the store of its back stack entry, which both screens read:
 * the ROM whose manual it is, from memory when a screen had it, and its manual at the place both
 * screens share. [ready] says once the ROM is known.
 */
internal class ManualModel(
  private val data: HandheldData,
  romId: Long,
  inMemory: Rom?,
  private val reader: ManualReaderState,
  scope: CoroutineScope,
) : ViewModel(scope) {

  // The ROM once read, or the one in memory meanwhile, with whether it has been read.
  private val read = MutableStateFlow(inMemory to (inMemory != null))

  private fun stateOf(read: Pair<Rom?, Boolean>, names: Map<Long, String>?): ManualState {
    val (rom, loaded) = read
    return ManualState(
      rom?.let { GameManual(data.manuals, it, reader) },
      rom?.let { platformName(it, names.orEmpty()) },
      loaded,
    )
  }

  val state: StateFlow<ManualState> =
    combine(read, data.platformNames, ::stateOf)
      .stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        stateOf(read.value, data.platformNames.value),
      )

  val ready: StateFlow<Boolean> =
    state.map { it.loaded }.stateIn(viewModelScope, SharingStarted.Eagerly, inMemory != null)

  init {
    viewModelScope.launch {
      read.value = (data.library.rom(romId) ?: inMemory) to true
    }
  }

  companion object {
    fun factory(state: AppState, romId: Long) = viewModelFactory {
      initializer {
        ManualModel(
          state.data,
          romId,
          state.gameInMemory(GameKey.Romm(romId)) as? Rom,
          state.manualReader(romId),
          state.holderScope(),
        )
      }
    }
  }
}

/** The holder of ROM [romId]'s Manual screen, from the current entry's store. */
@Composable
internal fun manualModel(state: AppState, romId: Long): ManualModel =
  viewModel(factory = remember(state, romId) { ManualModel.factory(state, romId) })

/**
 * A game's manual, from its menu: a [ManualPage] that opens where the manual was left. Y opens
 * search, and Back leaves it. With two screens, the lower one ([ManualSecondary]) says where the
 * page is.
 */
@Composable
internal fun ManualScreen(state: AppState, screen: Screen.Manual) {
  val shown by manualModel(state, screen.romId).state.collectAsStateWithLifecycle()
  ManualPage(
    shown.manual,
    state.manualReader(screen.romId),
    Modifier.testTag("manual"),
    hints = listOf(Hint(Action.Search, "Search"), Hint(Action.Back, "Back")),
  )
}

/**
 * A manual read with the controller, filling the screen with its page and nothing else: a
 * [ManualReader] with no margin, header or hints around it. Left and right, or the shoulder
 * buttons, turn the pages, confirm zooms to the page's width and back, and up and down scroll a
 * zoomed page. Until [manual] is known, it waits on [reader], the manual's place.
 *
 * Where the page is and the buttons that read it show on a [PageNote] over the page, which fades
 * once the player has seen it: as the manual opens, and at each turn too when [noteOnTurn].
 *
 * @param hints the screen's own hints, after the manual's, such as Back.
 * @param noteOnTurn whether each turn shows the note again, which it needn't when a lower screen
 *   says where the page is.
 */
@Composable
fun ManualPage(
  manual: GameManual?,
  reader: ManualReaderState,
  modifier: Modifier = Modifier,
  hints: List<Hint> = emptyList(),
  noteOnTurn: Boolean = !LocalHasLowerScreen.current,
) {
  val scope = rememberCoroutineScope()
  val step = with(LocalDensity.current) { (Space.xxl * 3).toPx() }
  // This screen's reader's own, which up and down scroll while the page is zoomed.
  val scroll = remember { ManualScroll() }
  fun scrollBy(pixels: Float) {
    if (reader.zoomed) scope.launch { scroll.scrollBy(reader.page, pixels) }
  }
  FocusScope(
    modifier.fillMaxSize().onAction { action ->
      when (action) {
        Action.Left,
        Action.PreviousShelf -> reader.previous()
        Action.Right,
        Action.NextShelf -> reader.next()
        Action.Confirm -> reader.toggleZoom()
        Action.Up -> scrollBy(-step)
        Action.Down -> scrollBy(step)
        else -> return@onAction false
      }
      true
    },
  ) {
    Box(Modifier.fillMaxSize()) {
      if (manual != null) ManualReader(manual, scroll = scroll)
      val position = reader.position
      if (position != null) {
        var noted by remember { mutableStateOf(true) }
        LaunchedEffect(if (noteOnTurn) reader.page else Unit, reader.zoomed) {
          noted = true
          delay(NoteFor)
          noted = false
        }
        PageNote(
          position,
          buildList {
            add(Hint(Action.NextShelf, "Page"))
            add(Hint(Action.Confirm, if (reader.zoomed) "Fit page" else "Zoom"))
            if (reader.zoomed) add(Hint(Action.Down, "Scroll", axis = true))
            addAll(hints)
          },
          shown = noted,
          Modifier.align(Alignment.BottomCenter).padding(bottom = Space.l),
          positionModifier = Modifier.testTag("manual:note"),
        )
      }
    }
  }
}

/** How long the note stays over the page before it fades. */
private val NoteFor = 3.seconds

/**
 * The lower screen while a manual is open, for reading by touch beside the page above: the game's
 * cover and the page it's at, the booklet's pages along a track to turn to any of them, and on the
 * plate, shortcuts to turn and zoom, each showing the controller's button that does the same. The
 * page and the track come once the manual RomM keeps has opened, in the place held for them, and
 * the shortcuts wait for it.
 */
@Composable
internal fun ManualSecondary(state: AppState, screen: Screen.Manual) {
  val shown by manualModel(state, screen.romId).state.collectAsStateWithLifecycle()
  val platform = shown.platform
  val rom = shown.manual?.rom
  val reader = state.manualReader(screen.romId)
  val open = reader.isOpen
  LowerPage(
    shortcuts = {
      TouchButton(
        PlateSlot.First,
        "Previous",
        { reader.previous() },
        hint = Action.PreviousShelf,
        tag = "manual:previous",
        enabled = open,
      )
      TouchButton(
        PlateSlot.Second,
        if (reader.zoomed) "Fit page" else "Zoom",
        { reader.toggleZoom() },
        hint = Action.Confirm,
        enabled = open,
      )
      TouchButton(
        PlateSlot.Third,
        "Next",
        { reader.next() },
        hint = Action.NextShelf,
        tag = "manual:next",
        enabled = open,
      )
    },
  ) {
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
      if (rom != null) {
        Cover(
          coverArt(rom, platform ?: rom.platformSlug.value, large = true),
          Design.metrics.lowerCoverHeight,
        )
      }
    }
    Text(screen.title, Modifier.semantics { heading() }, role = TextRole.Item, maxLines = 1)
    Column(
      Modifier.fillMaxWidth().testTag(SERVER_PART),
      verticalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      Text(
        reader.position?.let { "Page $it" } ?: "Manual",
        Modifier.testTag("manual:position"),
        role = TextRole.Body,
        quiet = true,
        maxLines = 1,
      )
      PageTrack(reader.page, reader.pageCount, reader::turnTo, tag = "manual:track")
    }
  }
}
