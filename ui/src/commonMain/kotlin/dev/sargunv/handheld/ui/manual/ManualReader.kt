package dev.sargunv.handheld.ui.manual

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.Picture
import dev.sargunv.handheld.ui.labelled
import dev.sargunv.handheld.ui.places.AppState
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Where a [ManualReader] is in its manual: the page it shows, and whether it's zoomed to the page's
 * width. A screen that reads the manual with the controller calls [next], [previous], [toggleZoom]
 * and [scroll] from its actions; the reader itself answers touch. Keep one per manual to come back
 * to the same page.
 */
@Stable
class ManualReaderState(initialPage: Int = 0) {
  /** The page showing, from 0. */
  var page by mutableIntStateOf(initialPage)
    private set

  /** How many pages the manual has, or 0 until it's open. */
  var pageCount by mutableIntStateOf(0)
    private set

  /**
   * Notes that the manual is open with [count] pages, or closed for 0. A page past the end, kept
   * from a longer copy of the manual, becomes its last.
   */
  internal fun opened(count: Int) {
    pageCount = count
    if (count > 0) page = page.coerceIn(0, count - 1)
  }

  /** Whether the page fills the reader's width, and scrolls, rather than fitting whole. */
  var zoomed by mutableStateOf(false)
    private set

  internal val scrollState = ScrollState(0)

  /** Whether the manual is open, so there are pages to turn. */
  val isOpen: Boolean
    get() = pageCount > 0

  /** The page's place for the player, such as "3 of 24", once the manual is open. */
  val position: String?
    get() = if (isOpen) "${page + 1} of $pageCount" else null

  fun next() = turnTo(page + 1)

  fun previous() = turnTo(page - 1)

  fun toggleZoom() {
    zoomed = !zoomed
  }

  /** Scrolls a zoomed page by [pixels], down when positive. */
  suspend fun scroll(pixels: Float) {
    if (zoomed) scrollState.animateScrollBy(pixels)
  }

  private fun turnTo(target: Int) {
    if (!isOpen || target !in 0 until pageCount || target == page) return
    page = target
  }

  internal suspend fun onPageShown() = scrollState.scrollTo(0)
}

/** What the reader has of its manual. */
private sealed interface ManualState {
  data object Loading : ManualState

  data class Open(val document: ManualDocument) : ManualState

  data class Failed(val reason: String) : ManualState
}

/**
 * Reads [rom]'s manual, the PDF RomM keeps, a page at a time: the whole page, or zoomed to the
 * reader's width, where it scrolls. It downloads the manual through the signed-in client the first
 * time, and keeps it, so it opens offline after. Nothing in it takes focus: a screen turns its
 * pages with [reader] from the controller, and a tap on the reader's start or end half turns back
 * or on, and a double tap zooms, so it works on a touch-only screen too, such as the lower screen
 * during play. Every screen that reads the manual can embed it.
 *
 * @param reader where it is in the manual, which the caller keeps to share or restore it.
 */
@Composable
fun ManualReader(
  state: AppState,
  rom: Rom,
  reader: ManualReaderState,
  modifier: Modifier = Modifier,
) {
  val manual by
    produceState<ManualState>(ManualState.Loading, rom.id, rom.manualUrl) {
      value =
        try {
          val file = state.data.manuals.file(rom)
          if (file == null) ManualState.Failed("No manual") else ManualState.Open(open(file))
        } catch (e: RommException) {
          log.w(e) { "Downloading the manual of ROM ${rom.id} failed" }
          ManualState.Failed(labelled("Manual unavailable", e.message))
        } catch (e: IOException) {
          log.w(e) { "Opening the manual of ROM ${rom.id} failed" }
          ManualState.Failed("Manual unreadable")
        }
    }
  when (val shown = manual) {
    ManualState.Loading -> EmptyState("Downloading manual", modifier.testTag("manual:loading"))
    is ManualState.Failed -> EmptyState(shown.reason, modifier.testTag("manual:failed"))
    is ManualState.Open -> {
      DisposableEffect(shown.document) {
        reader.opened(shown.document.pageCount)
        onDispose {
          reader.opened(0)
          shown.document.close()
        }
      }
      ManualPages(shown.document, reader, modifier)
    }
  }
}

/** The page [reader] is at, fitted or zoomed, which taps turn and zoom. */
@Composable
private fun ManualPages(document: ManualDocument, reader: ManualReaderState, modifier: Modifier) {
  val current by rememberUpdatedState(reader)
  BoxWithConstraints(
    modifier.fillMaxSize().testTag("manual:page").pointerInput(Unit) {
      detectTapGestures(
        onDoubleTap = { current.toggleZoom() },
        onTap = { if (it.x < size.width / 2) current.previous() else current.next() },
      )
    },
    contentAlignment = Alignment.Center,
  ) {
    val page = reader.page.coerceIn(0, (document.pageCount - 1).coerceAtLeast(0))
    val zoomed = reader.zoomed
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    // The page draws at the pixels it shows at, so it's sharp at either zoom.
    val bitmap by
      produceState<ImageBitmap?>(null, document, page, zoomed, width, height) {
        val pixels =
          withContext(Dispatchers.IO) {
            val aspect = document.aspect(page)
            val shown = if (zoomed) width.toFloat() else minOf(width.toFloat(), height * aspect)
            shown.roundToInt().coerceIn(1, MaxPageWidth)
          }
        value = withContext(Dispatchers.IO) { document.render(page, pixels) }
        reader.onPageShown()
      }
    // The last page stays up while the next one draws, so turning doesn't flash.
    val shown = bitmap ?: return@BoxWithConstraints
    val description = "Page ${page + 1} of ${document.pageCount}"
    if (zoomed) {
      Box(Modifier.fillMaxSize().verticalScroll(reader.scrollState)) {
        Picture(shown, Modifier.fillMaxWidth(), description = description)
      }
    } else {
      Picture(shown, description = description)
    }
  }
}

/** The widest a page draws, so a zoomed page on a large screen stays a reasonable bitmap. */
private const val MaxPageWidth = 3000

/** Remembers a [ManualReaderState] that starts at the first page. */
@Composable fun rememberManualReaderState(): ManualReaderState = remember { ManualReaderState() }

private val log = Logger.withTag("ManualReader")

/**
 * Opens the manual at [file], off the main thread. Opening can't be interrupted, so when the reader
 * leaves while it runs, the document it opened is closed rather than left open.
 */
private suspend fun open(file: File): ManualDocument {
  var opened: ManualDocument? = null
  try {
    withContext(Dispatchers.IO) { opened = openManualDocument(file) }
  } catch (e: CancellationException) {
    opened?.close()
    throw e
  }
  return checkNotNull(opened)
}
