package dev.sargunv.handheld.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import dev.sargunv.handheld.data.settings.LibraryFilter
import dev.sargunv.handheld.data.settings.LibrarySort
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.LetterJump
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.SettingRow
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.game.OpenWithScope
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Screen

/**
 * The Open with choices for [shelf]'s games, each a label and what it opens for, or null while they
 * load. A collection's games open by platform, so it has one for each platform among them.
 */
@Composable
private fun openWithChoices(
  state: AppState,
  shelf: LibraryShelf,
): List<Pair<String, OpenWithScope>>? =
  when (shelf) {
    is LibraryShelf.OfPlatform -> listOf("Open with" to OpenWithScope.Platform(shelf.platform.slug))
    is LibraryShelf.OfCollection -> {
      val among = state.libraryView.platformsOf(shelf.collection)
      among?.map { platform ->
        val label = if (among.size == 1) "Open with" else "Open ${platform.name} games with"
        label to OpenWithScope.Collection(shelf.collection.launchId, platform.slug)
      }
    }
  }

/** Rows that open Open with for each of [choices], with the keys `$prefix` or `$prefix:<slug>`. */
@Composable
private fun OpenWithRows(
  state: AppState,
  shelf: LibraryShelf,
  choices: List<Pair<String, OpenWithScope>>,
  prefix: String,
  onChosen: () -> Unit,
) {
  for ((label, scope) in choices) {
    val key =
      when (scope) {
        is OpenWithScope.Collection -> "$prefix:${scope.platform.value}"
        else -> prefix
      }
    ListRow(
      key,
      label,
      onConfirm = {
        onChosen()
        state.navigator.push(Screen.OpenWith(scope, shelf.title))
      },
    )
  }
}

/** The menu on a platform or a collection: Open with, for all of its games. */
@Composable
internal fun ShelfMenu(state: AppState, shelf: LibraryShelf, onDismissRequest: () -> Unit) {
  val choices = openWithChoices(state, shelf)
  Dialog(onDismissRequest, title = shelf.title) {
    // It scrolls with focus, so a collection of many platforms still reaches the last.
    Column(Modifier.verticalScroll(rememberScrollState())) {
      OpenWithRows(state, shelf, choices.orEmpty(), "menu:open-with", onDismissRequest)
    }
  }
}

/**
 * A grid's options: its sort, its filter when [source] has one, the A–Z jump while it sorts by
 * name, and inside a platform or collection, its Open with. The sort and the filter change in
 * place, and the grid keeps them; the jump and Open with close the options.
 */
@Composable
internal fun GridOptions(
  state: AppState,
  source: GridSource,
  title: String,
  onDismissRequest: () -> Unit,
) {
  val view = state.libraryView
  val current = view.viewOf(source)
  val letters = view.grid?.index?.keys.orEmpty().toList()
  val shelf = (source as? GridSource.OfShelf)?.shelf
  Dialog(onDismissRequest, title = title) {
    // It scrolls with focus, so a short screen still reaches the last option.
    Column(
      Modifier.verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(Space.xxs),
    ) {
      SettingRow(
        "options:sort",
        "Sort",
        current.sort.title,
        onConfirm = { view.setView(source, current.copy(sort = current.sort.next())) },
      )
      if (source.filters) {
        SettingRow(
          "options:filter",
          "Show",
          current.filter.label,
          onConfirm = { view.setView(source, current.copy(filter = current.filter.next())) },
        )
      }
      if (letters.isNotEmpty()) {
        LetterJump(
          "options:jump",
          letters,
          onJump = { letter ->
            onDismissRequest()
            view.jumpTo(letter)
          },
        )
      }
      if (shelf != null) {
        val choices = openWithChoices(state, shelf)
        OpenWithRows(state, shelf, choices.orEmpty(), "options:open-with", onDismissRequest)
      }
    }
  }
}

/** What a grid's filter shows, as its option says it. */
private val LibraryFilter.label: String
  get() =
    when (this) {
      LibraryFilter.All -> "All games"
      LibraryFilter.OnDevice -> "On this device"
      LibraryFilter.NotOnDevice -> "Not on this device"
    }

private fun LibrarySort.next() = LibrarySort.entries[(ordinal + 1) % LibrarySort.entries.size]

private fun LibraryFilter.next() = LibraryFilter.entries[(ordinal + 1) % LibraryFilter.entries.size]
