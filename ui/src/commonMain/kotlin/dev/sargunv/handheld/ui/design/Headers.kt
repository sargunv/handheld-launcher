package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.LocalInputSettings
import dev.sargunv.handheld.ui.input.buttonFor
import dev.sargunv.handheld.ui.input.label

/**
 * A page's header: its [title], and at its end the [status] of the sync with the server, the one
 * place that shows it, or another fact about the page.
 *
 * @param titleModifier and [statusModifier] apply to the title and the status, such as test tags.
 */
@Composable
fun PageHeader(
  title: String,
  modifier: Modifier = Modifier,
  status: String? = null,
  titleModifier: Modifier = Modifier,
  statusModifier: Modifier = Modifier,
) {
  HeaderRow(modifier) {
    Text(
      title,
      titleModifier.semantics { heading() },
      role = TextRole.PageTitle,
      maxLines = 1,
    )
    Spacer(Modifier.weight(1f))
    Status(status, statusModifier)
  }
}

/**
 * The header inside a platform or a collection: its [title] between its neighbors' names, which L
 * and R step to, and [status] at the end, such as how many games it holds.
 */
@Composable
fun NeighborHeader(
  previous: String?,
  title: String,
  next: String?,
  modifier: Modifier = Modifier,
  status: String? = null,
  titleModifier: Modifier = Modifier,
) {
  HeaderRow(modifier) {
    Row(
      Modifier.weight(1f),
      horizontalArrangement = Arrangement.spacedBy(Space.m),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // The neighbors' names give way first when the row is short of room.
      if (previous != null) {
        ButtonGlyph(buttonName(Action.PreviousShelf), Modifier.clearAndSetSemantics {})
        Text(previous, Modifier.weight(1f, fill = false), role = TextRole.Hint, maxLines = 1)
        Spacer(Modifier.width(Space.s))
      }
      Text(
        title,
        titleModifier.semantics { heading() },
        role = TextRole.PageTitle,
        maxLines = 1,
      )
      if (next != null) {
        Spacer(Modifier.width(Space.s))
        Text(next, Modifier.weight(1f, fill = false), role = TextRole.Hint, maxLines = 1)
        ButtonGlyph(buttonName(Action.NextShelf), Modifier.clearAndSetSemantics {})
      }
    }
    if (status != null) Spacer(Modifier.width(Space.xl))
    Status(status, Modifier)
  }
}

/**
 * A page's tabs, which L and R switch, with the buttons at either end. The [selected] tab is in ink
 * and underlined. A tap on a tab selects it.
 *
 * @param tabModifier applies to each tab by its index, such as a test tag.
 */
@Composable
fun Tabs(
  tabs: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  tabModifier: (Int) -> Modifier = { Modifier },
) {
  HeaderRow(modifier) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(Space.xl),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ButtonGlyph(buttonName(Action.PreviousShelf), Modifier.clearAndSetSemantics {})
      tabs.forEachIndexed { index, tab ->
        val isSelected = index == selected
        Column(
          tabModifier(index)
            .semantics { this.selected = isSelected }
            .touchOnly(Role.Tab) { onSelect(index) },
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
          Text(
            tab,
            role = if (isSelected) TextRole.PageTitle else TextRole.ItemTitle,
            color = if (isSelected) Design.colors.ink else Design.colors.quiet,
            maxLines = 1,
          )
          Box(
            Modifier.height(2.dp)
              .width(Space.xl)
              .then(
                if (isSelected) Modifier.background(Design.colors.ink, Shapes.pill) else Modifier,
              ),
          )
        }
      }
      ButtonGlyph(buttonName(Action.NextShelf), Modifier.clearAndSetSemantics {})
    }
  }
}

@Composable
private fun HeaderRow(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
  val metrics = Design.metrics
  Row(
    modifier
      .fillMaxWidth()
      .padding(start = metrics.pageMargin, end = metrics.pageMargin, top = metrics.pageTop)
      .height(40.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
  )
}

@Composable
private fun Status(status: String?, modifier: Modifier) {
  if (status == null) return
  Text(
    status,
    modifier.semantics { liveRegion = LiveRegionMode.Polite },
    role = TextRole.Hint,
    maxLines = 1,
  )
}

/**
 * The button hints along the bottom edge of the upper screen. Each screen places one and fills it
 * with what its buttons do there. Each hint names the button that performs its action under the
 * player's input settings.
 *
 * @param mainMenu ends the hints with the main menu's, for a screen where Start opens it.
 */
@Composable
fun HintBar(hints: List<Hint>, modifier: Modifier = Modifier, mainMenu: Boolean = true) {
  val settings = LocalInputSettings.current
  Row(
    modifier
      .fillMaxWidth()
      .padding(horizontal = Design.metrics.pageMargin)
      .height(Design.metrics.hintBarHeight),
    horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.End),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    for (hint in if (mainMenu) hints + MainMenuHint else hints) {
      val button = settings.buttonFor(hint.action)
      // The button and what it does make one element for accessibility services.
      Row(
        Modifier.semantics(mergeDescendants = true) {}.testTag("hint:${hint.action.name}"),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (button != null) ButtonGlyph(button.label)
        Text(hint.label, role = TextRole.Hint, maxLines = 1)
      }
    }
  }
}

private val MainMenuHint = Hint(Action.MainMenu, "Main menu")

/** The name of the button that performs [action] under the player's input settings. */
@Composable
internal fun buttonName(action: Action): String =
  LocalInputSettings.current.buttonFor(action)?.label.orEmpty()
