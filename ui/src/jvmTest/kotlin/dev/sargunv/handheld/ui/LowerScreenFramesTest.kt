@file:OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)

package dev.sargunv.handheld.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.ui.dualscreen.DualScreenLayout
import dev.sargunv.handheld.ui.places.LOWER_SCREEN
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.places.Place
import dev.sargunv.handheld.ui.places.SERVER_PART
import dev.sargunv.handheld.ui.saves.NO_SAVE_HERE
import dev.sargunv.handheld.ui.saves.NO_SAVE_YET
import dev.sargunv.handheld.ui.screens.FakeLibrary
import dev.sargunv.handheld.ui.screens.Stage
import dev.sargunv.handheld.ui.screens.installImageLoader
import dev.sargunv.handheld.ui.settings.SettingsSection
import java.nio.file.Files
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * The lower screen frame by frame, as focus moves and as Back returns to a screen: each frame shows
 * one item whole, as it settles, and never another item's values, a blank or half-filled page, or
 * text that has moved. It runs the app on the fake library of `mise run screens`, in the frame of
 * both screens, and steps the clock one frame at a time.
 */
class LowerScreenFramesTest {
  private val temp = Files.createTempDirectory("handheld-frames").toFile()

  @BeforeTest fun images() = installImageLoader()

  @AfterTest
  fun cleanUp() {
    SingletonImageLoader.reset()
    temp.deleteRecursively()
  }

  @Test
  fun homeFocusMoves() = frames {
    app()
    awaitFocused("RecentlyPlayed:${FakeLibrary.AdvanceWars.id}")
    // Along the games played, and down to the platforms.
    assertFramesBetween(Key.DirectionRight)
    assertFramesBetween(Key.DirectionDown)
  }

  @Test
  fun libraryFocusMoves() = frames {
    app(OpenTarget.Library(LibraryTab.Platforms))
    awaitTag("library:tab:Platforms")
    awaitFocusedPrefix("library:platform:")
    assertFramesBetween(Key.DirectionRight)
    // Into a platform's games, and along them.
    press(Key.ButtonA)
    awaitFocusedPrefix("game:")
    assertFramesBetween(Key.DirectionRight)
  }

  @Test
  fun backFromAGamePage() = frames {
    app()
    awaitFocused("RecentlyPlayed:${FakeLibrary.AdvanceWars.id}")
    val home = settled()
    activate("touch:game")
    awaitTag("primary")
    settled()
    // Back shows Home's description at once, as it was.
    val shown = step(pressing(Key.ButtonB)) { it == home }
    for ((frame, page) in shown.withIndex()) {
      if (page != home) fail("Frame ${frame + 1} after Back isn't Home's:\n${diff(home, page)}")
    }
  }

  /** A game with saves on RomM never says it has none, on any frame, as RomM answers. */
  @Test
  fun aGameWithSavesOnRommNeverSaysItHasNone() = frames {
    home()
    val shown =
      step(pressing(Key.ButtonA), read = { lowerScreen(whole = true) }) { page ->
        page.any { it.startsWith("Save on RomM") }
      }
    // Home's description, from the device's records, may show until the Game page does.
    val gamePage = shown.filter { page -> page.any { it.startsWith("Open with") } }
    check(gamePage.isNotEmpty()) { "The Game page didn't show" }
    for ((frame, page) in gamePage.withIndex()) {
      val none = page.find { it.startsWith(NO_SAVE_YET) || it.startsWith(NO_SAVE_HERE) }
      if (none != null) fail("Frame ${frame + 1} says $none")
    }
  }

  /**
   * Each screen the player opens, from the one under it: every frame shows the screen under it or
   * the new screen whole, and Back shows the screen under it again at once. Then, where the screen
   * has items, focus moves between two of them.
   */
  @Test
  fun openingAScreen() {
    val failures = Openings.mapNotNull { opening ->
      try {
        frames { opening.check(this) }
        null
      } catch (e: Throwable) {
        "${opening.name}: $e"
      }
    }
    if (failures.isNotEmpty()) fail(failures.joinToString("\n\n"))
  }

  /**
   * A screen to open: [start] shows the screen under it, [prepare] gets ready to open it each time,
   * as by opening a menu, and [open] opens it with the clock stopped. [settle] readies it for Back,
   * and [then] goes on from it. The screen under is [blankUnder] when its lower screen is empty.
   */
  private inner class Opening(
    val name: String,
    val start: Stage.() -> Unit,
    val prepare: Stage.() -> Unit = {},
    val open: Stage.() -> Unit,
    val settle: Stage.() -> Unit = {},
    val then: Stage.() -> Unit = {},
    val blankUnder: Boolean = false,
  ) {
    fun check(stage: Stage) =
      with(stage) {
        start()
        val under = settled(blank = blankUnder)
        prepare()
        open()
        val opened = settled()
        check(opened != under) { "Opening didn't change the lower screen" }
        settle()
        // Back shows the screen under it at once, as its holder kept it.
        val back = step(pressing(Key.ButtonB)) { it == under }
        for ((frame, page) in back.withIndex()) {
          if (page != under)
            fail("Frame ${frame + 1} after Back isn't the screen under:\n${diff(under, page)}")
        }
        // The screen's closing transition ends.
        settled(blank = blankUnder)
        prepare()
        val shown = step(open) { it == opened }
        for ((frame, page) in shown.withIndex()) {
          if (page != under && page != opened) {
            fail("Frame ${frame + 1} after opening is neither screen's:\n${diff(opened, page)}")
          }
        }
        then()
      }
  }

  private val Openings =
    listOf(
      Opening(
        "Game page",
        start = { home() },
        open = pressing(Key.ButtonA),
      ),
      Opening(
        "Details",
        start = { gamePage() },
        prepare = {
          press(Key.ButtonX)
          awaitTag("menu:details")
        },
        open = activating("menu:details"),
      ),
      Opening("Open with", start = { gamePage() }, open = activating("touch:open-with")),
      Opening("Manual", start = { gamePage() }, open = activating("touch:manual")),
      Opening(
        "About",
        start = {
          app(OpenTarget.Settings(SettingsSection.About))
          awaitFocused("settings:About")
        },
        open = activating("settings:about:open"),
        then = { assertFramesBetween(Key.DirectionDown) },
        // Settings has nothing on the lower screen.
        blankUnder = true,
      ),
      Opening(
        "Search",
        start = { home() },
        open = pressing(Key.ButtonY),
        // Back ends the entry's editing first.
        settle = { press(Key.ButtonB) },
        then = {
          awaitNode("the search field", hasSetTextAction())
          onNode(hasSetTextAction()).performTextInput("a")
          awaitTag("search:results")
          // Ends the entry's editing, so Down leaves it.
          press(Key.ButtonB)
          assertFramesBetween(Key.DirectionDown)
        },
      ),
      Opening(
        "Downloads",
        start = {
          queueDownloads(app())
          home()
        },
        prepare = {
          press(listOf(Key.ButtonStart, Key.DirectionDown, Key.DirectionDown))
          awaitFocused("main:${Place.Downloads.name}")
        },
        open = pressing(Key.ButtonA),
        then = {
          awaitFocusedPrefix("download:")
          assertFramesBetween(Key.DirectionDown)
        },
      ),
    )

  private fun Stage.home() {
    if (onAllNodes(hasTestTag(LOWER_SCREEN)).fetchSemanticsNodes().isEmpty()) app()
    awaitFocused("RecentlyPlayed:${FakeLibrary.AdvanceWars.id}")
  }

  private fun Stage.gamePage() {
    app(OpenTarget.Game(FakeLibrary.AdvanceWars.id.toLong()))
    awaitFocused("primary")
  }

  /** Presses [key]. */
  private fun pressing(key: Key): Stage.() -> Unit = {
    onRoot().performKeyInput { keyDown(key) }
    onRoot().performKeyInput { keyUp(key) }
  }

  /** Activates the element tagged [tag], as a tap or a screen reader would. */
  private fun activating(tag: String): Stage.() -> Unit = {
    awaitTag(tag)
    onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
  }

  /**
   * Checks the frames as [key] moves focus from one item to the next: each frame is all of one
   * item, as it settles, and the last is the next item's. Then it moves back, settled.
   */
  private fun Stage.assertFramesBetween(key: Key) {
    val from = settled()
    press(key)
    val to = settled()
    check(to != from) { "$key didn't change the lower screen" }
    press(opposite(key))
    assertEquals(from, settled(), "Moving back with ${opposite(key)}")
    val shown = step(pressing(key)) { it == to }
    for ((frame, page) in shown.withIndex()) {
      if (page != from && page != to) {
        fail("Frame ${frame + 1} after $key is neither item's:\n${diff(to, page)}")
      }
    }
    assertEquals(to, shown.last())
    press(opposite(key))
    settled()
  }

  /**
   * Gives [input] with the clock stopped, then steps it a frame at a time, noting the lower screen
   * at each, until [done] holds past the focus's rest. The data layer's reads run on their own
   * threads meanwhile, so it steps on until they have landed.
   */
  private fun Stage.step(
    input: Stage.() -> Unit,
    read: Stage.() -> List<String> = { lowerScreen() },
    done: (List<String>) -> Boolean,
  ): List<List<String>> {
    mainClock.autoAdvance = false
    try {
      input()
      val shown = mutableListOf<List<String>>()
      while (true) {
        mainClock.advanceTimeByFrame()
        shown += read()
        // Well past the focus's rest of 120 ms, which the settled page comes after.
        if (shown.size > RestFrames && done(shown.last())) return shown
        // A cap in the test's own time, not the machine's, so a slow machine waits as long.
        if (shown.size > MaxFrames) {
          fail(
            "The lower screen didn't settle; it shows:\n${shown.last().joinToString("\n")}",
          )
        }
      }
    } finally {
      mainClock.autoAdvance = true
    }
  }

  /** The lower screen once it has settled, past the focus's rest, and unless [blank], not empty. */
  private fun Stage.settled(blank: Boolean = false): List<String> {
    var last = lowerScreen()
    // The page settles once nothing changes for a while: no rest left, no read to land.
    var still = 0
    var steps = 0
    while (still < 10) {
      mainClock.advanceTimeBy(FrameMillis * RestFrames)
      waitForIdle()
      val now = lowerScreen()
      if (now == last) still++ else still = 0
      last = now
      check(++steps < MaxFrames / RestFrames) { "The lower screen didn't settle" }
    }
    check(blank || last.isNotEmpty()) { "The lower screen is blank" }
    return last
  }

  /**
   * Each line of text on the lower screen, with where it is in pixels. A part RomM says, which
   * fills the place held for it as it comes, counts as its place alone, unless [whole].
   */
  private fun Stage.lowerScreen(whole: Boolean = false): List<String> {
    val shown = mutableListOf<String>()
    fun visit(node: SemanticsNode) {
      val b = node.boundsInRoot
      val at =
        "@ ${b.left.roundToInt()},${b.top.roundToInt()} " +
          "${b.width.roundToInt()}x${b.height.roundToInt()}"
      if (!whole && node.config.getOrNull(SemanticsProperties.TestTag) == SERVER_PART) {
        shown += "$SERVER_PART $at"
        return
      }
      node.config.getOrNull(SemanticsProperties.Text)?.let { text ->
        shown += "${text.joinToString()} $at"
      }
      node.children.forEach(::visit)
    }
    visit(onNodeWithTag(LOWER_SCREEN, useUnmergedTree = true).fetchSemanticsNode())
    return shown
  }

  private fun diff(expected: List<String>, actual: List<String>) =
    "expected\n  ${expected.joinToString("\n  ")}\nbut showed\n  ${actual.joinToString("\n  ")}"

  private fun opposite(key: Key) =
    when (key) {
      Key.DirectionRight -> Key.DirectionLeft
      Key.DirectionLeft -> Key.DirectionRight
      Key.DirectionDown -> Key.DirectionUp
      else -> Key.DirectionDown
    }

  /** Runs [test] on a stage of both screens at the AYN Thor's size, one pixel a pixel. */
  private fun frames(test: Stage.() -> Unit) =
    runSkikoComposeUiTest(Size(1920f, 2205f), Density(2f)) {
      val stage = Stage(this, DualScreenLayout.Frame, temp)
      try {
        stage.test()
      } finally {
        stage.close()
      }
    }

  private companion object {
    const val FrameMillis = 16L

    /** Frames enough for the focus's rest to pass. */
    const val RestFrames = 12

    /** How many frames, about ten seconds of the test's clock, before a page counts as stuck. */
    const val MaxFrames = 600
  }
}
