package dev.sargunv.handheld.ui.manual

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.toSize
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.manuals.Manuals
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.ManualSheet
import dev.sargunv.handheld.ui.labelled
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Where a [ManualReader] is in its manual: the page it shows, and whether it's zoomed to the page's
 * width. A screen that reads the manual with the controller calls [next], [previous], [toggleZoom]
 * and [ManualScroll.scrollBy] from its actions; the reader itself answers touch. Keep one per
 * manual to come back to the same page.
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

  /** Turns to page [target], from 0, when the manual has it. */
  fun turnTo(target: Int) {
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

/**
 * Where each zoomed page of one [ManualReader] is scrolled to. Two readers of the same manual share
 * its page and zoom, but not their scroll, since their sizes differ, so each has its own. A page
 * starts at its top each time it comes into view.
 */
@Stable
class ManualScroll {
  private val pages = mutableMapOf<Int, ScrollState>()

  internal fun show(page: Int, scroll: ScrollState) {
    pages[page] = scroll
  }

  internal fun hide(page: Int, scroll: ScrollState) {
    pages.remove(page, scroll)
  }

  /** Scrolls [page], when it's zoomed and in view, by [pixels], down when positive. */
  suspend fun scrollBy(page: Int, pixels: Float) {
    pages[page]?.animateScrollBy(pixels)
  }
}

/** What the reader shows of its manual. */
private sealed interface ManualView {
  data object Loading : ManualView

  /** The manual is open, at [count] pages, with the [pages] near the reader's drawn. */
  data class Open(val count: Int, val pages: Map<Int, DrawnPage>) : ManualView

  data class Failed(val reason: String) : ManualView
}

/**
 * A page of [aspect], to show [pixels] wide, as [bitmap] once it's drawn. Until it's [sharp], the
 * bitmap is the page drawn at another size, which stands in while it draws again.
 */
private data class DrawnPage(
  val aspect: Float,
  val pixels: Int,
  val bitmap: ImageBitmap?,
  val sharp: Boolean,
)

/** The page a turn from elsewhere is sliding the pages to, if any. */
private class TurnInFlight {
  var page: Int? = null
}

/** The pages to draw: those around [page], at the reader's size. */
private data class PageRequest(val page: Int, val zoomed: Boolean, val width: Int, val height: Int)

/**
 * Reads [manual], the PDF RomM keeps, a page at a time: the whole page, fitted to the reader with
 * no margin, or zoomed to the reader's width, where it scrolls. The pages lie side by side, so a
 * swipe turns them, with the page following the finger and the next coming in beside it, and a turn
 * from anywhere else, such as the controller, slides the same way. A tap on the reader's start or
 * end half turns back or on, a double tap zooms, and a pinch zooms in further, so it works on a
 * touch-only screen too, such as the lower screen during play.
 *
 * It downloads the manual through the signed-in client the first time, and keeps it, so it opens
 * offline after. Nothing in it takes focus: a screen turns its pages with the manual's
 * [ManualReaderState] from the controller, and scrolls a zoomed page with [scroll].
 */
@Composable
fun ManualReader(
  manual: GameManual,
  modifier: Modifier = Modifier,
  scroll: ManualScroll = remember { ManualScroll() },
) {
  val rom = manual.rom
  val reader = manual.reader
  val turns by rememberUpdatedState(reader)
  BoxWithConstraints(
    modifier.fillMaxSize().testTag("manual:page").pointerInput(Unit) {
      detectTapGestures(
        onDoubleTap = { turns.toggleZoom() },
        onTap = { if (it.x < size.width / 2) turns.previous() else turns.next() },
      )
    },
    contentAlignment = Alignment.Center,
  ) {
    val size by rememberUpdatedState(constraints.maxWidth to constraints.maxHeight)
    val view by
      produceState<ManualView>(ManualView.Loading, manual.manuals, rom.id, rom.manualUrl, reader) {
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
          read(file, reader, { size }) { value = it }
        } catch (e: IOException) {
          log.w(e) { "Opening the manual of ROM ${rom.id} failed" }
          value = ManualView.Failed("Manual unreadable")
        }
      }
    when (val shown = view) {
      ManualView.Loading -> EmptyState("Downloading manual", Modifier.testTag("manual:loading"))
      is ManualView.Failed -> EmptyState(shown.reason, Modifier.testTag("manual:failed"))
      is ManualView.Open -> Pages(reader, shown, scroll)
    }
  }
}

/** [view]'s pages side by side, at [reader]'s page. */
@Composable
private fun Pages(reader: ManualReaderState, view: ManualView.Open, scroll: ManualScroll) {
  val pager = rememberPagerState(initialPage = reader.page) { view.count }
  // The page a turn from elsewhere is sliding to, until it gets there or a swipe takes over.
  val turning = remember(pager, reader) { TurnInFlight() }
  // A turn from anywhere else, such as the controller or the other screen, slides to the page.
  LaunchedEffect(pager, reader) {
    snapshotFlow { reader.page }
      .collectLatest { page ->
        turning.page = page
        try {
          // A slide cut short can leave the pages between two, at the page asked for or not.
          if (pager.currentPage != page || pager.currentPageOffsetFraction != 0f) {
            pager.animateScrollToPage(page)
          }
        } finally {
          // A newer turn keeps its own; otherwise the slide is over, arrived or taken by a swipe.
          if (reader.page == page) turning.page = null
        }
      }
  }
  // Wherever the pages come to rest by any other means, a swipe or an accessibility service's page
  // action, the reader turns there. A turn from elsewhere still sliding wins over where the pages
  // rest on the way.
  LaunchedEffect(pager, reader) {
    snapshotFlow { pager.settledPage }.collect { if (turning.page == null) reader.turnTo(it) }
  }
  HorizontalPager(pager, Modifier.fillMaxSize(), key = { it }) { index ->
    val page = view.pages[index]
    if (page != null) {
      PageAt(index, view.count, page, reader.zoomed, scroll)
    }
  }
}

/**
 * Page [index] of [count], fitted whole or [zoomed] to the width, where it scrolls. Either way, a
 * pinch zooms in further, about the fingers, and a finger then pans the page. Panned to its side, a
 * swipe on toward it turns the page, as it does unzoomed. A tap still turns the page, and a double
 * tap toggles the zoom to the width, each of which leaves the pinch.
 */
@Composable
private fun PageAt(index: Int, count: Int, page: DrawnPage, zoomed: Boolean, scroll: ManualScroll) {
  val description = "Page ${index + 1} of $count"
  val pinch = remember(zoomed) { Pinch() }
  val transform = rememberTransformableState { centroid, zoom, pan, _ ->
    pinch.transform(centroid, zoom, pan)
  }
  val pinchable =
    Modifier.fillMaxSize()
      .onSizeChanged { pinch.size = it.toSize() }
      .transformable(transform, canPan = pinch::canPan)
      // Zoomed in, the page stays within its own place as it slides past its neighbors.
      .clipToBounds()
      .graphicsLayer {
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = pinch.scale
        scaleY = pinch.scale
        translationX = pinch.offset.x
        translationY = pinch.offset.y
      }
  if (zoomed) {
    // Not saved with the page, so a page turned back to starts at its top again.
    val pageScroll = remember { ScrollState(0) }
    DisposableEffect(scroll, index, pageScroll) {
      scroll.show(index, pageScroll)
      onDispose { scroll.hide(index, pageScroll) }
    }
    Box(pinchable.verticalScroll(pageScroll)) {
      ManualSheet(page.bitmap, page.aspect, Modifier.fillMaxWidth(), description)
    }
  } else {
    Box(pinchable, contentAlignment = Alignment.Center) {
      ManualSheet(page.bitmap, page.aspect, description = description)
    }
  }
}

/**
 * How far a pinch has zoomed a page of [size] past where it rests, from 1 to [MaxPinch], and how
 * far its top left [offset] has panned, so the page always covers its place.
 */
@Stable
private class Pinch {
  var scale by mutableFloatStateOf(1f)
    private set

  var offset by mutableStateOf(Offset.Zero)
    private set

  var size = Size.Zero

  /** Zooms by [zoom] about [centroid], where the fingers are, and pans by [pan]. */
  fun transform(centroid: Offset, zoom: Float, pan: Offset) {
    val next = (scale * zoom).coerceIn(1f, MaxPinch)
    val moved = centroid - (centroid - offset) * (next / scale) + pan
    scale = next
    offset =
      Offset(
        moved.x.coerceIn(size.width * (1 - next), 0f),
        moved.y.coerceIn(size.height * (1 - next), 0f),
      )
  }

  /**
   * Whether a drag of [pan] pans the page rather than turning it: zoomed in, along the page, or
   * across it toward a side that isn't showing yet.
   */
  fun canPan(pan: Offset): Boolean =
    when {
      scale <= 1f -> false
      abs(pan.y) > abs(pan.x) -> true
      pan.x > 0 -> offset.x < 0f
      else -> offset.x > size.width * (1 - scale)
    }
}

/** The furthest a pinch zooms in, past where the page rests. */
private const val MaxPinch = 4f

/**
 * Opens the PDF [file] and draws the page [reader] is at and the pages either side of it, at the
 * reader's [size], each time either changes, until it's cancelled, then closes it. The page itself
 * draws first, then the next, then the one before. The document never leaves this call: it opens,
 * draws one page at a time and closes in the one coroutine, so it's never drawn from once closed,
 * and a reader that leaves while it opens still closes it.
 */
private suspend fun read(
  file: File,
  reader: ManualReaderState,
  size: () -> Pair<Int, Int>,
  show: (ManualView) -> Unit,
) =
  withContext(Dispatchers.IO) {
    openManualDocument(file).use { document ->
      val holder = Any()
      reader.open(holder, document.pageCount)
      try {
        var drawn = emptyMap<Int, DrawnPage>()
        snapshotFlow {
          val (width, height) = size()
          PageRequest(reader.page, reader.zoomed, width, height)
        }
          .distinctUntilChanged()
        // A turn while the pages draw skips the rest, after the page under way. Each draw waits
        // for the last, so only one ever reads the document.
        .collectLatest { (page, zoomed, width, height) ->
            val near = listOf(page, page + 1, page - 1).filter { it in 0 until document.pageCount }
            drawn = near.associateWith { index ->
              val aspect = document.aspect(index)
              // The page draws at the pixels it shows at, so it's sharp at either zoom.
              val shown = if (zoomed) width.toFloat() else minOf(width.toFloat(), height * aspect)
              val pixels = shown.roundToInt().coerceIn(1, MaxPageWidth)
              // A page already drawn stays up until it draws again, so nothing flashes.
              val last = drawn[index]
              when {
                last == null -> DrawnPage(aspect, pixels, null, sharp = false)
                last.pixels == pixels -> last
                else -> last.copy(pixels = pixels, sharp = false)
              }
            }
            show(ManualView.Open(document.pageCount, drawn))
            for (index in near) {
              val page = drawn.getValue(index)
              if (page.sharp) continue
              yield()
              val bitmap = document.render(index, page.pixels)
              drawn = drawn + (index to page.copy(bitmap = bitmap, sharp = true))
              show(ManualView.Open(document.pageCount, drawn))
            }
          }
      } finally {
        reader.close(holder)
      }
    }
  }

/** The widest a page draws, so a zoomed page on a large screen stays a reasonable bitmap. */
private const val MaxPageWidth = 3000

private val log = Logger.withTag("ManualReader")
