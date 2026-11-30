package dev.sargunv.handheld.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Cover
import dev.sargunv.handheld.ui.design.CoverArt
import dev.sargunv.handheld.ui.design.CoverMark
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Picture
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.NOT_ON_SERVER
import dev.sargunv.handheld.ui.places.Screen

/**
 * The lower screen for a game: its screenshots, one at a time, which a tap steps through. A game
 * without any shows its cover.
 */
@Composable
internal fun ColumnScope.GameSecondary(state: AppState, screen: Screen.Game) {
  val game by produceState<LibraryGame?>(null, screen.key) { value = state.data.game(screen.key) }
  val current = game ?: return
  val platformName = rememberPlatformName(state, current)
  val screenshots = (current as? Rom)?.screenshotUrls.orEmpty()
  var index by rememberSaveable(screen.key) { mutableIntStateOf(0) }
  Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
    if (screenshots.isEmpty()) {
      Cover(
        CoverArt(
          current.title,
          current.platformSlug,
          platformName,
          (current as? Rom)?.let { it.coverLargeUrl ?: it.coverSmallUrl },
        ),
        Design.metrics.lowerCoverHeight,
        mark = CoverMark.NotOnServer.takeIf { current is LocalGame },
      )
    } else {
      val shown = index.coerceIn(screenshots.indices)
      Picture(
        screenshots[shown],
        Modifier.testTag("game:screenshot").touchOnly {
          index = (shown + 1) % screenshots.size
        },
        description = "Screenshot ${shown + 1} of ${screenshots.size}",
        aspect = 4f / 3f,
      )
    }
  }
  Row(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(Space.m),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      current.title,
      Modifier.weight(1f),
      role = TextRole.Item,
      maxLines = 1,
    )
    when {
      current is LocalGame ->
        Text(
          NOT_ON_SERVER,
          Modifier.testTag("game:not-on-server"),
          role = TextRole.Body,
          quiet = true,
        )
      screenshots.size > 1 ->
        Text(
          "${index.coerceIn(screenshots.indices) + 1} of ${screenshots.size}",
          role = TextRole.Body,
          quiet = true,
        )
    }
  }
}
