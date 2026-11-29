package dev.sargunv.handheld.ui.places

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.sargunv.handheld.data.downloads.Removal
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.DialogTitle
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.game.GameMenu
import dev.sargunv.handheld.ui.game.OpenWithScope
import dev.sargunv.handheld.ui.game.RemoveDialog
import dev.sargunv.handheld.ui.labelled
import dev.sargunv.handheld.ui.library.collectionPlatforms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * The menu of [item], an item on a shelf or in a grid outside its own page, as X opens it on Home
 * and in Search: a game's is the Game page's menu, and a platform's or a collection's holds Open
 * with for its games. A removal runs in [scope], which outlives the menu. An upload asks on the
 * Game page, so Upload to RomM opens it.
 */
@Composable
internal fun ItemMenu(
  state: AppState,
  item: Focused,
  scope: CoroutineScope,
  onDismissRequest: () -> Unit,
) {
  when (item) {
    is Focused.OnGame -> GameItemMenu(state, item.game, scope, onDismissRequest)
    is Focused.OnPlatform ->
      OpenWithMenu(state, item.platform.name, onDismissRequest) {
        openWithChoices(item.platform)
      }
    is Focused.OnCollection -> {
      val choices = rememberOpenWithChoices(state, item.collection)
      OpenWithMenu(state, item.collection.name, onDismissRequest) { choices }
    }
    is Focused.OnComponent -> Unit
  }
}

@Composable
private fun GameItemMenu(
  state: AppState,
  game: LibraryGame,
  scope: CoroutineScope,
  onDismissRequest: () -> Unit,
) {
  val status by
    remember(game) {
        when (game) {
          is Rom -> state.data.downloads.status(game)
          is LocalGame -> flowOf(RomStatus.OnDevice(game.path))
        }
      }
      .collectAsState(null)
  val uploading = state.data.uploads.upload.collectAsState().value?.isRunning == true
  var removing by remember { mutableStateOf(false) }
  // A removal under way, then why it removed nothing, if it didn't. The menu stays until then.
  var removal by remember { mutableStateOf<RemovalShown?>(null) }
  when (val shown = removal) {
    RemovalShown.Running -> return
    is RemovalShown.Note -> {
      Dialog(onDismissRequest, initialFocus = "item-menu:note:ok") {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
          DialogTitle(shown.text)
          Button("item-menu:note:ok", "OK", onConfirm = onDismissRequest)
        }
      }
      return
    }
    null -> Unit
  }
  if (removing) {
    RemoveDialog(game, onDismissRequest) {
      removing = false
      removal = RemovalShown.Running
      scope.launch {
        val result =
          when (game) {
            is Rom -> state.data.games.remove(game)
            is LocalGame -> state.data.games.remove(game)
          }
        val note = removalNote(result)
        if (note == null) onDismissRequest() else removal = RemovalShown.Note(note)
      }
    }
    return
  }
  GameMenu(
    game,
    status,
    uploading,
    onDismissRequest = onDismissRequest,
    onCancelDownload = {
      onDismissRequest()
      if (game is Rom) state.data.downloads.cancel(game.id)
    },
    onRemove = { removing = true },
    onUpload = {
      onDismissRequest()
      state.navigator.push(Screen.Game(game.key, game.title))
    },
    onOpenWith = {
      onDismissRequest()
      state.navigator.push(Screen.OpenWith(OpenWithScope.Game(game.key), game.title))
    },
  )
}

/**
 * A way to choose the app a platform's or a collection's games open in: its [label], its [scope],
 * and the name of the [platform] whose games it's for.
 */
internal data class OpenWithChoice(
  val label: String,
  val scope: OpenWithScope,
  val platform: String,
) {
  /** The test tag of its row in a menu. */
  val tag: String
    get() =
      when (scope) {
        is OpenWithScope.Collection -> "menu:open-with:${scope.platform.value}"
        else -> "menu:open-with"
      }
}

/** Open with for [platform]'s games. */
internal fun openWithChoices(platform: Platform) =
  listOf(OpenWithChoice("Open with", OpenWithScope.Platform(platform.slug), platform.name))

/**
 * Open with for [collection]'s games, one for each platform among them, since games open by
 * platform; null while they load.
 */
@Composable
internal fun rememberOpenWithChoices(
  state: AppState,
  collection: Collection,
): List<OpenWithChoice>? {
  val library = state.data.library
  val platforms by
    remember(library, collection) {
        combine(library.platforms(), library.romPlatforms(), library.collectionRoms()) {
          platforms,
          romPlatforms,
          members ->
          collectionPlatforms(collection, platforms, romPlatforms, members)
        }
      }
      .collectAsState(null)
  return platforms?.let { among ->
    among.map { platform ->
      val label = if (among.size == 1) "Open with" else "Open ${platform.name} games with"
      OpenWithChoice(
        label,
        OpenWithScope.Collection(collection.launchId, platform.slug),
        platform.name,
      )
    }
  }
}

/** A menu of Open with [choices] for the games of [title], a platform or a collection. */
@Composable
private fun OpenWithMenu(
  state: AppState,
  title: String,
  onDismissRequest: () -> Unit,
  choices: () -> List<OpenWithChoice>?,
) {
  Dialog(onDismissRequest, title = title) {
    // It scrolls with focus, so a collection of many platforms still reaches the last.
    Column(
      Modifier.verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(Space.xxs),
    ) {
      val shown = choices()
      if (shown != null && shown.isEmpty()) Text("No games", role = TextRole.Facts)
      for (choice in shown.orEmpty()) {
        ListRow(
          choice.tag,
          choice.label,
          onConfirm = {
            onDismissRequest()
            state.navigator.push(Screen.OpenWith(choice.scope, title))
          },
        )
      }
    }
  }
}

/** Where a removal from the menu is: under way, or done with [Note.text] to show. */
private sealed interface RemovalShown {
  data object Running : RemovalShown

  data class Note(val text: String) : RemovalShown
}

/** Why [removal] removed nothing, or null when it did what was asked. */
private fun removalNote(removal: Removal): String? =
  when (removal) {
    is Removal.HoldsOtherFiles ->
      "Nothing removed · The folder also holds ${removal.names.joinToString()}"
    is Removal.Failed -> labelled("Remove failed", removal.reason)
    Removal.Removed,
    Removal.NotOnDevice -> null
  }
