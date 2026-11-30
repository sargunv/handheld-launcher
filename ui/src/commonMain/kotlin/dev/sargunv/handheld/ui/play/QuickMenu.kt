package dev.sargunv.handheld.ui.play

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.settings.AButtonPosition
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.ui.design.ConfirmDialog
import dev.sargunv.handheld.ui.design.DesignScreen
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.PictureRow
import dev.sargunv.handheld.ui.design.PictureTile
import dev.sargunv.handheld.ui.design.PlateScope
import dev.sargunv.handheld.ui.design.PlateSlot
import dev.sargunv.handheld.ui.design.RowTextInset
import dev.sargunv.handheld.ui.design.SideMenu
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.ToggleRow
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.design.Turning
import dev.sargunv.handheld.ui.design.dimmed
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.manual.GameManual
import dev.sargunv.handheld.ui.manual.ManualPage
import dev.sargunv.handheld.ui.navigation.BackHandler
import dev.sargunv.handheld.ui.saves.ago
import dev.sargunv.handheld.ui.settings.AButtonPositionRow
import dev.sargunv.handheld.ui.settings.HARDCORE_AT_RESTART
import dev.sargunv.handheld.ui.settings.HARDCORE_CONSEQUENCE
import dev.sargunv.handheld.ui.settings.HardcoreRow
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** A save-state slot: its number, and when its state was saved, with a picture of the game then. */
@Immutable
data class StateSlot(
  val number: Int,
  val savedAt: Instant? = null,
  val thumbnail: ImageBitmap? = null,
) {
  val isEmpty: Boolean
    get() = savedAt == null
}

/** The game session the quick menu works on. */
interface QuickMenuSession {
  /** The game's title, which heads the menu. */
  val title: String

  /** The game's save-state slots, in order. */
  suspend fun slots(): List<StateSlot>

  /** Saves the game's state to [slot], and returns what failed, as a label, or null. */
  suspend fun saveState(slot: Int): String?

  /** Restores the state in [slot], and returns what failed, as a label, or null. */
  suspend fun loadState(slot: Int): String?

  /** Runs the game fast, or at its own speed, once it resumes. */
  fun setFastForward(on: Boolean)

  /** Where the game's achievements stand, with the list of them once they've loaded. */
  suspend fun achievements(): GameAchievements

  /**
   * Whether the game plays in RetroAchievements' hardcore mode, which doesn't allow loading states
   * or fast forward while the game has achievements, or may have them once they've loaded. It can
   * end mid-game, when the player turns hardcore off, but never start.
   */
  val hardcore: Boolean

  /** Whether the game takes part in RetroAchievements, so the hardcore setting applies to it. */
  val achievementsOn: Boolean

  /** The app's settings, which the menu's Settings show. */
  val settings: StateFlow<Settings>

  /**
   * Changes the app's settings. The game follows them: where the A button sits applies at once, and
   * turning hardcore off ends it, but turning it on waits for the game's next start.
   */
  fun updateSettings(change: (Settings) -> Settings)

  /** Closes the menu and runs the game again. */
  fun resume()

  /** Leaves the game, writing its save. */
  fun quit()
}

/** What choosing a slot in the quick menu does. */
enum class SlotAction {
  Save,
  Load,
}

/**
 * The quick menu's state, which lasts as long as the game does, so fast forward stays on between
 * openings. [open] resets it for each opening.
 */
@Stable
class QuickMenuState(private val session: QuickMenuSession, private val scope: CoroutineScope) {
  /** The game's title, which heads the menu. */
  val title: String
    get() = session.title

  /** The save-state slots, as of the last opening or save. */
  var slots by mutableStateOf<List<StateSlot>>(emptyList())
    private set

  var fastForward by mutableStateOf(false)
    private set

  /** What choosing a slot does while the menu lists the slots, or null on the menu's main list. */
  var picking by mutableStateOf<SlotAction?>(null)
    private set

  /** The slot a pick starts on: the one saved to or loaded last, or the first. */
  var lastSlot by mutableStateOf(1)
    private set

  /** The slot focused while the menu lists them, which the lower screen marks. */
  var focusedSlot by mutableStateOf<Int?>(null)
    internal set

  /** The filled slot a save asks about before it writes over it, or null. */
  var overwriting by mutableStateOf<StateSlot?>(null)
    private set

  /** How the last save or load went, as a label. */
  var message by mutableStateOf<String?>(null)
    private set

  /** Whether a save or load is underway. Choosing a slot meanwhile does nothing. */
  var busy by mutableStateOf(false)
    private set

  /** The game's achievements, read each time the menu shows its main list or their list. */
  var achievements by mutableStateOf<GameAchievements>(GameAchievements.Off)
    private set

  /** Whether the menu lists the game's achievements. */
  var showsAchievements by mutableStateOf(false)
    private set

  /** Whether the menu lists the built-in player's settings. */
  var showsSettings by mutableStateOf(false)
    private set

  /** Whether the game's manual shows in place of the menu. */
  var showsManual by mutableStateOf(false)
    private set

  /** Whether the menu has been idle long enough that both screens dim. Any input wakes them. */
  var dimmed by mutableStateOf(false)
    private set

  /**
   * The key of the main list's entry the player opened last, which the menu focuses when it comes
   * back after the overwrite question.
   */
  internal var entry by mutableStateOf(RESUME)
    private set

  /** Counts the player's input, so the idle timer starts over at each. */
  internal var activity by mutableIntStateOf(0)
    private set

  /** Whether hardcore mode keeps the game from loading states and fast forwarding now. */
  private val hardcoreRestricts: Boolean
    get() =
      session.hardcore &&
        (achievements == GameAchievements.Loading || achievements is GameAchievements.Ready)

  /** Whether the game may load a state now. */
  val canLoad: Boolean
    get() = !hardcoreRestricts

  /** Whether fast forward may be toggled now: it can always be turned off. */
  val canFastForward: Boolean
    get() = fastForward || !hardcoreRestricts

  /** Whether choosing [slot] while the menu lists the slots does anything: a load needs a state. */
  fun canChoose(slot: StateSlot): Boolean =
    when (picking) {
      SlotAction.Save -> true
      SlotAction.Load -> canLoad && !slot.isEmpty
      null -> false
    }

  /** Starts an opening of the menu on its main list, and reads the slots again. */
  fun open() {
    picking = null
    focusedSlot = null
    overwriting = null
    message = null
    showsAchievements = false
    showsSettings = false
    showsManual = false
    entry = RESUME
    wake()
    // Until they're read, hardcore assumes the game has achievements.
    if (session.hardcore) achievements = GameAchievements.Loading
    scope.launch { slots = session.slots() }
  }

  /** Notes the player's input: the screens light up again, and stay lit for a while. */
  fun wake() {
    activity++
    dimmed = false
  }

  /** Dims both screens, once the menu has been idle. */
  internal fun dim() {
    dimmed = true
  }

  /** Lists the game's achievements. */
  fun showAchievements() {
    showsAchievements = true
    entry = "quick:achievements"
    message = null
  }

  /** Lists the built-in player's settings. */
  fun showSettings() {
    showsSettings = true
    entry = SETTINGS
    message = null
  }

  /** Whether the game takes part in RetroAchievements, so its settings include hardcore. */
  val achievementsOn: Boolean
    get() = session.achievementsOn

  /** The app's settings, which the settings list shows. */
  val settings: StateFlow<Settings>
    get() = session.settings

  /**
   * What hardcore mode means for this game now: while it plays in hardcore, what that costs, which
   * turning it off lifts at once; otherwise, that turning it on waits for a restart.
   */
  val hardcoreConsequence: String
    get() = if (session.hardcore) HARDCORE_CONSEQUENCE else HARDCORE_AT_RESTART

  fun setAButtonPosition(position: AButtonPosition) = session.updateSettings {
    it.copy(input = it.input.copy(aButtonPosition = position))
  }

  fun setHardcore(on: Boolean) = session.updateSettings {
    it.copy(achievements = it.achievements.copy(hardcore = on))
  }

  /** Shows the game's manual in place of the menu. */
  fun showManual() {
    showsManual = true
    entry = MANUAL
    message = null
  }

  /** Reads the game's achievements, and again while the session is still loading them. */
  internal suspend fun readAchievements() {
    while (true) {
      val read = session.achievements()
      achievements = read
      if (read != GameAchievements.Loading) break
      delay(ACHIEVEMENTS_POLL)
    }
  }

  /** Lists the slots, for [action], in place of whatever the menu shows. */
  fun pick(action: SlotAction) {
    // From the lower screen, a pick can come while another list or the manual shows.
    showsAchievements = false
    showsSettings = false
    showsManual = false
    picking = action
    entry = if (action == SlotAction.Save) "quick:save" else "quick:load"
    message = null
  }

  /**
   * Goes back from the overwrite question to the slots, from the slots, the achievements, the
   * settings or the manual to the main list, or resumes from the main list. While a save or load is
   * under way, it does nothing: the game runs again once that's done.
   */
  fun back() {
    if (busy) return
    when {
      overwriting != null -> overwriting = null
      showsManual -> showsManual = false
      showsAchievements -> showsAchievements = false
      showsSettings -> showsSettings = false
      picking != null -> {
        picking = null
        focusedSlot = null
      }
      else -> session.resume()
    }
  }

  /**
   * Saves to or loads from [slot], as [picking] says. Saving over a filled slot asks first. Saving
   * goes back to the main list, which says so; loading resumes the game. A slot [canChoose] refuses
   * does nothing, and so does any slot while the overwrite question is open, such as one tapped on
   * the lower screen.
   */
  fun choose(slot: StateSlot) {
    val action = picking ?: return
    if (busy || overwriting != null || !canChoose(slot)) return
    if (action == SlotAction.Save && !slot.isEmpty) {
      overwriting = slot
      return
    }
    run(action, slot)
  }

  /** Writes over the slot [overwriting] asked about. */
  fun confirmOverwrite() {
    val slot = overwriting ?: return
    if (busy) return
    overwriting = null
    run(SlotAction.Save, slot)
  }

  private fun run(action: SlotAction, slot: StateSlot) {
    busy = true
    scope.launch {
      try {
        when (action) {
          SlotAction.Save -> {
            val failure = session.saveState(slot.number)
            slots = session.slots()
            if (failure != null) {
              message = failure
            } else {
              lastSlot = slot.number
              message = "Saved to slot ${slot.number}"
              picking = null
              focusedSlot = null
            }
          }
          SlotAction.Load -> {
            val failure = session.loadState(slot.number)
            if (failure != null) {
              message = failure
            } else {
              lastSlot = slot.number
              session.resume()
            }
          }
        }
      } finally {
        busy = false
      }
    }
  }

  fun toggleFastForward() {
    if (!canFastForward) return
    fastForward = !fastForward
    session.setFastForward(fastForward)
  }

  fun resume() {
    if (!busy) session.resume()
  }

  fun quit() = session.quit()
}

/**
 * Notes each key and touch on what this draws as the player's input, for [QuickMenuState.dimmed],
 * without taking any of it.
 */
private fun Modifier.wakes(state: QuickMenuState): Modifier = onPreviewKeyEvent {
  state.wake()
  false
}
  .pointerInput(state) {
    awaitPointerEventScope {
      while (true) {
        awaitPointerEvent(PointerEventPass.Initial)
        state.wake()
      }
    }
  }

/**
 * The quick menu over a paused game, on the upper screen: a side menu headed with the game's title,
 * with resume, save and load state, fast forward, the game's [manual] when RomM has one,
 * achievements, the built-in player's settings and quit. Saving and loading list the slots in the
 * menu, each with its picture, and the lower screen ([StateSlotsPanel]) shows them larger, for
 * touch. The manual shows over the whole screen, read as on its own page. [Action.Back] goes back
 * from the slots or the manual, and resumes from the main list. After a few idle minutes it dims.
 * It's dark in either theme, as everything over a game is, so it reads over any picture.
 */
@Composable
fun QuickMenu(state: QuickMenuState, modifier: Modifier = Modifier, manual: GameManual? = null) {
  val reading = manual != null && state.showsManual
  DesignScreen(modifier.wakes(state).dimmed(state.dimmed), backdrop = reading, dark = true) {
    QuickMenuContent(state, manual)
  }
}

@Composable
private fun BoxScope.QuickMenuContent(state: QuickMenuState, manual: GameManual?) {
  // Read again on leaving the settings too, which may have ended hardcore.
  LaunchedEffect(state, state.showsAchievements, state.showsSettings) { state.readAchievements() }
  LaunchedEffect(state, state.activity) {
    delay(DIM_AFTER)
    state.dim()
  }
  if (manual != null && state.showsManual) {
    BackHandler(state::back) {
      // The lower screen keeps the save states, so the page says where it is at each turn.
      ManualPage(
        manual,
        manual.reader,
        Modifier.testTag("quick:manual-page"),
        hints = listOf(Hint(Action.Back, "Back")),
        noteOnTurn = true,
      )
    }
    return
  }
  val overwriting = state.overwriting
  if (overwriting != null) {
    ConfirmDialog(
      "overwrite",
      title = "Overwrite slot ${overwriting.number}?",
      confirmLabel = "Overwrite",
      onConfirm = state::confirmOverwrite,
      onDismissRequest = state::back,
      fact = overwriting.savedAt?.let { "Saved ${ago(it, Clock.System.now())}" },
    )
  } else {
    Menu(state, manual)
  }
  HintBar(
    when {
      overwriting != null -> listOf(Hint(Action.Confirm, "Choose"), Hint(Action.Back, "Back"))
      state.showsAchievements -> listOf(Hint(Action.Back, "Back"))
      state.showsSettings -> listOf(Hint(Action.Confirm, "Choose"), Hint(Action.Back, "Back"))
      state.picking == SlotAction.Save ->
        listOf(Hint(Action.Confirm, "Save"), Hint(Action.Back, "Back"))
      state.picking == SlotAction.Load ->
        listOf(Hint(Action.Confirm, "Load"), Hint(Action.Back, "Back"))
      else -> listOf(Hint(Action.Confirm, "Choose"), Hint(Action.Back, "Resume"))
    },
    Modifier.align(Alignment.BottomCenter),
  )
}

@Composable
private fun Menu(state: QuickMenuState, manual: GameManual?) {
  // The menu leaves while the overwrite question shows, so it comes back on the entry it left.
  SideMenu(onDismissRequest = state::back, title = state.title, initialFocus = state.entry) {
    Column {
      // Going into a list turns to it from the end, and going back turns back.
      val page =
        when {
          state.picking != null -> "slots"
          state.showsAchievements -> "achievements"
          state.showsSettings -> "settings"
          else -> "main"
        }
      Turning(page, order = { if (it == "main") 0 else 1 }) {
        when (val action = state.picking) {
          null if state.showsAchievements ->
            FocusScope(Modifier.testTag("quick:achievementList")) {
              Column {
                Heading("Achievements")
                AchievementList(state.achievements)
              }
            }
          null if state.showsSettings ->
            FocusScope(Modifier.testTag("quick:settingsList")) {
              Column {
                Heading("Settings")
                PlayerSettings(state)
              }
            }
          null -> MainList(state, hasManual = manual != null)
          else ->
            // A scope of its own, so the main list gets its focus back on returning.
            FocusScope(initialFocus = "slot:${state.focusedSlot ?: state.lastSlot}") {
              SlotList(state, action)
            }
        }
      }
      state.message?.let {
        Text(
          it,
          Modifier.padding(horizontal = RowTextInset, vertical = Space.m)
            .testTag("quick:message")
            .semantics { liveRegion = LiveRegionMode.Polite },
          role = TextRole.Body,
          quiet = true,
        )
      }
    }
  }
}

@Composable
private fun Heading(text: String) {
  Text(
    text,
    Modifier.padding(start = RowTextInset, bottom = Space.s),
    role = TextRole.Small,
    quiet = true,
  )
}

@Composable
private fun MainList(state: QuickMenuState, hasManual: Boolean) {
  Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
    ListRow(RESUME, "Resume", onConfirm = state::resume)
    ListRow("quick:save", "Save state", onConfirm = { state.pick(SlotAction.Save) })
    ListRow(
      "quick:load",
      "Load state",
      detail = if (state.canLoad) null else HARDCORE,
      enabled = state.canLoad,
      onConfirm = { state.pick(SlotAction.Load) },
    )
    ToggleRow(
      "quick:fast-forward",
      "Fast forward",
      checked = state.fastForward,
      onToggle = { state.toggleFastForward() },
      consequence = if (state.canFastForward) null else HARDCORE,
      enabled = state.canFastForward,
    )
    if (hasManual) ListRow(MANUAL, "Manual", onConfirm = state::showManual)
    ListRow(
      "quick:achievements",
      "Achievements",
      value = state.achievements.summary(),
      onConfirm = state::showAchievements,
    )
    ListRow(SETTINGS, "Settings", onConfirm = state::showSettings)
    ListRow("quick:quit", "Quit", onConfirm = state::quit)
  }
}

/**
 * The built-in player's settings, as Settings shows them, without the RetroAchievements account,
 * which stays there.
 */
@Composable
private fun PlayerSettings(state: QuickMenuState) {
  val settings by state.settings.collectAsState()
  Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
    AButtonPositionRow(settings.input.aButtonPosition, state::setAButtonPosition)
    if (state.achievementsOn) {
      HardcoreRow(settings.achievements.hardcore, state.hardcoreConsequence, state::setHardcore)
    }
  }
}

@Composable
private fun SlotList(state: QuickMenuState, action: SlotAction) {
  val now = Clock.System.now()
  Column {
    Heading(if (action == SlotAction.Save) "Save state" else "Load state")
    for (slot in state.slots) {
      PictureRow(
        "slot:${slot.number}",
        "Slot ${slot.number}",
        slot.thumbnail,
        Modifier.onFocusChanged { if (it.hasFocus) state.focusedSlot = slot.number },
        detail = slot.describe(now),
        enabled = state.canChoose(slot),
        onConfirm = { state.choose(slot) },
      )
    }
  }
}

/** When the slot's state was saved, or that it's empty. */
private fun StateSlot.describe(now: Instant): String =
  savedAt?.let { "Saved ${ago(it, now)}" } ?: EMPTY

/**
 * The lower screen while the quick menu is open: the game's save-state slots, each with a picture
 * of the game as it was saved. While the menu lists the slots, the focused one is marked and a tap
 * on one chooses it. Its shortcuts resume, save and load, or while the menu lists the slots, go
 * back, so a touch player can do all of that here. Nothing here takes focus, so the controller
 * stays with the menu. It dims with the menu.
 */
@Composable
fun StateSlotsPanel(state: QuickMenuState, modifier: Modifier = Modifier) {
  DesignScreen(modifier.wakes(state).dimmed(state.dimmed)) { StateSlotsContent(state) }
}

/** [StateSlotsPanel]'s content, inside the screen it's drawn on. */
@Composable
internal fun StateSlotsContent(state: QuickMenuState) {
  val now = Clock.System.now()
  LowerPage(scroll = rememberScrollState(), shortcuts = { SlotShortcuts(state) }) {
    Text(
      when (state.picking) {
        SlotAction.Save -> "Save state"
        SlotAction.Load -> "Load state"
        null -> "Save states"
      },
      role = TextRole.Display,
    )
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
      for (row in state.slots.chunked(SLOT_COLUMNS)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
          for (slot in row) {
            PictureTile(
              "Slot ${slot.number}",
              slot.thumbnail,
              Modifier.weight(1f).testTag("state:${slot.number}"),
              detail = slot.savedAt?.let { ago(it, now) } ?: EMPTY,
              marked = state.picking != null && state.focusedSlot == slot.number,
              onTap = if (state.canChoose(slot)) ({ state.choose(slot) }) else null,
            )
          }
          // Keeps a short last row's tiles the size of the others.
          repeat(SLOT_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

/** The slots' shortcuts: Resume, Save state and Load state, or while picking a slot, Back. */
@Composable
private fun PlateScope.SlotShortcuts(state: QuickMenuState) {
  if (state.picking != null) {
    TouchButton(PlateSlot.First, "Back", state::back, tag = "state:back")
    return
  }
  TouchButton(PlateSlot.First, "Resume", state::resume, primary = true, tag = "state:resume")
  TouchButton(
    PlateSlot.Second,
    "Save state",
    { state.pick(SlotAction.Save) },
    tag = "state:save",
  )
  TouchButton(
    PlateSlot.Third,
    "Load state",
    { state.pick(SlotAction.Load) },
    tag = "state:load",
    enabled = state.canLoad,
  )
}

private const val RESUME = "quick:resume"

private const val MANUAL = "quick:manual"

private const val SETTINGS = "quick:settings"

private const val SLOT_COLUMNS = 3

private const val EMPTY = "Empty"

private const val HARDCORE = "Not in hardcore"

private val ACHIEVEMENTS_POLL = 500.milliseconds

/** How long the menu waits without input before both screens dim. */
private val DIM_AFTER = 3.minutes
