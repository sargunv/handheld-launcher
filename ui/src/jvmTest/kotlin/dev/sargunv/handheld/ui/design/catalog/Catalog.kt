package dev.sargunv.handheld.ui.design.catalog

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dev.sargunv.handheld.data.settings.InputSettings
import dev.sargunv.handheld.ui.design.DesignScreen
import dev.sargunv.handheld.ui.focus.FocusRoot
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.ActionInputRoot
import dev.sargunv.handheld.ui.input.HeldKeys
import java.io.File
import kotlin.math.ceil
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.EncodedImageFormat

/**
 * Renders the design system's catalog to PNGs in the directory given as the first argument: a sheet
 * of every component, and sample screens composed from them, in both themes at several screen
 * sizes. `mise run catalog` runs it.
 */
fun main(args: Array<String>) {
  val out = File(args.firstOrNull() ?: error("Pass the directory to write to"))
  out.mkdirs()
  // Covers load and decode on the thread that renders, as each frame asks for them, so every frame
  // draws what has loaded by then, and no decoding is left running when the catalog exits.
  SingletonImageLoader.setSafe {
    ImageLoader.Builder(it)
      .coroutineContext(Dispatchers.Unconfined)
      .mainCoroutineContext(Dispatchers.Unconfined)
      .build()
  }
  for (dark in listOf(true, false)) {
    val theme = if (dark) "dark" else "light"
    for ((width, height) in Sizes) {
      for (sample in Samples) {
        render(File(out, "${sample.name}-$theme-${width}x$height.png"), width, height) {
          CatalogScreen(dark, sample.initialFocus) { sample.content(this) }
        }
      }
    }
    renderSheet(File(out, "components-$theme.png"), dark)
  }
  println(out.absolutePath)
  // Coil's and Compose's threads would keep the JVM alive.
  exitProcess(0)
}

/**
 * The screen sizes the samples render at, in dp: the Thor's upper screen at its likely density, the
 * Steam Deck, a landscape phone, and the Thor's lower screen.
 */
private val Sizes = listOf(960 to 540, 1280 to 800, 800 to 360, 620 to 540)

private const val SheetWidth = 1280

/**
 * The height of the screen the sheet is measured on, in dp: tall enough that the design's metrics
 * are those of any taller screen, as the sheet's own is.
 */
private const val MeasureHeight = 800

/** Pixels per dp in the PNGs. */
private const val PixelDensity = 2f

/** A screen as the app has one, with input, focus and the design around [content]. */
@Composable
private fun CatalogScreen(
  dark: Boolean,
  initialFocus: String?,
  scale: Float? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  val heldKeys = remember { HeldKeys() }
  ActionInputRoot(InputSettings(), heldKeys) {
    FocusRoot {
      DesignScreen(dark = dark, scale = scale) {
        FocusScope(Modifier.fillMaxSize(), initialFocus = initialFocus, content = content)
      }
    }
  }
}

/** Renders the component sheet to [file], as tall as its content. */
private fun renderSheet(file: File, dark: Boolean) {
  // Laid out first without a height limit, the sheet measures its own height.
  var height = 0
  render(null, SheetWidth, MeasureHeight) {
    CatalogScreen(dark, ComponentsFocus, scale = 1f) {
      Box(
        Modifier.wrapContentHeight(Alignment.Top, unbounded = true).onSizeChanged {
          height = it.height
        },
      ) {
        ComponentSheet()
      }
    }
  }
  render(file, SheetWidth, ceil(height / PixelDensity).toInt()) {
    CatalogScreen(dark, ComponentsFocus, scale = 1f) { ComponentSheet() }
  }
}

/**
 * Renders [content] at [width] by [height] dp to [file], or only lays it out without one. It runs
 * the scene for a while first, so focus lands, covers load and the tint settles.
 */
private fun render(file: File?, width: Int, height: Int, content: @Composable () -> Unit) {
  val scene =
    ImageComposeScene(
      (width * PixelDensity).toInt(),
      (height * PixelDensity).toInt(),
      Density(PixelDensity),
      content = content,
    )
  try {
    var time = 0L
    repeat(Frames) {
      scene.render(time)
      time += FrameNanos
    }
    val image = scene.render(time)
    file?.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
  } finally {
    scene.close()
  }
}

private const val Frames = 24
private const val FrameNanos = 100_000_000L
