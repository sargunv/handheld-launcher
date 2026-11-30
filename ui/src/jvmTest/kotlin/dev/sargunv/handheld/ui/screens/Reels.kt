@file:OptIn(ExperimentalTestApi::class)

package dev.sargunv.handheld.ui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.dualscreen.DualScreenLayout
import dev.sargunv.handheld.ui.game.FakeLauncher
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.play.QuickMenu
import dev.sargunv.handheld.ui.play.QuickMenuState
import dev.sargunv.handheld.ui.play.StateSlotsPanel
import java.io.File
import java.nio.file.Files
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image

/**
 * Renders the app's motion frame by frame on the test clock, to a directory of PNGs per reel in the
 * directory given as the first argument: each reel sets up a state, then acts, as a press does, and
 * writes every frame for a while after. `--only=<prefix>,...` renders only some reels.
 */
fun main(args: Array<String>) {
  val out = File(args.first { !it.startsWith("--") }).apply { mkdirs() }
  val only = args.find { it.startsWith("--only=") }?.removePrefix("--only=")?.split(',')
  val dark = "--dark" in args
  installImageLoader()
  var failed = false
  for (reel in Reels.filter { r -> only == null || only.any { r.name.startsWith(it) } }) {
    System.err.println("Reel ${reel.name}")
    val dir =
      File(out, reel.name).apply {
        deleteRecursively()
        mkdirs()
      }
    val temp = Files.createTempDirectory("handheld-reels").toFile()
    var stage: Stage? = null
    try {
      runSkikoComposeUiTest(Size(1920f, 2205f), Density(2f), testTimeout = 5.minutes) {
        val s = Stage(this, DualScreenLayout.Frame, temp).also { stage = it }
        s.dark = dark
        reel.setUp(s)
        waitForIdle()
        Recorder(s, { captureToImage() }, dir, reel.region).apply {
          frames(80)
          reel.act(this)
        }
      }
    } catch (e: Throwable) {
      failed = true
      e.printStackTrace()
    } finally {
      stage?.close()
      temp.deleteRecursively()
    }
  }
  println(out.absolutePath)
  exitProcess(if (failed) 1 else 0)
}

private class Reel(
  val name: String,
  val region: IRect? = UpperOnly,
  val setUp: Stage.() -> Unit,
  val act: Recorder.() -> Unit,
)

private val UpperOnly = IRect.makeXYWH(0, 0, 1920, 1080)

private class Recorder(
  private val stage: Stage,
  private val capture: () -> ImageBitmap,
  private val dir: File,
  private val region: IRect?,
) {
  private var frame = 0

  /** Writes a frame each 16 ms for [millis]. */
  fun frames(millis: Int) {
    stage.mainClock.autoAdvance = false
    repeat(millis / 16) {
      stage.mainClock.advanceTimeByFrame()
      val whole = capture().asSkiaBitmap()
      val part =
        if (region == null) whole else Bitmap().also { check(whole.extractSubset(it, region)) }
      File(dir, "f%04d.png".format(frame++))
        .writeBytes(Image.makeFromBitmap(part).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }
  }

  /** Presses [key] with the clock stopped, then writes [millis] of frames. */
  fun press(key: Key, millis: Int) {
    stage.mainClock.autoAdvance = false
    stage.onRoot().performKeyInput { keyDown(key) }
    stage.onRoot().performKeyInput { keyUp(key) }
    frames(millis)
  }

  /** Presses [key] [times] at eight a second, as a held direction repeats, then writes [after]. */
  fun hold(key: Key, times: Int, after: Int) {
    repeat(times) { press(key, 125) }
    frames(after)
  }
}

private fun Stage.home(launcher: FakeLauncher = FakeLauncher()) {
  app(launcher = launcher)
  val cover = "RecentlyPlayed:${FakeLibrary.AdvanceWars.id}"
  awaitFocused(cover)
  awaitNode("on this device", hasTestTag(cover) and hasContentDescription("on this device", true))
}

/** The quick menu over a game, which opens when [open] is set. */
private val quickMenuOpen = mutableStateOf(false)

private fun Stage.quickMenuReel() {
  show {
    val scope = rememberCoroutineScope()
    val menu = remember { QuickMenuState(Session, scope) }
    Screens(
      layout,
      primary = {
        GameFrame()
        if (quickMenuOpen.value) {
          remember { menu.open() }
          QuickMenu(menu)
        }
      },
      secondary = { if (quickMenuOpen.value) StateSlotsPanel(menu) },
    )
  }
}

private val Reels =
  listOf(
    Reel("shelf", setUp = { home() }) {
      press(Key.DirectionRight, 400)
      press(Key.DirectionRight, 400)
      hold(Key.DirectionRight, 6, 600)
    },
    Reel("lower", region = null, setUp = { home() }) {
      press(Key.DirectionRight, 600)
      press(Key.DirectionDown, 600)
    },
    Reel("open", setUp = { home() }) {
      press(Key.ButtonA, 700)
      press(Key.ButtonB, 700)
    },
    Reel(
      "tab",
      setUp = {
        app(OpenTarget.Library(LibraryTab.Collections))
        awaitTag("library:tab:Collections")
        awaitFocusedPrefix("library:")
      },
    ) {
      press(Key.ButtonR1, 500)
      press(Key.ButtonL1, 500)
    },
    Reel(
      "platform",
      setUp = {
        app(OpenTarget.LibraryPlatform(PlatformSlug("ngc")))
        awaitTag("shelf:platform:2")
        awaitFocusedPrefix("game:")
      },
    ) {
      press(Key.ButtonR1, 500)
      press(Key.ButtonL1, 500)
    },
    Reel("menu", setUp = { home() }) {
      press(Key.ButtonX, 500)
      press(Key.ButtonB, 400)
    },
    Reel("place", setUp = { home() }) {
      press(Key.ButtonR2, 500)
      press(Key.ButtonR2, 500)
      press(Key.ButtonL2, 500)
    },
    Reel("quick", setUp = { quickMenuReel() }) {
      quickMenuOpen.value = true
      frames(500)
      press(Key.DirectionDown, 300)
      press(Key.ButtonA, 500)
      press(Key.ButtonB, 500)
    },
    Reel(
      "launch",
      region = null,
      setUp = {
        // The launch holds, getting the core, so the screen shows what follows.
        home(FakeLauncher(hold = CompletableDeferred()))
        press(Key.ButtonA)
        awaitNode("Play", hasTestTag("primary") and hasText("Play"))
        awaitFocused("primary")
      },
    ) {
      press(Key.ButtonA, 1600)
    },
  )
