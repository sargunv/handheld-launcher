package dev.sargunv.handheld.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import dev.sargunv.handheld.data.settings.LibraryFilter
import dev.sargunv.handheld.data.settings.LibrarySort
import dev.sargunv.handheld.ui.design.ChoiceRows
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.LetterJump
import dev.sargunv.handheld.ui.design.ListRow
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
    Column {
      OpenWithRows(state, shelf, choices.orEmpty(), "menu:open-with", onDismissRequest)
    }
  }
}

/**
 * A grid's options: its sorts, its filters when [source] has them, each choice a row of its own,
 * the A–Z jump while it sorts by name, and inside a platform or collection, its Open with. The sort
 * and the filter change in place, and the grid keeps them; the jump and Open with close the
 * options.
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
    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
      ChoiceRows(
        "options:sort",
        "Sort by",
        LibrarySort.entries,
        current.sort,
        choiceKey = { it.key },
        label = { it.title },
        onChoose = { view.setView(source, current.copy(sort = it)) },
      )
      if (source.filters) {
        ChoiceRows(
          "options:filter",
          "Show",
          LibraryFilter.entries,
          current.filter,
          choiceKey = { it.key },
          label = { it.label },
          onChoose = { view.setView(source, current.copy(filter = it)) },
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

/** A choice's part of its row's key, such as `recently-added`. */
private val Enum<*>.key: String
  get() = name.replace(Regex("(?<=.)([A-Z])"), "-$1").lowercase()
