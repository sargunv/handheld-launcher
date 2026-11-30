package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.focus.FocusScopes
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Direction
import dev.sargunv.handheld.ui.input.focusDirection
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.navigation.BackHandler
import kotlinx.coroutines.launch

/**
 * A dialog over the screen, on a raised panel. It shows over the whole of its [DesignScreen],
 * whichever page opens it, so its scrim dims the page's header and hints too. It grows from the
 * focused item that opened it as the scrim comes up, and fades as it closes.
 *
 * While open it holds focus: directions can't leave it, the content behind it can't be tapped or
 * act on the actions the dialog doesn't handle, and [Action.Back], the system back gesture or a tap
 * outside the panel calls [onDismissRequest]. Up and Down wrap around, as in every menu: Down on
 * the bottom item goes to the top one in the same column, and Up on the top one to the bottom. When
 * it closes, the screen's [FocusScope] puts focus back where it was. [FocusScopes.closeDialogs]
 * closes it too.
 *
 * @param title heads the panel, when given.
 * @param initialFocus the key of the item to focus first; the first item by default.
 * @param modifier applies to the panel, such as its size.
 * @param alignment where the panel sits on the screen: the middle by default, or an edge for a side
 *   menu.
 */
@Composable
fun Dialog(
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  title: String? = null,
  initialFocus: String? = null,
  alignment: Alignment = Alignment.Center,
  content: @Composable BoxScope.() -> Unit,
) {
  DialogFrame(
    onDismissRequest,
    modifier.widthIn(max = 560.dp).padding(Space.xxl),
    initialFocus,
    alignment,
    side = false,
  ) {
    // Content taller than the screen scrolls, and focus moving through it brings each item into
    // view. The title stays.
    if (title == null) {
      LiftingScroll(content = content)
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        DialogTitle(title)
        LiftingScroll(Modifier.weight(1f, fill = false), content = content)
      }
    }
  }
}

/**
 * A side menu, such as the quick menu during play: a solid plate along the screen's start edge, the
 * full height, headed by [title], which slides in from that edge and casts its shadow onto the
 * screen beside it. It behaves as a [Dialog], and shows over the whole screen as one does. Content
 * taller than the plate scrolls under the title.
 */
@Composable
fun SideMenu(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  initialFocus: String? = null,
  content: @Composable () -> Unit,
) {
  DialogFrame(
    onDismissRequest,
    modifier.fillMaxHeight().width(300.dp),
    initialFocus,
    Alignment.CenterStart,
    side = true,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Text(
        title,
        Modifier.padding(start = 16.dp, top = Space.s, bottom = Space.m).semantics { heading() },
        role = TextRole.Small,
        quiet = true,
      )
      LiftingScroll(Modifier.weight(1f, fill = false)) { content() }
    }
  }
}

/**
 * Asks before an action: [title], which names the action and its object, such as "Remove Ico?", an
 * optional [fact], then Cancel and [confirmLabel], which repeats the verb. Cancel has the focus
 * first, so one press too many does nothing. The buttons' keys are `$key:cancel` and
 * `$key:confirm`.
 */
@Composable
fun ConfirmDialog(
  key: String,
  title: String,
  confirmLabel: String,
  onConfirm: () -> Unit,
  onDismissRequest: () -> Unit,
  fact: String? = null,
  cancelLabel: String = "Cancel",
) {
  Dialog(onDismissRequest, initialFocus = "$key:cancel") {
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
      DialogTitle(title)
      fact?.let { Text(it, role = TextRole.Body, color = Design.colors.quiet) }
      Row(
        Modifier.fillMaxWidth().padding(top = Space.m),
        horizontalArrangement = Arrangement.spacedBy(Space.m, Alignment.End),
      ) {
        // Neither stands out, so the focused one is plainly the one that lifts.
        Button("$key:cancel", cancelLabel, onConfirm = onDismissRequest)
        Button("$key:confirm", confirmLabel, onConfirm = onConfirm)
      }
    }
  }
}

/** A dialog's heading. */
@Composable
fun DialogTitle(title: String, modifier: Modifier = Modifier) {
  Text(title, modifier.semantics { heading() }, role = TextRole.Title)
}

/**
 * The dialogs open on a [DesignScreen], which it draws over everything else on it. A dialog
 * composes where it's opened, so it keeps that place's composition locals, such as its focus scope,
 * its back handlers and its saved state, but it's laid out and drawn here, over the whole screen.
 */
@Stable
internal class DialogLayer {
  private val open = mutableStateListOf<OpenDialog>()

  /** Shows [content] over the screen while this is composed. */
  @Composable
  fun Show(content: @Composable () -> Unit) {
    val locals = currentCompositionLocalContext
    val dialog = remember { OpenDialog(locals, content) }
    SideEffect {
      dialog.locals = locals
      dialog.content = content
    }
    DisposableEffect(dialog) {
      open += dialog
      onDispose { open -= dialog }
    }
  }

  /** Pictures of the dialogs that have just closed, as they last looked, fading away. */
  private val leaving = mutableStateListOf<GraphicsLayer>()

  /**
   * Shows [picture], a dialog that just closed, fading away, then releases it in [graphics]. When
   * the screen that drew the dialogs has gone too, it releases it at once.
   */
  fun leave(picture: GraphicsLayer, graphics: GraphicsContext) {
    if (!hosted) {
      graphics.releaseGraphicsLayer(picture)
      return
    }
    leaving += picture
    releases[picture] = graphics
  }

  private val releases = mutableMapOf<GraphicsLayer, GraphicsContext>()

  /** Whether [Dialogs] is composed, so a picture left to fade will be drawn and released. */
  private var hosted = false

  /** The open dialogs, the newest on top, and over them the ones closing. */
  @Composable
  fun Dialogs() {
    DisposableEffect(Unit) {
      hosted = true
      onDispose {
        // The screen goes, so the pictures still fading go with it.
        hosted = false
        for ((picture, graphics) in releases) graphics.releaseGraphicsLayer(picture)
        releases.clear()
        leaving.clear()
      }
    }
    for (dialog in open) {
      key(dialog) { CompositionLocalProvider(dialog.locals) { dialog.content() } }
    }
    for (picture in leaving) key(picture) { Leaving(picture) }
  }

  @Composable
  private fun Leaving(picture: GraphicsLayer) {
    val motion = Design.motion
    val shown = remember { Animatable(1f) }
    LaunchedEffect(picture) {
      shown.animateTo(0f, motion.leave(Durations.Close / 2))
      leaving -= picture
      releases.remove(picture)?.releaseGraphicsLayer(picture)
    }
    Box(
      Modifier.fillMaxSize().drawBehind {
        picture.alpha = shown.value
        drawLayer(picture)
      },
    )
  }
}

@Stable
private class OpenDialog(locals: CompositionLocalContext, content: @Composable () -> Unit) {
  var locals by mutableStateOf(locals)
  var content by mutableStateOf(content)
}

/** The layer of the [DesignScreen] being drawn, or null outside one. */
internal val LocalDialogLayer = staticCompositionLocalOf<DialogLayer?> { null }

/** Shows [content] in the screen's [DialogLayer], or in place outside a [DesignScreen]. */
@Composable
private fun OverScreen(content: @Composable () -> Unit) {
  val layer = LocalDialogLayer.current
  if (layer == null) content() else layer.Show(content)
}

@Composable
private fun DialogFrame(
  onDismissRequest: () -> Unit,
  modifier: Modifier,
  initialFocus: String?,
  alignment: Alignment,
  side: Boolean,
  content: @Composable BoxScope.() -> Unit,
) = OverScreen {
  val dismiss by rememberUpdatedState(onDismissRequest)
  val focusManager = LocalFocusManager.current
  val colors = Design.colors
  val motion = Design.motion
  val stage = LocalStage.current
  // It grows from the item focused as it opens, the one it's for.
  val origin = remember { stage?.focusPoint }
  var panelBounds by remember { mutableStateOf<Rect?>(null) }
  val shown = remember { Animatable(0f) }
  val scrim = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    launch { scrim.animateTo(1f, motion.arrive(Durations.Scrim)) }
    shown.animateTo(1f, motion.arrive(if (side) Durations.Panel else Durations.Menu))
  }
  // How it last looked, which stays a moment, fading, once it closes.
  val layer = LocalDialogLayer.current
  val graphics = LocalGraphicsContext.current
  val picture = remember(graphics) { graphics.createGraphicsLayer() }
  DisposableEffect(picture) {
    onDispose {
      if (layer != null) layer.leave(picture, graphics) else graphics.releaseGraphicsLayer(picture)
    }
  }
  Box(
    Modifier.fillMaxSize()
      .drawWithContent {
        picture.record { this@drawWithContent.drawContent() }
        drawLayer(picture)
      }
      .drawBehind { drawRect(colors.atmosphere.scrim, alpha = scrim.value) }
      .pointerInput(Unit) { detectTapGestures { dismiss() } },
    contentAlignment = alignment,
  ) {
    BackHandler(onBack = { dismiss() }) {
      FocusScope(
        modifier =
          modifier
            .onPlaced { coordinates ->
              val root = stage?.root?.takeIf { it.isAttached }
              panelBounds = root?.localBoundingBoxOf(coordinates, clipBounds = false)
            }
            .graphicsLayer {
              val p = shown.value
              when {
                motion.reduced -> alpha = p
                // A side menu slides in from its edge.
                side -> translationX = -size.width * (1f - p)
                else -> {
                  alpha = p
                  scaleX = GrowFrom + (1f - GrowFrom) * p
                  scaleY = scaleX
                  transformOrigin = growOrigin(origin, panelBounds)
                }
              }
            }
            .then(
              if (side) {
                Modifier.sidePlate()
              } else {
                Modifier.liftShadow(colors.lift, Shapes.panel)
                  .background(colors.raised, Shapes.panel)
              },
            )
            .padding(Space.xl)
            // A screen reader's dismiss gesture closes it, like a tap outside.
            .semantics {
              this.dismiss {
                dismiss()
                true
              }
            }
            .pointerInput(Unit) { detectTapGestures {} }
            .focusProperties { onExit = { cancelFocusChange() } }
            .onAction { action ->
              when (val direction = action.direction) {
                Direction.Up,
                Direction.Down -> {
                  focusManager.moveFocusWrapping(direction.focusDirection)
                  true
                }
                // The screen behind doesn't act while the dialog is open. Back goes on to close
                // it, and Left and Right to move focus within it.
                null -> action != Action.Back
                else -> false
              }
            },
        initialFocus = initialFocus,
        dismiss = { dismiss() },
      ) {
        CompositionLocalProvider(LocalOnPanel provides true) { content() }
      }
    }
  }
}

/** How large a menu starts as it grows from its item, as a share of its size. */
private const val GrowFrom = 0.85f

/**
 * Where a panel at [panel] on the screen grows from: the item at [origin], as a share of the
 * panel's size, which may lie outside it; its middle when either isn't known.
 */
private fun growOrigin(origin: Offset?, panel: Rect?): TransformOrigin {
  if (origin == null || panel == null || panel.width <= 0f || panel.height <= 0f) {
    return TransformOrigin.Center
  }
  return TransformOrigin(
    (origin.x - panel.left) / panel.width,
    (origin.y - panel.top) / panel.height,
  )
}

/**
 * Moves focus toward [direction], or when nothing is that way, as at a menu's end, wraps around:
 * back the other way as far as focus goes, so it lands on the far end of the column it's in. In a
 * single row, such as a dialog's buttons, nothing is either way, and focus stays.
 */
private fun FocusManager.moveFocusWrapping(direction: FocusDirection) {
  if (moveFocus(direction)) return
  val back = if (direction == FocusDirection.Down) FocusDirection.Up else FocusDirection.Down
  // Each move goes strictly further that way, so this stops at the far end.
  @Suppress("ControlFlowWithEmptyBody") while (moveFocus(back)) {}
}
