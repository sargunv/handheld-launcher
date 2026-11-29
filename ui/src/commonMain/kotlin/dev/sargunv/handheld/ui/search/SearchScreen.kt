package dev.sargunv.handheld.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.ui.design.CoverGrid
import dev.sargunv.handheld.ui.design.CoverTile
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.TextField
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.focus.LocalFocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.library.gameTag
import dev.sargunv.handheld.ui.library.statusOf
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Focused
import dev.sargunv.handheld.ui.places.ItemMenu
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.SyncHintBar
import dev.sargunv.handheld.ui.places.coverArt
import dev.sargunv.handheld.ui.places.coverDescription
import dev.sargunv.handheld.ui.places.coverMark
import dev.sargunv.handheld.ui.places.describes
import dev.sargunv.handheld.ui.places.gameFacts
import dev.sargunv.handheld.ui.places.platformName
import dev.sargunv.handheld.ui.places.rememberPlatformNames
import kotlinx.coroutines.launch

/** The focus key of Search's text entry. */
private const val FIELD_KEY = "search:field"

/**
 * Search, which Y opens from any launcher screen: a text entry, editing as it opens, and under it a
 * grid of the games whose titles match, from the server's library and the local games, as the
 * player types. It works offline. A opens a game's page and X its menu, as in the Library; Y goes
 * back to the entry.
 */
@Composable
internal fun SearchScreen(state: AppState) {
  val field = rememberTextFieldState()
  // The entry edits as Search first opens, not as the player comes back to it from a game.
  var opened by rememberSaveable { mutableStateOf(false) }
  // Null until the first results come, as when the player comes back from a game: the entry and
  // the grid wait for them, so focus goes back to the game it was on rather than to the entry.
  val results: List<LibraryGame>? by
    remember(state.data) { state.data.search.results(snapshotFlow { field.text.toString() }) }
      .collectAsState(null)
  val query = field.text.toString()
  val statuses by
    remember(state.data) { state.data.downloads.statuses() }.collectAsState(emptyMap())
  val names = rememberPlatformNames(state)
  val scope = rememberCoroutineScope()
  var menuFor by remember { mutableStateOf<Focused?>(null) }
  val focusedGame = state.focused as? Focused.OnGame

  FocusScope(Modifier.fillMaxSize(), initialFocus = FIELD_KEY) {
    val searchScope = LocalFocusScope.current
    Column(
      Modifier.fillMaxSize().onAction { action ->
        when {
          action == Action.Menu && focusedGame != null -> menuFor = focusedGame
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
            ),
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
                  Modifier.describes(state, Focused.OnGame(game)),
                  facts = gameFacts(game, platform),
                  mark = coverMark(game, status),
                  description = coverDescription(game, status),
                  onConfirm = { state.navigator.push(Screen.Game(game.key, game.title)) },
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
