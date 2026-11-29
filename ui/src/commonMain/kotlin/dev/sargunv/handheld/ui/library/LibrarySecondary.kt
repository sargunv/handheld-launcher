package dev.sargunv.handheld.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Description

/**
 * Library's lower screen: the description its holder keeps of the focused game, or on a tab of
 * platforms or collections the focused one, or inside one, that one until a game has focus. A
 * platform takes its tone.
 *
 * The descriptions are the places' shared ones, which Home's lower screen shows too.
 */
@Composable
internal fun LibrarySecondary(state: AppState) {
  val view = libraryModel(state)
  val description by view.description.collectAsStateWithLifecycle()
  // The tone goes with the description, so it never shows one item in another's tone.
  val inPlatform = (view.source as? GridSource.OfShelf)?.shelf is LibraryShelf.OfPlatform
  PlatformTone(
    when (val shown = description) {
      is Description.OfPlatform -> shown.platform.slug
      is Description.OfGame -> shown.game.platformSlug.takeIf { inPlatform }
      else -> null
    },
  )
  Description(state, description)
}
