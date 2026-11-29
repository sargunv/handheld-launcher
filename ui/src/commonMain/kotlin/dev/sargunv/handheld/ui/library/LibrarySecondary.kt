package dev.sargunv.handheld.ui.library

import androidx.compose.runtime.Composable
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Focused
import dev.sargunv.handheld.ui.places.GameDescription
import dev.sargunv.handheld.ui.places.ShelfDescription

/**
 * Library's lower screen: it describes the focused game, or on a tab of platforms or collections
 * the focused one, or inside one, that one until a game has focus. A platform takes its tone.
 *
 * The descriptions are the places' shared ones, which Home's lower screen shows too.
 */
@Composable
internal fun LibrarySecondary(state: AppState) {
  val view = state.libraryView
  val game = (state.focused as? Focused.OnGame)?.game
  val summary = view.shelfSummary?.takeIf { view.source == null || view.openedFrom != null }
  PlatformTone((summary?.shelf as? LibraryShelf.OfPlatform)?.platform?.slug)
  when {
    view.source != null && game != null -> GameDescription(state, game)
    summary != null -> {
      val about = (summary.shelf as? LibraryShelf.OfCollection)?.collection?.description
      ShelfDescription(summary.shelf.title, summary.games, summary.onDevice, about)
    }
  }
}
