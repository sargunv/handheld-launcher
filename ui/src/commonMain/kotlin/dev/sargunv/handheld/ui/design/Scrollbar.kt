package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composeunstyled.Thumb
import com.composeunstyled.ThumbVisibility
import com.composeunstyled.UnstyledVerticalScrollbar
import com.composeunstyled.rememberScrollbarState

/**
 * A pane of a [TwoPanes] that holds a long lazy list with [state], such as Settings' settings, with
 * a scrollbar beyond the pane's end, halfway to the screen's side; see [ScrollbarBox]. [modifier]
 * is the pane's, which sizes it.
 *
 * @param content the list, which gets the scrollbar's drags for its focus to follow, as
 *   [FocusLazyColumn][dev.sargunv.handheld.ui.focus.FocusLazyColumn]'s `scrollbarDrags`.
 */
@Composable
fun ScrollingPane(
  state: LazyListState,
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.(drags: InteractionSource) -> Unit,
) {
  // A pane's rows end a list margin from the screen's side, and the bar runs halfway between.
  ScrollbarBox(state, modifier, line = -Design.metrics.listMargin / 2, content)
}

/**
 * [content], a lazy list with [state], with a scrollbar along its end while the list is longer than
 * it shows: a thin quiet thumb that shows where the list is and how much of it shows, which a
 * finger drags to scroll the list, or a tap on the track pages it. The thumb is never shorter than
 * a fingertip, and its touch is wider than it looks. It takes no focus and no keys: the controller
 * scrolls by moving focus.
 *
 * @param line how far in from this box's end the bar runs, such as the middle of the page's margin;
 *   past the end when negative.
 * @param content the list, which gets the scrollbar's drags for its focus to follow.
 */
@Composable
internal fun ScrollbarBox(
  state: LazyListState,
  modifier: Modifier,
  line: Dp,
  content: @Composable BoxScope.(drags: InteractionSource) -> Unit,
) {
  val drags = remember { MutableInteractionSource() }
  Box(modifier) {
    content(drags)
    val scrolls by
      remember(state) { derivedStateOf { state.canScrollForward || state.canScrollBackward } }
    if (scrolls) {
      val colors = Design.colors
      val dragged by drags.collectIsDraggedAsState()
      val held by animateFloatAsState(if (dragged) 1f else 0f, Design.motion.switchSpec())
      UnstyledVerticalScrollbar(
        rememberScrollbarState(state),
        Modifier.align(Alignment.TopEnd)
          .offset(x = ScrollbarTouch / 2 - line)
          .testTag("scrollbar")
          .width(ScrollbarTouch)
          .fillMaxHeight()
          .padding(vertical = Space.s),
        interactionSource = drags,
      ) {
        Thumb(
          Modifier.fillMaxWidth().heightIn(min = ThumbMinHeight).drawBehind {
            // Held, it grows a little and darkens to ink, as the thing under the finger.
            val width = (ThumbWidth + (ThumbHeldWidth - ThumbWidth) * held).toPx()
            drawRoundRect(
              lerp(colors.quiet, colors.ink, held),
              topLeft = Offset((size.width - width) / 2, 0f),
              size = Size(width, size.height),
              cornerRadius = CornerRadius(width / 2),
            )
          },
          thumbVisibility = ThumbVisibility.AlwaysVisible,
        )
      }
    }
  }
}

/** How wide a scrollbar's touch is, wider than its thumb looks. */
private val ScrollbarTouch = 24.dp

/** A scrollbar thumb's width at rest, and held under a finger. */
private val ThumbWidth = 4.dp
private val ThumbHeldWidth = 6.dp

/** The shortest a thumb gets, so a finger can always land on it, however long the list. */
private val ThumbMinHeight = 48.dp
