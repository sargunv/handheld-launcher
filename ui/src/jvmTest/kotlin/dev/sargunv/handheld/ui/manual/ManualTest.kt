package dev.sargunv.handheld.ui.manual

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.Vault
import dev.sargunv.handheld.data.auth.RommCredentials
import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.ui.TestServer
import dev.sargunv.handheld.ui.assertFocused
import dev.sargunv.handheld.ui.awaitFocused
import dev.sargunv.handheld.ui.awaitTag
import dev.sargunv.handheld.ui.awaitText
import dev.sargunv.handheld.ui.fakeRomm
import dev.sargunv.handheld.ui.focus.FocusRoot
import dev.sargunv.handheld.ui.input.TestActionInputRoot
import dev.sargunv.handheld.ui.json
import dev.sargunv.handheld.ui.launchApp
import dev.sargunv.handheld.ui.page
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.platform
import dev.sargunv.handheld.ui.play.GameAchievements
import dev.sargunv.handheld.ui.play.PlayLowerContent
import dev.sargunv.handheld.ui.play.QuickMenu
import dev.sargunv.handheld.ui.play.QuickMenuSession
import dev.sargunv.handheld.ui.play.QuickMenuState
import dev.sargunv.handheld.ui.play.StateSlot
import dev.sargunv.handheld.ui.press
import dev.sargunv.handheld.ui.rom
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalTestApi::class)
class ManualTest {
  private val temp = TemporaryFolder().apply { create() }

  @AfterTest fun cleanUp() = temp.delete()

  private val manualDownloads = AtomicInteger()

  /** A server with one game, whose manual is a PDF of three pages. */
  private val server = fakeRomm { path, _ ->
    when (path) {
      "platforms" -> json("[${platform()}]")
      "roms" -> json(page(listOf(WithManual)))
      "roms/identifiers" -> json("[1]")
      "collections",
      "collections/smart" -> json("[]")
      "/assets/romm/resources/roms/1/1/manual/1.pdf" -> {
        manualDownloads.incrementAndGet()
        respond(pdf(pages = 3), HttpStatusCode.OK)
      }
      else -> respondError(HttpStatusCode.NotFound)
    }
  }

  @Test
  fun readsTheManualFromTheGamesMenuAndComesBackToTheSamePage() = runComposeUiTest {
    launchApp(temp, server, open = OpenTarget.Game(1))
    awaitText("Download")
    // The menu opens from the page's focus, which lands after the page shows.
    awaitFocused("primary")
    press(Key.ButtonX)
    awaitTag("menu:manual")
    // Open with, then the manual.
    press(listOf(Key.DirectionDown, Key.ButtonA))
    awaitText("1 of 3")

    // A swipe turns the page, as the controller does.
    onNodeWithTag("manual:page").performTouchInput { swipeLeft() }
    awaitText("2 of 3")
    press(Key.ButtonR1)
    awaitText("3 of 3")
    // The last page is as far as it goes.
    press(Key.DirectionRight)
    onNodeWithTag("manual:position").assert(hasText("Page 3 of 3"))
    press(Key.ButtonL1)
    awaitText("2 of 3")

    // Back on the game and in again, it's where it was, and it doesn't download again.
    press(Key.ButtonB)
    awaitFocused("primary")
    press(listOf(Key.ButtonX, Key.DirectionDown, Key.ButtonA))
    awaitText("2 of 3")
    assertEquals(1, manualDownloads.get())
  }

  /** Opens the game's manual from its menu, at its first page. */
  private fun ComposeUiTest.openManual() {
    launchApp(temp, server, open = OpenTarget.Game(1))
    awaitText("Download")
    awaitFocused("primary")
    press(Key.ButtonX)
    awaitTag("menu:manual")
    press(listOf(Key.DirectionDown, Key.ButtonA))
    awaitText("1 of 3")
  }

  @Test
  fun aPinchZoomsInOnThePageWithoutTurningIt() = runComposeUiTest {
    openManual()
    val sheet = onNodeWithContentDescription("Page 1 of 3")
    val before = sheet.fetchSemanticsNode().boundsInRoot
    onNodeWithTag("manual:page").performTouchInput {
      pinch(
        center - Offset(10f, 0f),
        center - Offset(80f, 0f),
        center + Offset(10f, 0f),
        center + Offset(80f, 0f),
      )
    }
    waitForIdle()
    assertTrue(sheet.fetchSemanticsNode().boundsInRoot.width > before.width * 2)
    onNodeWithTag("manual:position").assert(hasText("Page 1 of 3"))
  }

  @Test
  fun aScreenReaderTurnsThePagesOnTheTrack() = runComposeUiTest {
    openManual()
    val track = onNodeWithTag("manual:track")
    track.assert(
      SemanticsMatcher.expectValue(
        SemanticsProperties.ProgressBarRangeInfo,
        ProgressBarRangeInfo(0f, 0f..2f, steps = 1),
      ),
    )
    track.performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
    awaitText("3 of 3")
  }

  @Test
  fun theQuickMenuReadsTheManualOnTheLowerScreensPage() = runComposeUiTest {
    setContent {
      val scope = rememberCoroutineScope()
      val data = remember {
        val dir = temp.newFolder()
        HandheldData(
          credentials = Vault.InMemory(RommCredentials(TestServer, "rmm_token", 1, "player")),
          library = LibraryCache.open(path = null),
          dataDir = dir,
          cacheDir = dir,
          settingsFile = dir.resolve("settings.json"),
          storage = { emptyList() },
          scope = scope,
          engine = server(),
        )
      }
      val manual by
        produceState<GameManual?>(null) {
          data.romm.sync.first { it.isDone }
          value = data.manualOf(GameKey.Romm(1))
        }
      val menu = remember { QuickMenuState(Playing, scope).also { it.open() } }
      TestActionInputRoot {
        FocusRoot {
          Column {
            QuickMenu(menu, Modifier.weight(1f), manual = manual)
            PlayLowerContent("Game 1", null, null, manual, null, true, false, {}, {})
          }
        }
      }
    }
    awaitTag("quick:manual")
    // Resume, Save state, Load state, Fast forward, then the manual.
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionDown))
    press(Key.ButtonA)
    awaitText("1 of 3")
    press(Key.ButtonR1)
    awaitText("2 of 3")
    // The lower screen beside the game is on the same page.
    awaitText("Page 2 of 3")

    // Back comes back to the menu, on the manual.
    press(Key.ButtonB)
    assertFocused("quick:manual")
    // The lower screen still has the manual open.
    awaitText("Page 2 of 3")
  }

  private fun pdf(pages: Int): ByteArray =
    PDDocument().use { document ->
      repeat(pages) { document.addPage(PDPage()) }
      ByteArrayOutputStream().also(document::save).toByteArray()
    }

  private companion object {
    val WithManual =
      rom(1)
        .replace(
          "\"url_cover\": \"\",",
          "\"url_cover\": \"\", \"has_manual\": true, \"path_manual\": \"roms/1/1/manual/1.pdf\",",
        )
  }
}

/** A game in the built-in session, as far as the quick menu needs one. */
private object Playing : QuickMenuSession {
  override val title = "Game 1"
  override val hardcore = false
  override val achievementsOn = false
  override val settings = MutableStateFlow(Settings())

  override fun updateSettings(change: (Settings) -> Settings) = settings.update(change)

  override suspend fun slots() = (1..6).map { StateSlot(it) }

  override suspend fun saveState(slot: Int): String? = null

  override suspend fun loadState(slot: Int): String? = null

  override fun setFastForward(on: Boolean) {}

  override suspend fun achievements() = GameAchievements.Off

  override fun resume() {}

  override fun quit() {}
}
