package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.touchOnly

/**
 * A fact about something: its [name] and its [value], such as "Server" and "romm.example.com".
 *
 * @param tag the fact's test tag.
 */
@Immutable data class Fact(val name: String, val value: String, val tag: String? = null)

/**
 * [facts] in a table: each its name, quiet, then its value, with a rule between them. The lower
 * screen describes the focused thing with one, such as a server's address and its library's size.
 * Each fact is one element for accessibility services.
 */
@Composable
fun FactList(facts: List<Fact>, modifier: Modifier = Modifier) {
  Column(modifier.fillMaxWidth()) {
    facts.forEachIndexed { index, fact ->
      if (index > 0) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Design.colors.line))
      }
      Row(
        Modifier.fillMaxWidth()
          .then(if (fact.tag != null) Modifier.testTag(fact.tag) else Modifier)
          .semantics(mergeDescendants = true) {}
          .padding(vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.l),
      ) {
        Text(
          fact.name,
          Modifier.weight(0.36f).alignByBaseline(),
          role = TextRole.Small,
          quiet = true,
          maxLines = 1,
        )
        Text(
          fact.value,
          Modifier.weight(0.64f).alignByBaseline(),
          role = TextRole.Body,
          maxLines = 2,
        )
      }
    }
  }
}

/**
 * [facts] as a catalogue card, such as a game's under its cover: each fact's name, small and quiet,
 * in a column of names, beside its value. No rules: the card is one object, its lines close.
 */
@Composable
fun FactCard(facts: List<Fact>, modifier: Modifier = Modifier) {
  Layout(
    content = {
      for (fact in facts) {
        Text(fact.name, role = TextRole.Small, quiet = true, maxLines = 1)
        Text(fact.value, role = TextRole.Body, maxLines = 2)
      }
    },
    modifier = modifier,
  ) { measurables, constraints ->
    val gap = Space.l.roundToPx()
    val lineGap = Space.s.roundToPx()
    val names = measurables.filterIndexed { i, _ -> i % 2 == 0 }.map { it.measure(Constraints()) }
    val nameWidth = names.maxOfOrNull { it.width } ?: 0
    val valueWidth = (constraints.maxWidth - nameWidth - gap).coerceAtLeast(0)
    val values =
      measurables
        .filterIndexed { i, _ -> i % 2 == 1 }
        .map {
          it.measure(Constraints(maxWidth = valueWidth))
        }
    var y = 0
    val rows =
      names.indices.map { i ->
        val top = y
        val height = maxOf(names[i].height, values[i].height)
        y += height + lineGap
        top
      }
    val used = nameWidth + gap + (values.maxOfOrNull { it.width } ?: 0)
    layout(used.coerceAtMost(constraints.maxWidth), (y - lineGap).coerceAtLeast(0)) {
      names.indices.forEach { i ->
        // The name sits on the value's first line.
        val baseline = values[i][FirstBaseline] - names[i][FirstBaseline]
        names[i].place(0, rows[i] + baseline.coerceAtLeast(0))
        values[i].place(nameWidth + gap, rows[i])
      }
    }
  }
}

/**
 * A named field, as on a catalogue card: its [name], small and quiet, over its [value], with a
 * quiet [detail] under that, such as "Built-in" over "Synced" over "Saved on Thor, 2 hours ago".
 * Without a name, the value leads. A null value isn't known yet, and a quiet line holds its place.
 * The field is one element for accessibility services.
 *
 * @param maxLines how many lines the value takes at most, so a field in a fixed slot stays in it.
 * @param valueTag the value's own test tag.
 * @param holdsDetail whether the field keeps a line for its [detail] while it has none, so one that
 *   arrives later moves nothing.
 * @param onTap opens the page the field sums up on a tap, such as the saves' history, without
 *   moving the controller's focus.
 */
@Composable
fun Field(
  value: String?,
  modifier: Modifier = Modifier,
  name: String? = null,
  detail: String? = null,
  maxLines: Int = Int.MAX_VALUE,
  valueTag: String? = null,
  holdsDetail: Boolean = false,
  onTap: (() -> Unit)? = null,
) {
  Column(
    modifier
      .semantics(mergeDescendants = true) {}
      .then(if (onTap != null) Modifier.touchOnly(onTap = onTap) else Modifier),
  ) {
    if (name != null) {
      Text(name, Modifier.padding(bottom = Space.xxs), role = TextRole.Small, quiet = true)
    }
    if (value != null) {
      Text(
        value,
        if (valueTag != null) Modifier.testTag(valueTag) else Modifier,
        role = TextRole.Body,
        maxLines = maxLines,
      )
    } else {
      PlaceholderText(TextRole.Body, width = PlaceholderValueWidth)
    }
    if (detail != null) {
      Text(detail, role = TextRole.Body, quiet = true, maxLines = maxLines)
    } else if (holdsDetail) {
      // An empty line, for its height.
      Text(" ", Modifier.clearAndSetSemantics {}, role = TextRole.Body, maxLines = 1)
    }
  }
}

private val PlaceholderValueWidth = 96.dp
