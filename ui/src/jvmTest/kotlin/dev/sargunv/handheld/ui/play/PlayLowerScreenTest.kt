package dev.sargunv.handheld.ui.play

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.saves.SaveOrigin
import dev.sargunv.handheld.data.saves.SaveState
import dev.sargunv.handheld.data.saves.SaveStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class PlayLowerScreenTest {
  private val record =
    GameRecord(
      lastPlayed = null,
      saves =
        listOf(
          // Another emulator's save, checked last, which isn't the one playing.
          SaveStatus(
            emulator = "mgba",
            state = SaveState.ServerNewer,
            checkedAt = Clock.System.now(),
            syncedAt = null,
            origin = SaveOrigin.ThisDevice,
          ),
          SaveStatus(
            emulator = "gambatte",
            state = SaveState.Synced,
            checkedAt = Clock.System.now(),
            syncedAt = Clock.System.now() - 2.hours,
            origin = SaveOrigin.OtherDevice("Steam Deck"),
          ),
        ),
      savesSync = true,
    )

  @Test
  fun aDriftingLabelShowsForItsTimeThenItsBlack() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent {
      PlayLowerScreen("Taiko", record, "gambatte", labelFor = 1.seconds, awakeFor = 2.seconds)
    }
    mainClock.advanceTimeByFrame()
    onNodeWithText("Tap for manual and saves").assertExists()
    mainClock.advanceTimeBy(1_100)
    onNodeWithText("Tap for manual and saves").assertDoesNotExist()
    onNodeWithTag("play:resting").assertExists()
    onNodeWithTag("play:awake").assertDoesNotExist()
  }

  @Test
  fun aTapShowsTheSavesUntilItsIdleAgain() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent {
      PlayLowerScreen("Taiko", record, "gambatte", labelFor = 1.seconds, awakeFor = 2.seconds)
    }
    mainClock.advanceTimeByFrame()
    onNodeWithTag("play:resting").performSemanticsAction(SemanticsActions.OnClick)
    mainClock.advanceTimeByFrame()
    onNodeWithTag("fact:origin").assertTextEquals("Save from", "Steam Deck")
    onNodeWithTag("fact:synced").assertTextEquals("Last sync", "Synced 2 hours ago")
    onNodeWithTag("fact:next").assertTextEquals("Next sync", "After play")

    mainClock.advanceTimeBy(2_100)
    onNodeWithTag("play:awake").assertDoesNotExist()
    // Back to black, without the label.
    onNodeWithText("Tap for manual and saves").assertDoesNotExist()
  }

  @Test
  fun awakeInTheBuiltInSessionItsMenuShortcutOpensTheMenu() = runComposeUiTest {
    var menus = 0
    setContent { PlayLowerScreen("Taiko", record, "gambatte", onMenu = { menus++ }) }
    onNodeWithTag("play:resting").performSemanticsAction(SemanticsActions.OnClick)
    onNodeWithTag("play:menu").performSemanticsAction(SemanticsActions.OnClick)
    assertEquals(1, menus)
  }

  @Test
  fun awakeInABuiltInGameItListsTheAchievements() = runComposeUiTest {
    mainClock.autoAdvance = false
    val set =
      GameAchievements.Ready(
        "Super Mario Land",
        hardcore = false,
        items = listOf(AchievementItem(1, "Mushroom Man", "Grab a mushroom", 1, unlocked = true)),
      )
    setContent { PlayLowerScreen("Super Mario Land", record, "gambatte", achievements = { set }) }
    mainClock.advanceTimeByFrame()
    onNodeWithTag("play:resting").performSemanticsAction(SemanticsActions.OnClick)
    mainClock.advanceTimeByFrame()
    mainClock.advanceTimeByFrame()
    onNodeWithTag("achievements:note").assertTextEquals("1 of 1 unlocked")
    onNodeWithText("Mushroom Man").assertExists()
  }
}
