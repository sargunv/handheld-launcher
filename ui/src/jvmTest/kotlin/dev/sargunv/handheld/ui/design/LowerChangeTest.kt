@file:OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)

package dev.sargunv.handheld.ui.design

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation

/** As focus moves on the lower screen, a game's page never shows another game's screenshot. */
class LowerChangeTest {
  private val red = File.createTempFile("handheld-red", ".png")

  @BeforeTest
  fun images() {
    val image = BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB)
    image.graphics.apply {
      color = Color.RED
      fillRect(0, 0, 40, 30)
    }
    ImageIO.write(image, "png", red)
    SingletonImageLoader.setUnsafe(
      ImageLoader.Builder(PlatformContext.INSTANCE)
        .components { add(Screenshots(red)) }
        .diskCache(null)
        .coroutineContext(Dispatchers.Unconfined)
        .mainCoroutineContext(Dispatchers.Unconfined)
        .build(),
    )
  }

  @AfterTest
  fun cleanUp() {
    SingletonImageLoader.reset()
    red.delete()
  }

  @Test
  fun theNextGameShowsItsCoverWhileItsScreenshotLoads() = runComposeUiTest {
    var game by mutableIntStateOf(0)
    setContent {
      DesignScreen {
        LowerChange(game) {
          LowerPage {
            ScreenSlot(Screenshot[game], CoverArt("Game $game", platform = null, platformName = ""))
          }
        }
      }
    }
    waitForIdle()
    check(redShare() > 0.3f) { "The first game's screenshot didn't show" }
    // The next game's screenshot never comes, so its cover stands in once the change is over.
    game = 1
    mainClock.advanceTimeBy(1_000)
    val share = redShare()
    if (share > 0f) fail("The next game's page shows the last one's screenshot (${share * 100}%)")
  }

  /** How much of the screen is the first game's screenshot. */
  private fun androidx.compose.ui.test.ComposeUiTest.redShare(): Float {
    val pixels = onRoot().captureToImage().toPixelMap()
    var reds = 0
    for (y in 0 until pixels.height) {
      for (x in 0 until pixels.width) {
        val c = pixels[x, y]
        if (c.red > 0.9f && c.green < 0.1f && c.blue < 0.1f) reds++
      }
    }
    return reds.toFloat() / (pixels.width * pixels.height)
  }

  /** Serves the first game's screenshot at once, and never the second's. */
  private class Screenshots(private val red: File) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
      when (chain.request.data) {
        Screenshot[0] -> chain.withRequest(chain.request.newBuilder().data(red).build()).proceed()
        Screenshot[1] -> awaitCancellation()
        else -> chain.proceed()
      }
  }

  private companion object {
    val Screenshot = listOf("test:screenshot-0", "test:screenshot-1")
  }
}
