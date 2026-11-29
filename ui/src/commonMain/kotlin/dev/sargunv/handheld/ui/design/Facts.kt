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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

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
          role = TextRole.Facts,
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
