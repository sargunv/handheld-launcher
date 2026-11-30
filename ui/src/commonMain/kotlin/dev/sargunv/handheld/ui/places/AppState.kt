package dev.sargunv.handheld.ui.places

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.romm.RommAccount
import dev.sargunv.handheld.data.romm.RommState
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.ui.AppPlatform
import dev.sargunv.handheld.ui.achievements.RetroAchievementsState
import dev.sargunv.handheld.ui.downloads.DownloadsModel
import dev.sargunv.handheld.ui.home.HomeModel
import dev.sargunv.handheld.ui.library.LibraryModel
import dev.sargunv.handheld.ui.library.OpenedFrom
import dev.sargunv.handheld.ui.manual.ManualReaderState
import dev.sargunv.handheld.ui.navigation.Navigator
import dev.sargunv.handheld.ui.search.SearchModel
import dev.sargunv.handheld.ui.settings.SettingsView
import dev.sargunv.handheld.ui.signin.SignInState
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * What the app's two screens show, over [data] and [platform], for as long as the app's window
 * shows: the navigation, the place shown, the sign-in, and what else really is app-wide.
 *
 * Each screen's own state is in its holder, which the [navigator] keeps for the screen's back stack
 * entry. The holders do their work in scopes on [holderContext], the UI's dispatcher.
 */
@Stable
class AppState(
  val data: HandheldData,
  val platform: AppPlatform,
  private val holderContext: CoroutineContext = Dispatchers.Main.immediate,
) {
  /** The RetroAchievements sign-in's fields, on platforms whose games can earn achievements. */
  val retroAchievements: RetroAchievementsState? =
    platform.retroAchievements?.let(::RetroAchievementsState)

  val navigator = Navigator<Screen>(Screen.Places)
  var place: Place by mutableStateOf(Place.Home)

  /** A new scope for a holder, which the holder cancels when it's cleared. */
  internal fun holderScope(): CoroutineScope = CoroutineScope(holderContext + SupervisorJob())

  /**
   * The Library's holder, in the store of the Places entry, which is the back stack's first and
   * never leaves it. The Library's screens get the same one with `libraryModel`.
   */
  internal val libraryView: LibraryModel
    get() =
      ViewModelProvider.create(
          navigator.owner(Navigator.contentKey(Screen.Places)),
          LibraryModel.factory(this),
        )[LibraryModel::class]

  /** Home's holder, in the Places entry's store, as Home's screens get it with `homeModel`. */
  internal val home: HomeModel
    get() =
      ViewModelProvider.create(
          navigator.owner(Navigator.contentKey(Screen.Places)),
          HomeModel.factory(this),
        )[HomeModel::class]

  /**
   * Downloads' holder, in the Places entry's store, as its screens get it with `downloadsModel`.
   */
  internal val downloads: DownloadsModel
    get() =
      ViewModelProvider.create(
          navigator.owner(Navigator.contentKey(Screen.Places)),
          DownloadsModel.factory(this),
        )[DownloadsModel::class]

  /** Search's holder, while Search is on the back stack. */
  internal val search: SearchModel?
    get() =
      if (Screen.Search in navigator.backStack) {
        ViewModelProvider.create(
            navigator.owner(Navigator.contentKey(Screen.Search)),
            SearchModel.factory(this),
          )[SearchModel::class]
      } else {
        null
      }

  val settingsView = SettingsView()

  /**
   * Where each manual read is at, by its game, so both screens and a return share it. It lasts as
   * long as the app runs, and only a ROM has a manual, so nothing of it goes through the adopt
   * step.
   */
  internal val manualReaders = mutableMapOf<GameKey, ManualReaderState>()

  /** The sign-in that shows while the device isn't signed in. */
  var signIn: SignInState by mutableStateOf(SignInState(data.romm.signIn, platform.device))
    private set

  private val homeStartRequests = Channel<Unit>(Channel.CONFLATED)

  private val playRequests = MutableSharedFlow<GameKey>(extraBufferCapacity = 1)

  /** The games a touch on the lower screen asked to play, which the game's page starts. */
  internal val plays: Flow<GameKey> = playRequests.asSharedFlow()

  /** Asks the page of [game], which shows on the upper screen, to play it. */
  fun requestPlay(game: GameKey) {
    playRequests.tryEmit(game)
  }

  /** The requests to start over on Home, which [MainPrimary] carries out. */
  internal val homeStarts: Flow<Unit> = homeStartRequests.receiveAsFlow()

  /**
   * Shows [next]. Leaving the Library closes a shelf that Home opened, since Back on it goes Home.
   */
  fun showPlace(next: Place) {
    if (next == place) return
    if (place == Place.Library && libraryView.openedFrom == OpenedFrom.Home) libraryView.close()
    place = next
  }

  /**
   * Opens the games of the shelf with [shelfKey] on Library's [tab], as if the player had opened it
   * there. Back on it returns to where it was opened [from].
   */
  fun openShelf(tab: LibraryTab, shelfKey: String, from: OpenedFrom = OpenedFrom.Tab) {
    showPlace(Place.Library)
    libraryView.tab = tab
    libraryView.open(tab, shelfKey, from)
  }

  /** Goes to [next] from the main menu: the screens over the places close, and [next] shows. */
  fun goTo(next: Place) {
    navigator.backToStart()
    showPlace(next)
  }

  /** Opens search over the current screen, unless it's what shows. */
  fun openSearch() {
    if (navigator.current != Screen.Search) navigator.push(Screen.Search)
  }

  /**
   * Starts over on Home, as the system's HOME does for a launcher: the screens over the places
   * close, and Home shows from its top with focus on its first item.
   */
  fun goHome() {
    homeStartRequests.trySend(Unit)
  }

  /**
   * Signs out of the server and goes to the sign-in, which offers the same server again. The games
   * on the device, their saves and the library cache stay. The downloads not yet done leave the
   * queue, since they're games of this server, unless [keepQueue], for signing in again to the same
   * one: they wait for the sign-in, and a sign-in to another server drops them then. The next
   * sign-in opens on Home.
   */
  fun signOut(keepQueue: Boolean = false) {
    val address = data.romm.account?.credentials?.baseUrl.orEmpty()
    data.signOut(keepQueue)
    signIn = SignInState(data.romm.signIn, platform.device, address)
    navigator.backToStart()
    place = Place.Home
  }
}

/**
 * The game [key] names, when a screen's state has it in memory now: the focused item's description,
 * a search's results, the download queue's games, or the recent games. A screen shows it on its
 * first frame while it reads the game.
 */
internal fun AppState.gameInMemory(key: GameKey): LibraryGame? {
  val described =
    listOfNotNull(
        home.description.value,
        if (place == Place.Library) libraryView.description.value else null,
      )
      .filterIsInstance<Description.OfGame>()
      .map { it.game }
  return (described +
      search?.results?.value.orEmpty() +
      downloads.roms.value?.values.orEmpty() +
      data.recentlyPlayed.value.orEmpty() +
      data.recentlyAdded.value.orEmpty())
    .find { it.key == key }
}

/** Whether this is signed in, or null when it isn't known yet. */
internal val RommState.signedIn: Boolean?
  get() =
    when (this) {
      RommState.Unknown -> null
      RommState.SignedOut -> false
      is RommAccount -> true
    }
