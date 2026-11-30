package dev.sargunv.handheld.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.ui.design.CoverGrid
import dev.sargunv.handheld.ui.design.CoverTile
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextField
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.focus.LocalFocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.library.gameTag
import dev.sargunv.handheld.ui.library.statusOf
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Description
import dev.sargunv.handheld.ui.places.Focused
import dev.sargunv.handheld.ui.places.ItemMenu
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.SyncHintBar
import dev.sargunv.handheld.ui.places.coverArt
import dev.sargunv.handheld.ui.places.coverDescription
import dev.sargunv.handheld.ui.places.coverMark
import dev.sargunv.handheld.ui.places.descriptionOf
import dev.sargunv.handheld.ui.places.gameCount
import dev.sargunv.handheld.ui.places.gameFacts
import dev.sargunv.handheld.ui.places.platformName
import dev.sargunv.handheld.ui.places.rememberPlatformNames
import dev.sargunv.handheld.ui.places.rested
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The focus key of Search's text entry. */
private const val FIELD_KEY = "search:field"

/** What Search's lower screen shows. */
@Immutable
internal sealed interface SearchPage {
  /** Nothing typed yet. */
  data object Start : SearchPage

  /** No game's title matches [query]. */
  data class NoMatches(val query: String) : SearchPage

  /** [count] games match [query], and none of them has focus yet. */
  data class Matches(val query: String, val count: Int) : SearchPage

  /** The focused result's [description]. */
  data class OfGame(val description: Description.OfGame) : SearchPage
}

/**
 * Search's state holder, in the store of its back stack entry, which both screens read: what's
 * typed ([field]), the games whose titles match ([results]), the focused one, and what the lower
 * screen shows of them. Coming back to Search from a game finds it as it was.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SearchModel(data: HandheldData, scope: CoroutineScope) : ViewModel(scope) {
  val field = TextFieldState()

  private val query = snapshotFlow { field.text.toString() }

  /** The games whose titles match, or null until the first results come. */
  val results: StateFlow<List<LibraryGame>?> =
    data.search.results(query).stateIn(viewModelScope, SharingStarted.Eagerly, null)

  private val focusedKey = MutableStateFlow<GameKey?>(null)

  /** The result that has focus, or null while the entry has it. */
  val focused: StateFlow<LibraryGame?> =
    combine(focusedKey, results) { key, results -> results?.find { it.key == key } }
      .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  /** What the lower screen shows: the focused result once focus has rested, or the search. */
  val page: StateFlow<SearchPage> =
    combine(
        query,
        results,
        focused.rested(keyOf = { it?.key }).flatMapLatest {
          data.descriptionOf(it?.let(Focused::OnGame))
        },
      ) { query, results, description ->
        when {
          description is Description.OfGame -> SearchPage.OfGame(description)
          query.isBlank() -> SearchPage.Start
          results.isNullOrEmpty() -> SearchPage.NoMatches(query.trim())
          else -> SearchPage.Matches(query.trim(), results.size)
        }
      }
      .stateIn(viewModelScope, SharingStarted.Eagerly, SearchPage.Start)

  val ready: StateFlow<Boolean> =
    results.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

  /** Notes that the result [key] has focus. */
  fun focus(key: GameKey) {
    focusedKey.value = key
  }

  /** Notes that the entry has focus. */
  fun focusEntry() {
    focusedKey.value = null
  }

  companion object {
    fun factory(state: AppState) = viewModelFactory {
      initializer { SearchModel(state.data, state.holderScope()) }
    }
  }
}

/** Search's holder, from the current entry's store. */
@Composable
internal fun searchModel(state: AppState): SearchModel =
  viewModel(factory = remember(state) { SearchModel.factory(state) })

/**
 * Search, which Y opens from any launcher screen: a text entry, editing as it opens, and under it a
 * grid of the games whose titles match, from the server's library and the local games, as the
 * player types. It works offline. A opens a game's page and X its menu, as in the Library; Y goes
 * back to the entry.
 */
@Composable
internal fun SearchScreen(state: AppState) {
  val model = searchModel(state)
  val field = model.field
  // The entry edits as Search first opens, not as the player comes back to it from a game.
  var opened by rememberSaveable { mutableStateOf(false) }
  // Null until the first results come, as when the player comes back from a game: the entry and
  // the grid wait for them, so focus goes back to the game it was on rather than to the entry.
  val results = model.results.collectAsStateWithLifecycle().value
  val query = field.text.toString()
  val statuses = state.data.statuses.collectAsStateWithLifecycle().value.orEmpty()
  val names = rememberPlatformNames(state)
  val scope = rememberCoroutineScope()
  var menuFor by remember { mutableStateOf<Focused?>(null) }
  val focusedGame = model.focused.collectAsStateWithLifecycle().value?.let(Focused::OnGame)

  FocusScope(Modifier.fillMaxSize(), initialFocus = FIELD_KEY) {
    val searchScope = LocalFocusScope.current
    Column(
      Modifier.fillMaxSize().onAction { action ->
        when {
          // Y on Search goes back to its entry, rather than opening another search.
          action == Action.Search -> scope.launch { searchScope?.focus(FIELD_KEY) }
          else -> return@onAction false
        }
        true
      },
    ) {
      PageHeader("Search")
      val shown = results
      if (shown == null) {
        Spacer(Modifier.weight(1f))
      } else {
        TextField(
          FIELD_KEY,
          field,
          label = "Title",
          placeholder = "Any part of a title",
          keyboardOptions =
            KeyboardOptions(
              capitalization = KeyboardCapitalization.None,
              imeAction = ImeAction.Search,
            ),
          onSubmit = {},
          modifier =
            Modifier.padding(
                start = Design.metrics.pageMargin,
                end = Design.metrics.pageMargin,
                top = Space.m,
              )
              .onFocusChanged { if (it.hasFocus) model.focusEntry() },
          editOnStart = !opened,
        )
        LaunchedEffect(Unit) { opened = true }
        Box(Modifier.fillMaxWidth().weight(1f)) {
          when {
            query.isBlank() ->
              EmptyState("Search by title", detail = "Your library and local games")
            shown.isEmpty() -> EmptyState("No matches", detail = "“${query.trim()}”")
            else ->
              CoverGrid(
                shown,
                key = ::gameTag,
                art = { coverArt(it, platformName(it, names)) },
                height = Design.metrics.gridCoverHeight,
                modifier = Modifier.fillMaxSize().testTag("search:results"),
              ) { game, aspect ->
                val status = statusOf(game, statuses)
                val platform = platformName(game, names)
                CoverTile(
                  gameTag(game),
                  coverArt(game, platform),
                  Design.metrics.gridCoverHeight,
                  Modifier.onFocusChanged { if (it.isFocused) model.focus(game.key) },
                  facts = gameFacts(game, platform),
                  mark = coverMark(game, status),
                  description = coverDescription(game, status),
                  onConfirm = { state.navigator.push(Screen.Game(game.key, game.title)) },
                  // Its own, so the menu is this game's however focus came here, as by a press.
                  onAction = { action ->
                    if (action == Action.Menu) menuFor = Focused.OnGame(game)
                    action == Action.Menu
                  },
                  aspect = aspect,
                )
              }
          }
        }
      }
      SyncHintBar(
        state,
        buildList {
          if (focusedGame != null) {
            add(Hint(Action.Confirm, "Open"))
            add(Hint(Action.Menu, "Menu"))
          }
          add(Hint(Action.Search, "Search"))
          add(Hint(Action.Back, "Back"))
        },
      )
    }
    menuFor?.let { item -> ItemMenu(state, item, scope, onDismissRequest = { menuFor = null }) }
  }
}

/**
 * Search's lower screen: the focused result, as Home describes a game, or until one has focus, what
 * the search has found.
 */
@Composable
internal fun SearchSecondary(state: AppState) {
  when (val page = searchModel(state).page.collectAsStateWithLifecycle().value) {
    is SearchPage.OfGame -> Description(state, page.description)
    else ->
      LowerPage {
        Text("Search", Modifier.semantics { heading() }, role = TextRole.Display, maxLines = 1)
        Text(
          when (page) {
            SearchPage.Start -> "Finds games by title in your library and local games, offline"
            is SearchPage.NoMatches -> "No titles match “${page.query}”"
            is SearchPage.Matches ->
              "${gameCount(page.count)} ${if (page.count == 1) "matches" else "match"} " +
                "“${page.query}”"
            is SearchPage.OfGame -> ""
          },
          role = TextRole.Body,
          quiet = true,
          maxLines = 2,
        )
      }
  }
}
