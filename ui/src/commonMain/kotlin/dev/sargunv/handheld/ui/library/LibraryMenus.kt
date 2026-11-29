package dev.sargunv.handheld.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.settings.LibraryFilter
import dev.sargunv.handheld.data.settings.LibrarySort
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.DialogTitle
import dev.sargunv.handheld.ui.design.LetterJump
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.SettingRow
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.game.GameActions
import dev.sargunv.handheld.ui.game.GameDialog
import dev.sargunv.handheld.ui.game.GameMenu
import dev.sargunv.handheld.ui.game.OpenWithScope
import dev.sargunv.handheld.ui.game.RemoveDialog
import dev.sargunv.handheld.ui.game.UploadDialog
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.signin.AllowUploadsDialog
import kotlinx.coroutines.flow.flowOf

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

/**
 * The menu on a game in a grid: the Game screen's menu, with its questions, such as before removing
 * the game.
 */
@Composable
internal fun LibraryGameMenu(state: AppState, game: LibraryGame, onDismissRequest: () -> Unit) {
  val scope = rememberCoroutineScope()
  val actions = remember(game) { GameActions(state, scope).apply { dialog = GameDialog.Menu } }
  val status by
    remember(game) {
        when (game) {
          is Rom -> state.data.downloads.status(game)
          is LocalGame -> flowOf(RomStatus.OnDevice(game.path))
        }
      }
      .collectAsState(null)
  val uploading = state.data.uploads.upload.collectAsState().value?.isRunning == true
  fun close() {
    actions.dialog = null
    onDismissRequest()
  }
  when (val dialog = actions.dialog) {
    GameDialog.Menu ->
      GameMenu(
        game,
        status,
        uploading,
        onDismissRequest = ::close,
        onCancelDownload = {
          close()
          if (game is Rom) state.data.downloads.cancel(game.id)
        },
        onRemove = { actions.dialog = GameDialog.Remove },
        onUpload = {
          actions.dialog = null
          actions.askToUpload()
        },
        onOpenWith = {
          close()
          state.navigator.push(Screen.OpenWith(OpenWithScope.Game(game.key), game.title))
        },
      )
    GameDialog.Remove ->
      RemoveDialog(game, ::close) {
        // The menu stays until the removal is done, to show why it removed nothing if it didn't.
        actions.remove(game)
        actions.dialog = null
      }
    is GameDialog.Upload ->
      if (game is LocalGame) {
        UploadDialog(game, ::close) {
          actions.upload(game, dialog.access)
          close()
        }
      }
    is GameDialog.AllowUploads ->
      AllowUploadsDialog(
        dialog.reason,
        onSignInAgain = {
          close()
          state.signOut(allowUploads = true, keepQueue = true)
        },
        onDismissRequest = ::close,
      )
    GameDialog.Leave,
    null -> {
      // What the Game page would note, such as an account that may not upload, shows here before
      // the menu goes, since a grid has nowhere else to show it.
      val note = actions.notes.firstOrNull()
      if (note != null) {
        Dialog(onDismissRequest, initialFocus = "game-menu:note:ok") {
          Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            DialogTitle(note)
            Button("game-menu:note:ok", "OK", onConfirm = onDismissRequest)
          }
        }
      }
    }
  }
  // Once it asks and notes nothing more, it's done.
  val done =
    actions.dialog.let { it == null || it == GameDialog.Leave } &&
      !actions.checkingUploads &&
      !actions.removing &&
      actions.notes.isEmpty()
  LaunchedEffect(done) { if (done) onDismissRequest() }
}
