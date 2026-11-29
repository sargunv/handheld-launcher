package dev.sargunv.handheld.ui.search

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.ui.assertFocused
import dev.sargunv.handheld.ui.awaitTag
import dev.sargunv.handheld.ui.awaitText
import dev.sargunv.handheld.ui.dualscreen.DualScreenLayout
import dev.sargunv.handheld.ui.fakeRomm
import dev.sargunv.handheld.ui.json
import dev.sargunv.handheld.ui.launchApp
import dev.sargunv.handheld.ui.page
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.places.Place
import dev.sargunv.handheld.ui.platform
import dev.sargunv.handheld.ui.press
import dev.sargunv.handheld.ui.rom
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import org.junit.rules.TemporaryFolder

/**
 * Search. The server has two Zelda games and Metroid on the Game Boy, and the device has a local
 * game, Zelda Hack.gb.
 */
@OptIn(ExperimentalTestApi::class)
class SearchTest {
  private val temp = TemporaryFolder().apply { create() }

  private val storage = temp.newFolder()

  @AfterTest fun cleanUp() = temp.delete()

  private val server = fakeRomm { path, _ ->
    json(
      when (path) {
        "platforms" -> "[${platform(roms = 3)}]"
        "roms" ->
          page(
            listOf(
              rom(1, "The Legend of Zelda: Link's Awakening"),
              rom(2, "Zelda II"),
              rom(3, "Metroid II"),
            ),
          )
        "roms/identifiers" -> "[1, 2, 3]"
        "collections",
        "collections/smart" -> "[]"
        else -> return@fakeRomm respondError(HttpStatusCode.NotFound)
      },
    )
  }

  private fun ComposeUiTest.launch(open: OpenTarget? = OpenTarget.AtPlace(Place.Downloads)) {
    File(storage, "ROMs/gb/Zelda Hack.gb").apply {
      parentFile.mkdirs()
      writeText("hack")
    }
    launchApp(
      temp,
      server,
      storage = listOf(StorageTarget(storage.path, "Test storage")),
      open = open,
      layout = DualScreenLayout.Separate,
    )
  }

  /** Types [text] into Search's entry, which edits as Search opens. */
  private fun ComposeUiTest.type(text: String) {
    waitUntil(timeoutMillis = 5_000) {
      onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
    }
    onNode(hasSetTextAction()).performTextReplacement(text)
    waitForIdle()
  }

  @Test
  fun yOpensSearchAndBackLeavesIt() = runComposeUiTest {
    launch()
    awaitTag("place:Downloads")
    press(Key.ButtonY)
    awaitText("Search by title")
    onNode(hasText("Search") and isHeading()).assertExists()
    // Y again goes back to the entry, rather than stacking another search.
    press(listOf(Key.ButtonB, Key.ButtonY, Key.ButtonB))
    awaitTag("place:Downloads")
  }

  @Test
  fun findsTheServersGamesAndTheLocalOnesAsThePlayerTypes() = runComposeUiTest {
    launch()
    awaitTag("place:Downloads")
    press(Key.ButtonY)
    type("zel")
    awaitTag("game:2")
    awaitTag("game:1")
    awaitTag("game:local:${File(storage, "ROMs/gb/Zelda Hack.gb").path}")
    onNodeWithTag("game:3").assertDoesNotExist()
    type("metroid")
    awaitTag("game:3")
    onNodeWithTag("game:1").assertDoesNotExist()
    type("castlevania")
    awaitText("No matches")
  }

  @Test
  fun aOpensAGameAndXItsMenu() = runComposeUiTest {
    launch()
    awaitTag("place:Downloads")
    press(Key.ButtonY)
    type("metroid")
    awaitTag("game:3")
    // Back stops typing, and Down goes to the results.
    press(listOf(Key.ButtonB, Key.DirectionDown))
    assertFocused("game:3")
    press(Key.ButtonX)
    assertFocused("menu:game-page")
    press(listOf(Key.ButtonB, Key.ButtonA))
    awaitTag("primary")
    onNodeWithText("Metroid II").assert(isHeading())
    // Back returns to the results, with the search kept.
    press(Key.ButtonB)
    assertFocused("game:3")
  }
}
