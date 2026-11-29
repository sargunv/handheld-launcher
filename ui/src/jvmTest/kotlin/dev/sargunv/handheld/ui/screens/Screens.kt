@file:OptIn(ExperimentalTestApi::class)

package dev.sargunv.handheld.ui.screens

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import dev.sargunv.handheld.ui.design.catalog.fakeFrame
import dev.sargunv.handheld.ui.dualscreen.DualScreenLayout
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image

/**
 * Renders every screen of the app, in its main states, to PNGs in the directory given as the first
 * argument, with a `manifest.json` that lists them. `mise run screens` runs it.
 *
 * Each state renders in light and dark: its upper screen at 960x540 and 800x360 dp, and its lower
 * screen at 620x540 dp. With `--frame`, it also renders both screens together, as the development
 * frame shows them. `--only=<prefix>,...` renders only the states whose name starts with one.
 *
 * The app runs as in the UI tests, on a fake RomM server with [FakeLibrary] on it, so nothing
 * leaves the process. Each render waits for what its state needs to show, and for the app to be
 * idle, but never for a fixed time. A state that doesn't get there fails the run, and leaves what
 * showed instead as `failed-<state>-<size>.png`.
 */
fun main(args: Array<String>) {
  val out =
    File(args.firstOrNull { !it.startsWith("--") } ?: error("Pass the directory to write to"))
  out.mkdirs()
  val frame = "--frame" in args
  val only = args.find { it.startsWith("--only=") }?.removePrefix("--only=")?.split(',')
  installImageLoader()
  val shots = Shots.filter { shot -> only == null || only.any { shot.name.startsWith(it) } }
  if (shots.isEmpty()) error("No screens match ${only.orEmpty()}")
  val rendered = mutableListOf<Rendered>()
  val failed = mutableListOf<String>()
  for (shot in shots) {
    for (size in ScreenSize.entries) {
      if (!size.applies(shot)) continue
      val label = "${shot.name} at ${size.label}"
      System.err.println("Rendering $label")
      try {
        rendered += render(shot, size, out, frame)
      } catch (e: Throwable) {
        failed += label
        System.err.println("Rendering $label failed: $e")
        e.printStackTrace()
      }
    }
  }
  File(out, "manifest.json").writeText(manifest(rendered))
  println(out.absolutePath)
  if (failed.isNotEmpty()) System.err.println("Failed: ${failed.joinToString()}")
  // Coil's and Compose's threads would keep the JVM alive.
  exitProcess(if (failed.isEmpty()) 0 else 1)
}

/** A state of a screen to render: [drive] shows it, then waits until it's ready. */
internal class Shot(
  val screen: String,
  val state: String,
  /** Whether the upper screen shows the state. During play, only the lower screen does. */
  val upper: Boolean = true,
  /** Whether the lower screen shows the state. */
  val lower: Boolean = true,
  val drive: Stage.() -> Unit,
) {
  val name = "$screen-$state"
}

/**
 * The sizes the screens render at. [Large] renders both screens in the development frame, which
 * lays each out at the AYN Thor's size: at two pixels a dp, 960x540 over 620x540. [Small] renders
 * the upper screen alone, as on a device with one screen.
 */
internal enum class ScreenSize(val layout: DualScreenLayout, val width: Int, val height: Int) {
  Large(DualScreenLayout.Frame, 1920, 1080 + 45 + 1080),
  Small(DualScreenLayout.Single, 1600, 720);

  val label: String
    get() = if (layout == DualScreenLayout.Frame) "960x540" else "${width / 2}x${height / 2}"

  fun applies(shot: Shot) = this == Large || shot.upper
}

/** A PNG written: its file, what it shows, and which screen. */
private class Rendered(
  val file: String,
  val shot: Shot,
  val theme: String,
  val size: String,
  val kind: String,
)

/** Pixels per dp in the PNGs. */
private const val PixelDensity = 2f

/** The regions of a [ScreenSize.Large] render, in pixels: the upper and the lower screen. */
private val UpperRegion = IRect.makeXYWH(0, 0, 1920, 1080)
private val LowerRegion = IRect.makeXYWH((1920 - 1240) / 2, 1080 + 45, 1240, 1080)

/** Renders [shot] at [size], in both themes, to [out]. */
private fun render(shot: Shot, size: ScreenSize, out: File, frame: Boolean): List<Rendered> {
  val rendered = mutableListOf<Rendered>()
  val temp = Files.createTempDirectory("handheld-screens").toFile()
  var stage: Stage? = null
  try {
    runSkikoComposeUiTest(
      Size(size.width.toFloat(), size.height.toFloat()),
      Density(PixelDensity),
      testTimeout = 5.minutes,
    ) {
      try {
        shot.drive(Stage(this, size.layout, temp).also { stage = it })
      } catch (e: Throwable) {
        // What showed when it failed, to see why.
        write(captureToImage(), null, File(out, "failed-${shot.name}-${size.label}.png"))
        throw e
      }
      for (dark in listOf(false, true)) {
        stage!!.dark = dark
        waitForIdle()
        val image = captureToImage()
        val theme = if (dark) "dark" else "light"
        fun save(kind: String, label: String, region: IRect?) {
          val name = "${shot.name}-$theme-$label.png"
          write(image, region, File(out, name))
          rendered += Rendered(name, shot, theme, label, kind)
        }
        when (size) {
          ScreenSize.Small -> save("upper", size.label, null)
          ScreenSize.Large -> {
            if (shot.upper) save("upper", "960x540", UpperRegion)
            if (shot.lower) save("lower", "620x540", LowerRegion)
            if (frame) save("frame", "frame", null)
          }
        }
      }
    }
  } finally {
    // Once the app has gone, so what it runs there, such as a download, stops with it.
    stage?.close()
    temp.deleteRecursively()
  }
  return rendered
}

/** Writes [region] of [image], or all of it, to [file] as a PNG. */
private fun write(image: ImageBitmap, region: IRect?, file: File) {
  val whole = image.asSkiaBitmap()
  val part =
    if (region == null) whole
    else Bitmap().also { check(whole.extractSubset(it, region)) { "Can't crop to $region" } }
  file.writeBytes(Image.makeFromBitmap(part).encodeToData(EncodedImageFormat.PNG)!!.bytes)
}

private fun manifest(rendered: List<Rendered>): String =
  rendered.joinToString(",\n", prefix = "[\n", postfix = "\n]\n") {
    """  {"file": ${quote(it.file)}, "screen": ${quote(it.shot.screen)}, """ +
      """"state": ${quote(it.shot.state)}, "theme": "${it.theme}", "size": "${it.size}", """ +
      """"display": "${it.kind}"}"""
  }

/**
 * Makes images load and decode on the thread that renders, as each frame asks for them, so a frame
 * draws every image that's there once the app is idle. Images come from the fake server's assets,
 * which are the catalog's covers and platform pictures, and screenshots made for the games; nothing
 * goes to the network.
 */
internal fun installImageLoader() {
  val assets = Files.createTempDirectory("handheld-screens-assets").toFile()
  Runtime.getRuntime().addShutdownHook(Thread { assets.deleteRecursively() })
  SingletonImageLoader.setUnsafe(
    ImageLoader.Builder(PlatformContext.INSTANCE)
      .components { add(FakeAssets(assets)) }
      .diskCache(null)
      .coroutineContext(Dispatchers.Unconfined)
      .mainCoroutineContext(Dispatchers.Unconfined)
      .build(),
  )
}

/** Serves the fake server's assets from files, and fails any other request for an image by URL. */
private class FakeAssets(private val screenshots: File) : Interceptor {
  override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
    val url = chain.request.data as? String ?: return chain.proceed()
    if (!url.startsWith("http")) return chain.proceed()
    val file =
      assetFile(url.removePrefix(AssetsUrl))
        ?: return ErrorResult(null, chain.request, FileNotFoundException(url))
    return chain.withRequest(chain.request.newBuilder().data(file).build()).proceed()
  }

  /** The file for the asset at [path] below the assets, or null for none. */
  private fun assetFile(path: String): File? {
    val name = path.substringAfterLast('/')
    return when (path.substringBeforeLast('/')) {
      CoversPath.removePrefix("assets/") ->
        javaClass.classLoader.getResource("catalog/$name")?.let { File(it.toURI()) }
      PlatformsPath.removePrefix("assets/") ->
        javaClass.classLoader.getResource("catalog/platforms/$name")?.let { File(it.toURI()) }
      ScreenshotsPath.removePrefix("assets/") ->
        File(screenshots, name).takeIf { it.exists() } ?: screenshot(name)
      else -> null
    }
  }

  /** Makes the screenshot [name], `<rom id>-<n>.png`, a frame of a made-up game. */
  private fun screenshot(name: String): File {
    val seed = name.removeSuffix(".png").substringAfterLast('-').toInt()
    val image = Image.makeFromBitmap(fakeFrame(seed).asSkiaBitmap())
    return File(screenshots, name).apply {
      writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }
  }
}
