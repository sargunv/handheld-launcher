package dev.sargunv.handheld.ui.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.SyncPageHeader

/**
 * Search, which Y opens from any launcher screen. For now it's only its page, for the search itself
 * to fill: a text entry, and a grid of the games whose titles match.
 */
@Composable
internal fun SearchScreen(state: AppState) {
  Column(Modifier.fillMaxSize()) {
    SyncPageHeader("Search", state)
    Spacer(Modifier.weight(1f))
    HintBar(listOf(Hint(Action.Back, "Back")))
  }
}
