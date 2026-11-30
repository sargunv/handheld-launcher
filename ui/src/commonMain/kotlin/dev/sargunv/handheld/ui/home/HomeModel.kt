package dev.sargunv.handheld.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.library.CollectionShelf
import dev.sargunv.handheld.data.library.PlatformShelf
import dev.sargunv.handheld.data.settings.HomeShelf
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.ui.design.Field
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.game.AppCatalog
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Description
import dev.sargunv.handheld.ui.places.FocusRest
import dev.sargunv.handheld.ui.places.Focused
import dev.sargunv.handheld.ui.places.Place
import dev.sargunv.handheld.ui.places.descriptionOf
import dev.sargunv.handheld.ui.places.key
import dev.sargunv.handheld.ui.places.label
import dev.sargunv.handheld.ui.places.rememberNow
import dev.sargunv.handheld.ui.places.rested
import dev.sargunv.handheld.ui.places.shownStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/** An item on Home, by its key: a game on a shelf, a platform or a collection. */
@Immutable
internal sealed interface HomeItem {
  data class Game(val shelf: HomeShelf, val game: GameKey) : HomeItem

  data class Platform(val id: Long) : HomeItem

  data class Collection(val kind: CollectionKind, val id: Long) : HomeItem
}

/** The shelf [this] is on. */
internal val HomeItem.shelf: HomeShelf
  get() =
    when (this) {
      is HomeItem.Game -> shelf
      is HomeItem.Platform -> HomeShelf.Platforms
      is HomeItem.Collection -> HomeShelf.Collections
    }

/** What Home's shelves hold, as the library cache last had them. */
@Immutable
internal class HomeShelves(
  val played: List<LibraryGame>,
  val platforms: List<PlatformShelf>,
  val collections: List<CollectionShelf>,
  val added: List<LibraryGame>,
) {
  fun isEmpty(shelf: HomeShelf) =
    when (shelf) {
      HomeShelf.RecentlyPlayed -> played.isEmpty()
      HomeShelf.Platforms -> platforms.isEmpty()
      HomeShelf.Collections -> collections.isEmpty()
      HomeShelf.RecentlyAdded -> added.isEmpty()
    }

  val hasGames: Boolean
    get() = HomeShelf.entries.any { !isEmpty(it) }

  /** The item [item] names, or null when it's no longer on the shelves. */
  fun find(item: HomeItem): Focused? =
    when (item) {
      is HomeItem.Game ->
        (if (item.shelf == HomeShelf.RecentlyPlayed) played else added)
          .find { it.key == item.game }
          ?.let(Focused::OnGame)
      is HomeItem.Platform ->
        platforms.find { it.platform.id == item.id }?.platform?.let(Focused::OnPlatform)
      is HomeItem.Collection ->
        collections
          .find { it.collection.kind == item.kind && it.collection.id == item.id }
          ?.collection
          ?.let(Focused::OnCollection)
    }

  companion object {
    /** The shelves from the data layer's hot state, or null while any of it hasn't been read. */
    fun of(
      played: List<LibraryGame>?,
      added: List<LibraryGame>?,
      platforms: List<PlatformShelf>?,
      collections: List<CollectionShelf>?,
    ): HomeShelves? =
      if (played == null || added == null || platforms == null || collections == null) {
        null
      } else {
        HomeShelves(played, platforms, collections, added)
      }
  }
}

/**
 * Home's state holder: its shelves, the focused item and that item's description.
 *
 * It lives as long as the Places entry is on the back stack, which is the navigator's first and
 * never leaves it, in the store the navigator keeps for that entry. So a Game page over Home leaves
 * it running, and Back finds Home's shelves, focus and description as they were. Home's upper and
 * lower screens both get it with [homeModel]. Starting over on Home doesn't make a new one: it
 * [startOver]s.
 *
 * Its state is all [StateFlow]s whose first values come from the data layer's hot state, so a
 * screen that reads them draws its final layout on its first frame.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class HomeModel(data: HandheldData, apps: AppCatalog, scope: CoroutineScope) :
  ViewModel(scope) {
  /** The shelves, or null until the library cache has been read. */
  val shelves: StateFlow<HomeShelves?> =
    combine(
        data.recentlyPlayed,
        data.recentlyAdded,
        data.shelves.platforms,
        data.shelves.collections,
        HomeShelves::of,
      )
      .stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        HomeShelves.of(
          data.recentlyPlayed.value,
          data.recentlyAdded.value,
          data.shelves.platforms.value,
          data.shelves.collections.value,
        ),
      )

  private val focusedItem = MutableStateFlow<HomeItem?>(null)

  /**
   * The key of the item that last had focus, which stays while a dialog or a screen over it does.
   */
  val focusedKey: StateFlow<HomeItem?> = focusedItem.asStateFlow()

  /**
   * The item that has focus, or null when nothing has, it's no longer on the shelves, or its shelf
   * is hidden.
   */
  val focused: StateFlow<Focused?> =
    combine(focusedItem, shelves, data.settings.settings) { item, shelves, settings ->
        item?.takeIf { it.shelf in settings.home.visible }?.let { shelves?.find(it) }
      }
      .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  /** The description of what has [focused], once focus has rested on it for [FocusRest]. */
  val description: StateFlow<Description> =
    focused
      .rested(keyOf = { it?.key })
      .flatMapLatest { data.descriptionOf(it, apps) }
      .stateIn(viewModelScope, SharingStarted.Eagerly, Description.None)

  /** Notes that [item] has focus. */
  fun focus(item: HomeItem) {
    focusedItem.value = item
  }

  /** Forgets the focused item, as Home starts over from its top. */
  fun startOver() {
    focusedItem.value = null
  }

  companion object {
    /** Makes the [state]'s Home holder. */
    fun factory(state: AppState) = viewModelFactory {
      initializer { HomeModel(state.data, state.platform.apps, state.holderScope()) }
    }
  }
}

/**
 * Home's holder, from the current entry's store, the Places entry's, as [AppState.home] gets it.
 */
@Composable
internal fun homeModel(state: AppState): HomeModel =
  viewModel(factory = remember(state) { HomeModel.factory(state) })

/**
 * Home's lower screen: the description Home's holder keeps of the focused item, or while nothing
 * has focus, as before the first sync brings games, what Home is and where the library's sync is.
 */
@Composable
internal fun HomeSecondary(state: AppState) {
  val description by homeModel(state).description.collectAsStateWithLifecycle()
  if (description == Description.None) HomeIntro(state) else Description(state, description)
}

/** What Home holds, and where the library's sync is, such as "Syncing" or "Synced just now". */
@Composable
private fun HomeIntro(state: AppState) {
  val romm = state.data.romm
  val sync by romm.sync.collectAsStateWithLifecycle()
  val lastSynced by romm.lastSynced.collectAsStateWithLifecycle()
  val now = rememberNow(state.data.clock, lastSynced)
  LowerPage {
    Text(Place.Home.title, Modifier.semantics { heading() }, role = TextRole.Display, maxLines = 1)
    Text(
      "The games you played last, your platforms and collections, and the newest on your server",
      role = TextRole.Body,
      quiet = true,
      maxLines = 3,
    )
    Field(shownStatus(sync, lastSynced, now) ?: sync.label, name = "Library", maxLines = 1)
  }
}
