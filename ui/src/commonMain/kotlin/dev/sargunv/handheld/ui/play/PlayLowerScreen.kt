package dev.sargunv.handheld.ui.play

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.saves.SaveOrigin
import dev.sargunv.handheld.data.saves.SaveState
import dev.sargunv.handheld.ui.design.DesignScreen
import dev.sargunv.handheld.ui.design.Fact
import dev.sargunv.handheld.ui.design.FactList
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.PlateSlot
import dev.sargunv.handheld.ui.design.RestingScreen
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.design.fillLowerPage
import dev.sargunv.handheld.ui.labelled
import dev.sargunv.handheld.ui.manual.GameManual
import dev.sargunv.handheld.ui.manual.ManualReader
import dev.sargunv.handheld.ui.saves.ago
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay

/**
 * The lower screen while a game plays, in the built-in session or in another app, when the game
 * doesn't use it. It's black: for its first half minute a dim label drifts across it, then it's
 * fully black. A tap wakes it, and a couple of idle minutes put it back to black. Awake, it shows
 * the state of the save of [saveEmulator], the emulator the game plays in, from [record] once it
 * has loaded, or that the game's save doesn't sync when that's null, the game's [manual] when RomM
 * has one, to read beside the game by touch, and with [achievements], which reads them, the game's
 * achievements. It takes no focus, so the controller stays with the game.
 *
 * @param onMenu opens the quick menu, during the built-in session, which the awake screen's Menu
 *   shortcut does, so a touch player can pause without the system's Back. A game in another app has
 *   no menu to open.
 * @param labelFor how long the label drifts before the screen is fully black.
 * @param awakeFor how long it stays awake after the last touch.
 */
@Composable
fun PlayLowerScreen(
  title: String,
  record: GameRecord?,
  saveEmulator: String?,
  modifier: Modifier = Modifier,
  manual: GameManual? = null,
  achievements: (suspend () -> GameAchievements)? = null,
  onMenu: (() -> Unit)? = null,
  labelFor: Duration = LABEL_FOR,
  awakeFor: Duration = AWAKE_FOR,
) {
  var labelShows by remember { mutableStateOf(true) }
  var awake by remember { mutableStateOf(false) }
  var touches by remember { mutableIntStateOf(0) }
  LaunchedEffect(Unit) {
    delay(labelFor)
    labelShows = false
  }
  LaunchedEffect(awake, touches) {
    if (!awake) return@LaunchedEffect
    delay(awakeFor)
    awake = false
  }
  DesignScreen(modifier, backdrop = awake) {
    PlayLowerContent(
      title,
      record,
      saveEmulator,
      manual,
      achievements,
      awake = awake,
      labelShows = labelShows,
      onWake = {
        labelShows = false
        awake = true
      },
      onTouch = { touches++ },
      onMenu = onMenu,
      labelFor = labelFor,
    )
  }
}

/** [PlayLowerScreen]'s content, inside the screen it's drawn on, [awake] or not. */
@Composable
internal fun PlayLowerContent(
  title: String,
  record: GameRecord?,
  saveEmulator: String?,
  manual: GameManual?,
  achievements: (suspend () -> GameAchievements)?,
  awake: Boolean,
  labelShows: Boolean,
  onWake: () -> Unit,
  onTouch: () -> Unit,
  onMenu: (() -> Unit)? = null,
  labelFor: Duration = LABEL_FOR,
) {
  if (awake) {
    Awake(
      title,
      record,
      saveEmulator,
      manual,
      achievements,
      onMenu,
      Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            onTouch()
          }
        }
      },
    )
  } else {
    RestingScreen(
      Modifier.testTag("play:resting"),
      label = LABEL.takeIf { labelShows },
      drift = labelFor,
      onTap = onWake,
    )
  }
}

@Composable
private fun Awake(
  title: String,
  record: GameRecord?,
  saveEmulator: String?,
  manual: GameManual?,
  read: (suspend () -> GameAchievements)?,
  onMenu: (() -> Unit)?,
  modifier: Modifier,
) {
  var achievements by remember { mutableStateOf<GameAchievements?>(null) }
  if (read != null) {
    LaunchedEffect(read) {
      // Unlocks come while the screen is awake, so it reads them again now and then.
      while (true) {
        achievements = read()
        delay(ACHIEVEMENTS_POLL)
      }
    }
  }
  LowerPage(
    modifier.testTag("play:awake"),
    plate = onMenu != null,
    scroll = rememberScrollState(),
    shortcuts = {
      if (onMenu != null) TouchButton(PlateSlot.First, "Menu", onMenu, tag = "play:menu")
    },
  ) {
    Text(title, Modifier.semantics { heading() }, role = TextRole.Title, maxLines = 2)
    if (record != null) FactList(saveFacts(record, saveEmulator, Clock.System.now()))
    if (manual != null) {
      Column(
        Modifier.padding(top = Space.l),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
      ) {
        Text("Manual", role = TextRole.Small, quiet = true)
        manual.reader.position?.let { Text("Page $it", role = TextRole.Body, quiet = true) }
      }
      // As tall as the page shows at once, so scrolling to it shows it whole.
      ManualReader(manual, Modifier.fillMaxWidth().fillLowerPage())
    }
    // A game that doesn't take part in RetroAchievements doesn't mention them.
    achievements
      ?.takeIf { it != GameAchievements.Off }
      ?.let { AchievementsSection(it, Modifier.padding(top = Space.l)) }
  }
}

/**
 * The state of the save of [emulator], as facts: which device's save is playing, how it last
 * synced, and when next. The game's other emulators' saves aren't the one playing, so they don't
 * show.
 */
internal fun saveFacts(record: GameRecord, emulator: String?, now: Instant): List<Fact> {
  if (!record.savesSync || emulator == null) {
    return listOf(Fact("Saves", "On this device only", "fact:saves"))
  }
  val save = record.saves.firstOrNull { it.emulator == emulator }
  val next = Fact("Next sync", "After play", "fact:next")
  if (save == null) return listOf(Fact("Save", "Not on RomM yet", "fact:save"), next)
  val origin =
    when (val origin = save.origin) {
      SaveOrigin.ThisDevice -> "This device"
      is SaveOrigin.OtherDevice -> origin.name ?: "Another device"
      null -> null
    }
  val synced =
    when (val state = save.state) {
      SaveState.Synced -> "Synced ${ago(save.syncedAt ?: save.checkedAt, now)}"
      SaveState.ServerNewer -> "Newer save on RomM"
      SaveState.Conflict -> "Conflict\nChoose at the next play"
      SaveState.NoFolder -> "No save folder"
      is SaveState.NotSynced -> labelled("Not synced", state.reason)
    }
  return listOfNotNull(
    origin?.let { Fact("Save from", it, "fact:origin") },
    Fact("Last sync", synced, "fact:synced"),
    next,
  )
}

private const val LABEL = "Tap for manual and saves"

/** How long the label shows, drifting, before the screen is fully black. */
private val LABEL_FOR = 30.seconds

/** How long the screen stays awake after the last touch. */
private val AWAKE_FOR = 2.minutes

private val ACHIEVEMENTS_POLL = 5.seconds
