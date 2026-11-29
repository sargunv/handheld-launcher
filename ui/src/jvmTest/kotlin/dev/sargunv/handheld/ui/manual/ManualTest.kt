package dev.sargunv.handheld.ui.manual

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.ui.awaitTag
import dev.sargunv.handheld.ui.awaitText
import dev.sargunv.handheld.ui.fakeRomm
import dev.sargunv.handheld.ui.json
import dev.sargunv.handheld.ui.launchApp
import dev.sargunv.handheld.ui.page
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.platform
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
    press(Key.ButtonX)
    awaitTag("menu:manual")
    // Open with, then the manual.
    press(listOf(Key.DirectionDown, Key.ButtonA))
    awaitText("1 of 3")

    press(listOf(Key.DirectionRight, Key.ButtonR1))
    awaitText("3 of 3")
    // The last page is as far as it goes.
    press(Key.DirectionRight)
    onNodeWithTag("manual:position").assert(hasText("3 of 3"))
    press(Key.ButtonL1)
    awaitText("2 of 3")

    // Back on the game and in again, it's where it was, and it doesn't download again.
    press(Key.ButtonB)
    awaitText("Download")
    press(listOf(Key.ButtonX, Key.DirectionDown, Key.ButtonA))
    awaitText("2 of 3")
    assertEquals(1, manualDownloads.get())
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
