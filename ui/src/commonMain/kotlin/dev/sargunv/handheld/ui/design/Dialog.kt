package dev.sargunv.handheld.ui.design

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.focus.FocusScopes
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.navigation.BackHandler

/**
 * A dialog over the screen, on a raised panel. Place it last in a box that fills the screen, so it
 * covers what came before it.
 *
 * While open it holds focus: directions can't leave it, the content behind it can't be tapped or
 * act on the actions the dialog doesn't handle, and [Action.Back], the system back gesture or a tap
 * outside the panel calls [onDismissRequest]. When it closes, the screen's [FocusScope] puts focus
 * back where it was. [FocusScopes.closeDialogs] closes it too.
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
    Shapes.panel,
    initialFocus,
    alignment,
  ) {
    // Content taller than the screen scrolls, and focus moving through it brings each item into
    // view. The title stays.
    val scroll = Modifier.verticalScroll(rememberScrollState())
    if (title == null) {
      Box(scroll, content = content)
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        DialogTitle(title)
        Box(Modifier.weight(1f, fill = false).then(scroll), content = content)
      }
    }
  }
}

/**
 * The main menu's look: a panel along the screen's start edge, the full height, headed by [title].
 * It behaves as a [Dialog].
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
    RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp),
    initialFocus,
    Alignment.CenterStart,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Text(
        title,
        Modifier.padding(start = 16.dp, top = Space.s, bottom = Space.m).semantics { heading() },
        role = TextRole.ShelfTitle,
      )
      content()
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
  Text(title, modifier.semantics { heading() }, role = TextRole.PageTitle)
}

@Composable
private fun DialogFrame(
  onDismissRequest: () -> Unit,
  modifier: Modifier,
  shape: Shape,
  initialFocus: String?,
  alignment: Alignment,
  content: @Composable BoxScope.() -> Unit,
) {
  val dismiss by rememberUpdatedState(onDismissRequest)
  val colors = Design.colors
  Box(
    Modifier.fillMaxSize().background(colors.atmosphere.scrim).pointerInput(Unit) {
      detectTapGestures { dismiss() }
    },
    contentAlignment = alignment,
  ) {
    BackHandler(onBack = { dismiss() }) {
      FocusScope(
        modifier =
          modifier
            .liftShadow(colors.lift, shape)
            .background(colors.raised, shape)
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
              // The screen behind doesn't act while the dialog is open. Back goes on to close it,
              // and directions to move focus within it.
              action != Action.Back && action.direction == null
            },
        initialFocus = initialFocus,
        dismiss = { dismiss() },
      ) {
        CompositionLocalProvider(LocalOnPanel provides true) { content() }
      }
    }
  }
}
