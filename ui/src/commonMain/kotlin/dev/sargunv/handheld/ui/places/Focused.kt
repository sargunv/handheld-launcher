package dev.sargunv.handheld.ui.places

import androidx.compose.runtime.Immutable
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.Platform

/** What the lower screen describes: the item focused on the upper one. */
@Immutable
sealed interface Focused {
  data class OnGame(val game: LibraryGame) : Focused

  data class OnPlatform(val platform: Platform) : Focused

  data class OnCollection(val collection: Collection) : Focused
}

/** What tells the focused item apart from others, as one item stays one across syncs. */
internal val Focused.key: Any
  get() =
    when (this) {
      is Focused.OnGame -> game.key
      is Focused.OnPlatform -> platform.id
      is Focused.OnCollection -> collection.kind to collection.id
    }
