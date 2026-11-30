package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.buttonFor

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
    StyledText(label, Design.type.button, color = shown, maxLines = 1)
    if (detail != null) {
      Text(detail, role = TextRole.Body, color = shown.copy(alpha = shown.alpha * 0.7f))
    }
  }
}

/**
 * A touch shortcut on the [LowerPage]'s plate, in its [slot], which it fills: every shortcut is one
 * size, whatever its label, and a label too long for its slot ends in an ellipsis, so keep labels
 * to a word or two. It never takes the controller's focus, and shows a press with a faint wash. A
 * screen reader can press it too.
 *
 * @param hint the controller's button for the same action, shown beside the label so the player
 *   learns it, when the upper screen has no hint for it. Only on a button that isn't [primary].
 * @param tag its test tag.
 * @param enabled whether a tap does something now. Accessibility services say when it doesn't.
 */
@Composable
fun PlateScope.TouchButton(
  slot: PlateSlot,
  label: String,
  onTap: () -> Unit,
  modifier: Modifier = Modifier,
  primary: Boolean = false,
  hint: Action? = null,
  tag: String? = null,
  enabled: Boolean = true,
) {
  val colors = Design.colors
  Row(
    modifier
      .layoutId(slot)
      .then(if (tag != null) Modifier.testTag(tag) else Modifier)
      .then(
        if (enabled) Modifier.touchOnly(indication = pressWash(onInk = primary), onTap = onTap)
        else Modifier.semantics { disabled() },
      )
      .background(
        when {
          primary -> colors.ink
          LocalOnPanel.current -> colors.raisedOnPanel
          else -> colors.raised
        },
        Shapes.control,
      )
      .height(TouchButtonHeight)
      .padding(horizontal = Space.m),
    horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    hint
      ?.takeUnless { primary }
      ?.let(::buttonFor)
      ?.let { ButtonGlyph(it, Modifier.clearAndSetSemantics {}) }
    val text = if (primary) colors.onInk else colors.ink
    StyledText(
      label,
      Design.type.button,
      // Takes what room is left, so a long label ends in an ellipsis rather than leaving the slot.
      Modifier.weight(1f, fill = false),
      color = if (enabled) text else text.copy(alpha = 0.45f),
      maxLines = 1,
    )
  }
}

/** A quiet stand-in, filling its [slot], for a [TouchButton] that isn't known yet. */
@Composable
fun PlateScope.PlaceholderTouchButton(slot: PlateSlot, modifier: Modifier = Modifier) {
  Box(
    modifier
      .layoutId(slot)
      .clearAndSetSemantics {}
      .height(TouchButtonHeight)
      .background(Design.colors.line.copy(alpha = 0.6f), Shapes.control),
  )
}

private val TouchButtonHeight = 44.dp

internal val ControlHeight = 44.dp
