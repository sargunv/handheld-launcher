package dev.sargunv.handheld.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.downloads.formatSize
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.ConfirmDialog
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.DialogTitle
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.NOT_ON_SERVER
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.signin.AllowUploadsDialog
import kotlinx.coroutines.flow.flowOf

/** The dialog [actions] has open over the Game screen for [game], if any. */
@Composable
internal fun GameDialogs(
  state: AppState,
  screen: Screen.Game,
  game: LibraryGame?,
  status: RomStatus?,
  uploading: Boolean,
  actions: GameActions,
) {
  val close = { actions.dialog = null }
  if (actions.dialog == GameDialog.Leave) {
    LeaveDialog(
      screen.title,
      onStay = close,
      onLeave = {
        close()
        state.navigator.back()
      },
    )
  } else if (game != null) {
    GameMenuDialogs(state, game, status, uploading, actions, onClose = close)
  }
}

/**
 * A game's menu on its own, over a screen other than its page, such as a grid or Home: the Game
 * page's menu, with its questions, until it's done. What the page would note, such as why a removal
 * removed nothing, shows before it goes, since the screen has nowhere else to show it.
 *
 * @param gamePage offers the Game page, for a screen where confirming plays the game.
 */
@Composable
internal fun GameItemMenu(
  state: AppState,
  game: LibraryGame,
  onDismissRequest: () -> Unit,
  gamePage: Boolean = false,
) {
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
  val note = actions.notes.firstOrNull()
  if (actions.dialog == null && note != null) {
    Dialog(onDismissRequest, initialFocus = "game-menu:note:ok") {
      Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        DialogTitle(note)
        Button("game-menu:note:ok", "OK", onConfirm = onDismissRequest)
      }
    }
  }
  GameMenuDialogs(
    state,
    game,
    status,
    uploading,
    actions,
    onClose = onDismissRequest,
    onGamePage =
      if (gamePage) ({ state.navigator.push(Screen.Game(game.key, game.title)) }) else null,
  )
  // Once it asks, does and notes nothing more, it's done.
  val done = actions.dialog == null && !actions.checkingUploads && !actions.removing && note == null
  LaunchedEffect(done) { if (done) onDismissRequest() }
}

/**
 * The menu [actions] has open for [game] and the questions it leads to, wherever it opened.
 * [onClose] closes it; a choice that goes on to a question or work keeps it until that's done.
 *
 * @param onGamePage offers the Game page, which this opens.
 */
@Composable
private fun GameMenuDialogs(
  state: AppState,
  game: LibraryGame,
  status: RomStatus?,
  uploading: Boolean,
  actions: GameActions,
  onClose: () -> Unit,
  onGamePage: (() -> Unit)? = null,
) {
  fun push(next: Screen) {
    onClose()
    state.navigator.push(next)
  }
  when (val dialog = actions.dialog) {
    GameDialog.Menu ->
      GameMenu(game, status, uploading, onGamePage != null, onDismissRequest = onClose) { choice ->
        when (choice) {
          GameMenuChoice.GamePage -> {
            onClose()
            onGamePage?.invoke()
          }
          GameMenuChoice.OpenWith -> push(Screen.OpenWith(OpenWithScope.Game(game.key), game.title))
          GameMenuChoice.Remove -> actions.dialog = GameDialog.Remove
          GameMenuChoice.CancelDownload -> {
            onClose()
            if (game is Rom) state.data.downloads.cancel(game.id)
          }
          GameMenuChoice.Upload -> {
            actions.dialog = null
            actions.askToUpload()
          }
          GameMenuChoice.Manual -> if (game is Rom) push(Screen.Manual(game.id, game.title))
          GameMenuChoice.Details -> push(Screen.Details(game.key, game.title))
        }
      }
    GameDialog.Remove ->
      RemoveDialog(game, onClose) {
        actions.dialog = null
        actions.remove(game)
      }
    is GameDialog.Upload ->
      if (game is LocalGame) {
        UploadDialog(game, onClose) {
          actions.dialog = null
          actions.upload(game, dialog.access)
        }
      }
    is GameDialog.AllowUploads ->
      AllowUploadsDialog(
        dialog.reason,
        onSignInAgain = {
          onClose()
          state.signOut(allowUploads = true, keepQueue = true)
        },
        onDismissRequest = onClose,
      )
    GameDialog.Leave,
    null -> Unit
  }
}

/** What the Game screen's menu offers, by its row's key and label. */
internal enum class GameMenuChoice(val key: String, val label: String) {
  GamePage("game-page", "Game page"),
  OpenWith("open-with", "Open with"),
  Remove("remove", "Remove from device"),
  CancelDownload("cancel", "Cancel download"),
  Upload("upload", "Upload to RomM"),
  Manual("manual", "Manual"),
  Details("details", "Details"),
}

/**
 * What the menu offers for [game] in [status]: Open with, then what its state allows, the manual
 * where RomM has one, and Details. Download and Retry are the primary action, so it doesn't repeat
 * them. Uploads run one at a time, so it offers none while one is [uploading]. A menu away from the
 * page offers the [gamePage] first.
 */
internal fun gameMenu(
  game: LibraryGame,
  status: RomStatus?,
  uploading: Boolean,
  gamePage: Boolean = false,
) = buildList {
  if (gamePage) add(GameMenuChoice.GamePage)
  add(GameMenuChoice.OpenWith)
  when (status) {
    is RomStatus.OnDevice -> add(GameMenuChoice.Remove)
    RomStatus.Queued,
    is RomStatus.Downloading,
    is RomStatus.Failed -> if (game is Rom) add(GameMenuChoice.CancelDownload)
    RomStatus.NotOnDevice,
    null -> Unit
  }
  // A disc set's other files would stay behind, since the upload sends one file.
  if (game is LocalGame && game.otherFiles.isEmpty() && !uploading) add(GameMenuChoice.Upload)
  if (game is Rom && game.manualUrl != null) add(GameMenuChoice.Manual)
  add(GameMenuChoice.Details)
}

/** The Game screen's menu, headed with [game]'s title, which [onChoose] carries out. */
@Composable
private fun GameMenu(
  game: LibraryGame,
  status: RomStatus?,
  uploading: Boolean,
  gamePage: Boolean,
  onDismissRequest: () -> Unit,
  onChoose: (GameMenuChoice) -> Unit,
) {
  Dialog(onDismissRequest, title = game.title) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
      for (choice in gameMenu(game, status, uploading, gamePage)) {
        ListRow("menu:${choice.key}", choice.label, onConfirm = { onChoose(choice) })
      }
    }
  }
}

/** Asks before removing [game] from the device. */
@Composable
private fun RemoveDialog(game: LibraryGame, onDismissRequest: () -> Unit, onRemove: () -> Unit) {
  ConfirmDialog(
    "remove",
    "Remove ${game.title}?",
    "Remove",
    onConfirm = onRemove,
    onDismissRequest = onDismissRequest,
    fact =
      when (game) {
        is Rom -> "Saves stay here and on RomM"
        is LocalGame -> "$NOT_ON_SERVER · Can't download it again"
      },
  )
}

/** Asks before uploading [game] to RomM. */
@Composable
private fun UploadDialog(game: LocalGame, onDismissRequest: () -> Unit, onUpload: () -> Unit) {
  ConfirmDialog(
    "upload",
    "Upload ${game.title} to RomM?",
    "Upload",
    onConfirm = onUpload,
    onDismissRequest = onDismissRequest,
    fact = "${game.fileName} · ${formatSize(game.sizeBytes)}",
  )
}

/** Asks whether to leave a game while its launch is under way, which stops the launch. */
@Composable
private fun LeaveDialog(title: String, onStay: () -> Unit, onLeave: () -> Unit) {
  ConfirmDialog(
    "leave",
    "Leave $title?",
    "Leave",
    onConfirm = onLeave,
    onDismissRequest = onStay,
    fact = "Stops the launch · A running game's save won't sync",
    cancelLabel = "Stay",
  )
}
