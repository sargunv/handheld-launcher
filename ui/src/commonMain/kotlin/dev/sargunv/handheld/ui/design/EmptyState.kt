package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign

/**
 * What an empty page or list says, in the middle of its room: its [title], which names what's
 * missing, such as "Queue empty", and a [detail] of where to get it.
 */
@Composable
fun EmptyState(title: String, modifier: Modifier = Modifier, detail: String? = null) {
  Box(
    modifier.fillMaxSize().padding(horizontal = Design.metrics.pageMargin),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
      Text(title, role = TextRole.Item, textAlign = TextAlign.Center)
      if (detail != null)
        Text(detail, role = TextRole.Body, quiet = true, textAlign = TextAlign.Center)
    }
  }
}
