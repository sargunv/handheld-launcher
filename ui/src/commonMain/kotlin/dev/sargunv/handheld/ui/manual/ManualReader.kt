package dev.sargunv.handheld.ui.manual

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.manuals.Manuals
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.Picture
import dev.sargunv.handheld.ui.labelled
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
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

  // The readers that have the manual open now, such as one on each screen during play, or one
  // still drawing a page as the player came back to another. It stays open until the last leaves.
  private val holders = mutableSetOf<Any>()

  /**
   * Notes that [reader] has the manual open, with [count] pages. A page past the end, kept from a
   * longer copy of the manual, becomes its last.
   */
  internal fun open(reader: Any, count: Int) =
    synchronized(this) {
      holders += reader
      pageCount = count
      if (count > 0) page = page.coerceIn(0, count - 1)
    }

  /** Notes that [reader] closed the manual, which closes once no other reader has it open. */
  internal fun close(reader: Any) =
    synchronized(this) {
      holders -= reader
      if (holders.isEmpty()) pageCount = 0
    }

  /** Whether the page fills the reader's width, and scrolls, rather than fitting whole. */
  var zoomed by mutableStateOf(false)
    private set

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

  private fun turnTo(target: Int) {
    if (!isOpen || target !in 0 until pageCount || target == page) return
    page = target
  }
}

/**
 * A game's manual to read: [rom]'s, which [manuals] downloads and keeps, open at [reader]'s page.
 * Every screen that reads it during one sitting shares the one, so they show the same page.
 */
@Stable
class GameManual(
  val manuals: Manuals,
  val rom: Rom,
  val reader: ManualReaderState = ManualReaderState(),
)

/** [game]'s manual, when it's a game of the server that RomM has a manual for, or null. */
suspend fun HandheldData.manualOf(game: GameKey): GameManual? {
  val rom = (game as? GameKey.Romm)?.let { library.rom(it.romId) } ?: return null
  return if (rom.manualUrl != null) GameManual(manuals, rom) else null
}

/** What the reader shows of its manual. */
private sealed interface ManualView {
  data object Loading : ManualView

  /** Page [index] of [count], drawn as [bitmap]. */
  data class Page(val bitmap: ImageBitmap, val index: Int, val count: Int, val zoomed: Boolean) :
    ManualView

  data class Failed(val reason: String) : ManualView

  /** Past the last page. */
  data object End : ManualView
}

/** The page to draw, at the reader's size. */
private data class PageRequest(val index: Int, val zoomed: Boolean, val width: Int, val height: Int)

/**
 * Reads [manual], the PDF RomM keeps, a page at a time: the whole page, or zoomed to the reader's
 * width, where it scrolls. It downloads the manual through the signed-in client the first time, and
 * keeps it, so it opens offline after. Nothing in it takes focus: a screen turns its pages with the
 * manual's [ManualReaderState] from the controller, and a tap on the reader's start or end half
 * turns back or on, and a double tap zooms, so it works on a touch-only screen too, such as the
 * lower screen during play. Every screen that reads the manual can embed it.
 *
 * @param scroll where a zoomed page is scrolled to, which is this reader's own: two readers of the
 *   same manual share its page and zoom, but not their scroll, since their sizes differ. A screen
 *   that scrolls it from the controller passes its own. A new page starts at its top.
 */
@Composable
fun ManualReader(
  manual: GameManual,
  modifier: Modifier = Modifier,
  scroll: ScrollState = rememberScrollState(),
) {
  val reader by rememberUpdatedState(manual.reader)
  ManualPages(
    manual,
    ahead = 0,
    scroll,
    modifier.testTag("manual:page").pointerInput(Unit) {
      detectTapGestures(
        onDoubleTap = { reader.toggleZoom() },
        onTap = { if (it.x < size.width / 2) reader.previous() else reader.next() },
      )
    },
  )
}

/**
 * The page after the one [manual] is at, whole, which a tap turns to, as the facing page of an open
 * book. On the last page, it says so.
 */
@Composable
internal fun NextManualPage(manual: GameManual, modifier: Modifier = Modifier) {
  val reader by rememberUpdatedState(manual.reader)
  ManualPages(
    manual,
    ahead = 1,
    scroll = null,
    modifier.testTag("manual:next-page").pointerInput(Unit) {
      detectTapGestures { reader.next() }
    },
  )
}

/**
 * Draws [manual]'s page [ahead] of the one its reader is at. Only the reader at its page ([ahead]
 * 0) zooms, in [scroll], and tells the reader's state that the manual is open.
 */
@Composable
private fun ManualPages(manual: GameManual, ahead: Int, scroll: ScrollState?, modifier: Modifier) {
  val rom = manual.rom
  val reader = manual.reader
  BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val size by rememberUpdatedState(constraints.maxWidth to constraints.maxHeight)
    val view by
      produceState<ManualView>(
        ManualView.Loading,
        manual.manuals,
        rom.id,
        rom.manualUrl,
        reader,
        ahead,
      ) {
        val file =
          try {
            manual.manuals.file(rom)
          } catch (e: RommException) {
            log.w(e) { "Downloading the manual of ROM ${rom.id} failed" }
            value = ManualView.Failed(labelled("Manual unavailable", e.message))
            return@produceState
          } catch (e: IOException) {
            // The download came but couldn't be kept.
            log.w(e) { "Keeping the manual of ROM ${rom.id} failed" }
            value = ManualView.Failed(labelled("Manual unavailable", e.message))
            return@produceState
          }
        if (file == null) {
          value = ManualView.Failed("No manual")
          return@produceState
        }
        try {
          read(file, reader, ahead, { size }) { value = it }
        } catch (e: IOException) {
          log.w(e) { "Opening the manual of ROM ${rom.id} failed" }
          value = ManualView.Failed("Manual unreadable")
        }
      }
    when (val shown = view) {
      ManualView.Loading -> EmptyState("Downloading manual", Modifier.testTag("manual:loading"))
      is ManualView.Failed -> EmptyState(shown.reason, Modifier.testTag("manual:failed"))
      ManualView.End -> EmptyState("Last page")
      is ManualView.Page -> {
        // A new page starts at its top.
        if (scroll != null) LaunchedEffect(shown.index) { scroll.scrollTo(0) }
        val description = "Page ${shown.index + 1} of ${shown.count}"
        if (shown.zoomed && scroll != null) {
          Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Picture(shown.bitmap, Modifier.fillMaxWidth(), description = description)
          }
        } else {
          Picture(shown.bitmap, description = description)
        }
      }
    }
  }
}

/**
 * Opens the PDF [file] and draws the page [ahead] of the one [reader] is at, at the reader's
 * [size], each time either changes, until it's cancelled, then closes it. The document never leaves
 * this call: it opens, draws one page at a time and closes in the one coroutine, so it's never
 * drawn from once closed, and a reader that leaves while it opens still closes it.
 */
private suspend fun read(
  file: File,
  reader: ManualReaderState,
  ahead: Int,
  size: () -> Pair<Int, Int>,
  show: (ManualView) -> Unit,
) =
  withContext(Dispatchers.IO) {
    openManualDocument(file).use { document ->
      // A page ahead is beside the reader that holds the manual open.
      val holder = Any().takeIf { ahead == 0 }
      holder?.let { reader.open(it, document.pageCount) }
      try {
        snapshotFlow {
          val (width, height) = size()
          PageRequest(reader.page + ahead, reader.zoomed && ahead == 0, width, height)
        }
          .distinctUntilChanged()
          .collect { (index, zoomed, width, height) ->
            if (index >= document.pageCount) {
              show(ManualView.End)
              return@collect
            }
            // The page draws at the pixels it shows at, so it's sharp at either zoom.
            val aspect = document.aspect(index)
            val shown = if (zoomed) width.toFloat() else minOf(width.toFloat(), height * aspect)
            val pixels = shown.roundToInt().coerceIn(1, MaxPageWidth)
            // The last page stays up while the next one draws, so turning doesn't flash.
            show(ManualView.Page(document.render(index, pixels), index, document.pageCount, zoomed))
          }
      } finally {
        holder?.let(reader::close)
      }
    }
  }

/** The widest a page draws, so a zoomed page on a large screen stays a reasonable bitmap. */
private const val MaxPageWidth = 3000

private val log = Logger.withTag("ManualReader")
