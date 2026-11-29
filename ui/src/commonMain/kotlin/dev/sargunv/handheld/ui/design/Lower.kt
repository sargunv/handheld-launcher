package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The lower screen's page: its [content] in a column inside the screen's margins. It adds to what
 * the upper screen shows, such as the focused item at more length, with any [TouchButton]s at its
 * bottom.
 */
@Composable
fun LowerPage(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(
    modifier.fillMaxSize().padding(horizontal = Space.xxl, vertical = Space.xl),
    verticalArrangement = Arrangement.spacedBy(Space.m),
    content = content,
  )
}
