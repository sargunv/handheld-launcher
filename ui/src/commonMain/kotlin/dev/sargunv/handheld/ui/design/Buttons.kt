package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.input.Action

/** How much a button stands out. */
enum class ButtonKind {
  /** The page's one main action, such as Play: filled with ink. */
  Primary,

  /** Any other action, on a raised fill. */
  Secondary,

  /** An action among many, as in a menu: no fill until focused. */
  Quiet,
}

/**
 * A button that takes focus, as every control on the upper screen does.
 *
 * @param key the button's focus key; see [focusItem].
 * @param detail a fact after the label, such as a download's size.
 * @param enabled whether pressing it does something now. Accessibility services say when it
 *   doesn't; it still takes focus.
 * @param onAction the button's other actions, such as its menu.
 */
@Composable
fun Button(
  key: String,
  label: String,
  onConfirm: () -> Unit,
  modifier: Modifier = Modifier,
  kind: ButtonKind = ButtonKind.Secondary,
  detail: String? = null,
  enabled: Boolean = true,
  onAction: (Action) -> Boolean = { false },
) {
  val colors = Design.colors
  val fill =
    when (kind) {
      ButtonKind.Primary -> colors.ink
      ButtonKind.Secondary -> if (LocalOnPanel.current) colors.raisedOnPanel else colors.raised
      ButtonKind.Quiet -> Color.Transparent
    }
  val text = if (kind == ButtonKind.Primary) colors.onInk else colors.ink
  Row(
    modifier
      .then(if (enabled) Modifier else Modifier.semantics { disabled() })
      .focusItem(
        key,
        lift = if (kind == ButtonKind.Quiet) Lift.Surface else Lift.Button,
        onConfirm = onConfirm.takeIf { enabled },
        role = Role.Button,
        onAction = onAction,
      )
      .background(fill, Shapes.control)
      .heightIn(min = ControlHeight)
      .padding(horizontal = 22.dp),
    horizontalArrangement = Arrangement.spacedBy(Space.s),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val shown = if (enabled) text else text.copy(alpha = 0.45f)
    Text(label, role = TextRole.Button, color = shown, maxLines = 1)
    if (detail != null) {
      Text(detail, role = TextRole.Value, color = shown.copy(alpha = shown.alpha * 0.7f))
    }
  }
}

/**
 * A button on the lower screen, for touch only: it never takes the controller's focus. A screen
 * reader can press it too.
 *
 * @param tag its test tag.
 */
@Composable
fun TouchButton(
  label: String,
  onTap: () -> Unit,
  modifier: Modifier = Modifier,
  primary: Boolean = false,
  tag: String? = null,
) {
  val colors = Design.colors
  Box(
    modifier
      .then(if (tag != null) Modifier.testTag(tag) else Modifier)
      .touchOnly(onTap = onTap)
      .background(if (primary) colors.ink else colors.raised, Shapes.control)
      .height(46.dp)
      .padding(horizontal = Space.xl),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      label,
      role = TextRole.ItemTitle,
      color = if (primary) colors.onInk else colors.ink,
      maxLines = 1,
    )
  }
}

/** A controller button's name in its outline, as in a hint: "A", "Select". */
@Composable
fun ButtonGlyph(name: String, modifier: Modifier = Modifier) {
  Box(
    modifier
      .border(1.5.dp, Design.colors.quiet, Shapes.pill)
      .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
      .padding(horizontal = 5.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(name, role = TextRole.Glyph, maxLines = 1)
  }
}

internal val ControlHeight = 44.dp
