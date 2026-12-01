package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.input.Action

/**
 * A row in a list, such as a menu's item or a component on About: its [title], with a [value] at
 * its end and a [detail] under the title when it has them. It rests on the ground, and a raised
 * surface rises under it when it's focused.
 *
 * @param key the row's focus key; see [focusItem].
 * @param selected marks the row that's current, such as the section showing in Settings, and says
 *   whether it is to accessibility services; null for a row that's never current.
 * @param enabled whether confirming does something now. Accessibility services say when it doesn't;
 *   it still takes focus.
 * @param description the row's label for accessibility services, when its text doesn't say.
 * @param trailing drawn at the row's end, after the value, such as a toggle.
 */
@Composable
fun ListRow(
  key: String,
  title: String,
  modifier: Modifier = Modifier,
  value: String? = null,
  detail: String? = null,
  selected: Boolean? = null,
  enabled: Boolean = true,
  role: Role? = null,
  description: String? = null,
  stateDescription: String? = null,
  onConfirm: (() -> Unit)? = null,
  onAction: (Action) -> Boolean = { false },
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier
      .fillMaxWidth()
      .then(if (enabled) Modifier else Modifier.semantics { disabled() })
      .then(if (selected != null) Modifier.semantics { this.selected = selected } else Modifier)
      .focusItem(
        key,
        onConfirm = onConfirm?.takeIf { enabled },
        role = role ?: Role.Button.takeIf { onConfirm != null },
        description = description,
        stateDescription = stateDescription,
        onAction = onAction,
      )
      .then(if (selected == true) Modifier.selectedMark(Design.colors.ink) else Modifier)
      .heightIn(min = 48.dp)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(Space.xl),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
      Text(
        title,
        role = TextRole.Item,
        color = if (enabled) Design.colors.ink else Design.colors.quiet,
      )
      if (detail != null) Text(detail, role = TextRole.Body, quiet = true)
    }
    if (value != null) Text(value, role = TextRole.Body, quiet = true, maxLines = 1)
    trailing?.invoke()
  }
}

/** The current row's mark: a short ink bar in its start padding, so its text doesn't move. */
private fun Modifier.selectedMark(color: Color) = drawBehind {
  val height = 18.dp.toPx()
  drawRoundRect(
    color,
    topLeft = Offset(5.dp.toPx(), (size.height - height) / 2),
    size = Size(3.dp.toPx(), height),
    cornerRadius = CornerRadius(1.5.dp.toPx()),
  )
}

/**
 * A setting: its [name] and its [value], and when its effect is one nobody would guess, a
 * [consequence] in one short line under it, such as "No save states or fast forward".
 */
@Composable
fun SettingRow(
  key: String,
  name: String,
  value: String?,
  modifier: Modifier = Modifier,
  consequence: String? = null,
  enabled: Boolean = true,
  onConfirm: (() -> Unit)? = null,
  onAction: (Action) -> Boolean = { false },
) {
  ListRow(
    key,
    name,
    modifier,
    value = value,
    detail = consequence,
    enabled = enabled,
    onConfirm = onConfirm,
    onAction = onAction,
  )
}

/**
 * A setting with a few [choices], such as a grid's sort: its [name] as a quiet heading, then each
 * choice as its own row, the [selected] one marked as current. Confirming a row, or tapping it,
 * chooses it with [onChoose]. Accessibility services hear a group of radio buttons.
 *
 * @param key the rows' focus keys are `$key:<choice key>`.
 * @param choiceKey a choice's part of its row's key, stable and unique among the choices.
 * @param label what a choice's row says.
 */
@Composable
fun <T> ChoiceRows(
  key: String,
  name: String,
  choices: List<T>,
  selected: T,
  choiceKey: (T) -> String,
  label: (T) -> String,
  onChoose: (T) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier.fillMaxWidth().selectableGroup()) {
    Text(
      name,
      Modifier.padding(start = RowTextInset, top = Space.s, bottom = Space.xs).semantics {
        heading()
      },
      role = TextRole.Small,
      quiet = true,
    )
    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
      for (choice in choices) {
        ListRow(
          "$key:${choiceKey(choice)}",
          label(choice),
          selected = choice == selected,
          role = Role.RadioButton,
          onConfirm = { onChoose(choice) },
        )
      }
    }
  }
}

/**
 * An on or off setting: its [name], with a [Toggle] at its end. Confirming flips it. Every on/off
 * setting is this row.
 *
 * @param value a fact about the thing turned on or off, before the toggle, such as a storage
 *   volume's free space.
 * @param onAction the row's other actions, such as its menu.
 */
@Composable
fun ToggleRow(
  key: String,
  name: String,
  checked: Boolean,
  onToggle: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  consequence: String? = null,
  enabled: Boolean = true,
  value: String? = null,
  onAction: (Action) -> Boolean = { false },
) {
  ListRow(
    key,
    name,
    modifier.semantics {
      toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
    },
    value = value,
    detail = consequence,
    enabled = enabled,
    role = Role.Switch,
    onConfirm = { onToggle(!checked) },
    onAction = onAction,
    trailing = { Toggle(checked) },
  )
}

/** A switch's look: an ink track with the knob at its end when on, a quiet one when off. */
@Composable
fun Toggle(checked: Boolean, modifier: Modifier = Modifier) {
  val colors = Design.colors
  val on by animateFloatAsState(if (checked) 1f else 0f, tween(140))
  Box(
    modifier
      .size(38.dp, 22.dp)
      .background(lerp(colors.line, colors.ink, on), Shapes.pill)
      .padding(3.dp),
  ) {
    Box(
      Modifier.offset(x = 16.dp * on)
        .size(16.dp)
        .background(lerp(colors.quiet, colors.ground, on), Shapes.dot),
    )
  }
}

/**
 * A row of a list that's read rather than chosen, such as a save in a game's history: a [ListRow]'s
 * look at rest, which never takes focus. A [quiet] row's title is quiet, such as an achievement
 * still locked. It's one element for accessibility services.
 *
 * @param leading drawn before the text, such as a [Thumbnail].
 */
@Composable
fun InfoRow(
  title: String,
  modifier: Modifier = Modifier,
  value: String? = null,
  detail: String? = null,
  quiet: Boolean = false,
  leading: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = Space.s),
    horizontalArrangement = Arrangement.spacedBy(Space.m),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    leading?.invoke()
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
      Text(
        title,
        role = TextRole.Item,
        color = if (quiet) Design.colors.quiet else Design.colors.ink,
      )
      if (detail != null) Text(detail, role = TextRole.Body, quiet = true)
    }
    if (value != null) Text(value, role = TextRole.Body, quiet = true, maxLines = 1)
  }
}
