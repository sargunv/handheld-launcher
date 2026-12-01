package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.input.Hint
import kotlin.math.roundToInt

/**
 * A page of a manual, as the paper it was printed on: [bitmap], or a blank sheet of the page's
 * [aspect] while it draws. It has no margin, frame or rounding of its own, so it fills its room to
 * the edge, as large as fits at its shape.
 *
 * @param description what accessibility services say for it, such as its page number.
 */
@Composable
fun ManualSheet(
  bitmap: ImageBitmap?,
  aspect: Float,
  modifier: Modifier = Modifier,
  description: String? = null,
) {
  Box(
    modifier.aspectRatio(aspect).background(Paper).clearAndSetSemantics {
      description?.let { contentDescription = it }
    },
  ) {
    if (bitmap != null) {
      Image(
        remember(bitmap) { BitmapPainter(bitmap) },
        contentDescription = null,
        modifier = Modifier.matchParentSize(),
        contentScale = ContentScale.FillBounds,
      )
    }
  }
}

/** The paper a manual's pages draw on, white in either theme as the printed page is. */
private val Paper = Color.White

/**
 * Where a reader is in its manual and the buttons that read it, on a small raised plate over the
 * page: [position], such as "3 of 24", then [hints]. It shows while [shown] and fades out of the
 * way after, so it never takes room from the page. Faded, accessibility services still find it, and
 * they read the position as it changes.
 *
 * @param positionModifier the position's, such as its test tag.
 */
@Composable
fun PageNote(
  position: String,
  hints: List<Hint>,
  shown: Boolean,
  modifier: Modifier = Modifier,
  positionModifier: Modifier = Modifier,
) {
  val colors = Design.colors
  val alpha by
    animateFloatAsState(
      if (shown) 1f else 0f,
      tween(if (shown) NoteInMillis else NoteOutMillis),
      label = "note",
    )
  Row(
    modifier
      .graphicsLayer { this.alpha = alpha }
      .liftShadow(colors.lift, Shapes.panel)
      .background(colors.raised, Shapes.panel)
      // The last hint's touch reaches to the plate's edge, so its glyph and label end where they
      // did.
      .padding(start = Space.l, end = Space.l - NoteReach)
      // As high as its position with room above and below, which the hints' touches fill.
      .height(IntrinsicSize.Min),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      position,
      positionModifier
        .padding(end = Space.l - NoteReach, top = Space.s, bottom = Space.s)
        .semantics { liveRegion = LiveRegionMode.Polite },
      role = TextRole.Item,
      maxLines = 1,
    )
    // Only while it shows, since a finger can't see the faded note to aim at.
    HintKeys(hints, height = null, NoteReach, enabled = shown)
  }
}

/** How far a hint's touch on the note reaches past its glyph and label, meeting the next one's. */
private val NoteReach = Space.l / 2

private const val NoteInMillis = 120
private const val NoteOutMillis = 400

/**
 * A manual's pages along the edge of the booklet, for touch: a tick for each of its [count] pages,
 * those read in ink, and a tall mark at [page], from 0, which slides as the page turns. A tap or a
 * drag along it turns to the page under the finger with [onTurn]. A long manual's ticks would run
 * together, so it draws them as one line. Until there are pages, it holds its place. Accessibility
 * services see a slider, which reads the page and turns to another.
 *
 * @param tag its test tag.
 */
@Composable
fun PageTrack(
  page: Int,
  count: Int,
  onTurn: (Int) -> Unit,
  modifier: Modifier = Modifier,
  tag: String? = null,
) {
  if (count <= 0) {
    Spacer(modifier.fillMaxWidth().height(TrackHeight))
    return
  }
  val colors = Design.colors
  val turn by rememberUpdatedState(onTurn)
  val pages by rememberUpdatedState(count)
  val mark by animateFloatAsState(page.toFloat(), Design.motion.switchSpec(), label = "page")
  fun pageAt(x: Float, width: Int) = (x / width * pages).toInt().coerceIn(0, pages - 1)
  Canvas(
    modifier
      .fillMaxWidth()
      .height(TrackHeight)
      .then(if (tag != null) Modifier.testTag(tag) else Modifier)
      // A slider to accessibility services, which read the page and turn to another, a page a step.
      .semantics {
        contentDescription = "Pages"
        stateDescription = "Page ${page + 1} of $count"
        progressBarRangeInfo =
          ProgressBarRangeInfo(
            page.toFloat(),
            0f..(count - 1).toFloat(),
            steps = (count - 2).coerceAtLeast(0),
          )
        setProgress { value ->
          turn(value.roundToInt().coerceIn(0, pages - 1))
          true
        }
      }
      .pointerInput(Unit) { detectTapGestures { turn(pageAt(it.x, size.width)) } }
      .pointerInput(Unit) {
        detectHorizontalDragGestures(onDragStart = { turn(pageAt(it.x, size.width)) }) { change, _
          ->
          turn(pageAt(change.position.x, size.width))
        }
      },
  ) {
    val slot = size.width / count
    val middle = size.height / 2
    val tick = TickHeight.toPx()
    val thin = TickWidth.toPx()
    if (slot >= MinTickGap.toPx()) {
      for (index in 0 until count) {
        val x = (index + 0.5f) * slot
        drawRect(
          if (index < page) colors.ink else colors.quiet,
          Offset(x - thin / 2, middle - tick / 2),
          Size(thin, tick),
        )
      }
    } else {
      val x = (mark + 0.5f) * slot
      drawRect(colors.ink, Offset(0f, middle - thin / 2), Size(x, thin))
      drawRect(colors.quiet, Offset(x, middle - thin / 2), Size(size.width - x, thin))
    }
    val markWidth = MarkWidth.toPx()
    val markHeight = MarkHeight.toPx()
    drawRect(
      colors.ink,
      Offset((mark + 0.5f) * slot - markWidth / 2, middle - markHeight / 2),
      Size(markWidth, markHeight),
    )
  }
}

private val TrackHeight = 44.dp
private val TickHeight = 14.dp
private val TickWidth = 2.dp
private val MarkWidth = 4.dp
private val MarkHeight = 26.dp

/** The closest two pages' ticks come before the track draws a line instead. */
private val MinTickGap = 6.dp
