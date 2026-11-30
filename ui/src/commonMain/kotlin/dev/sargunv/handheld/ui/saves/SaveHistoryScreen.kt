package dev.sargunv.handheld.ui.saves

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.saves.EarlierSave
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.ConfirmDialog
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.Field
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.RowTextInset
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TwoPanes
import dev.sargunv.handheld.ui.focus.FocusLazyColumn
import dev.sargunv.handheld.ui.game.GameSaves
import dev.sargunv.handheld.ui.game.GameState
import dev.sargunv.handheld.ui.game.collectionsOf
import dev.sargunv.handheld.ui.game.gameModel
import dev.sargunv.handheld.ui.game.read
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.labelled
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Screen
import kotlin.time.Clock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A game's save history: where its saves stand now, and beside it, the earlier versions on RomM and
 * on this device as one list, newest first, each by its device and when. Confirming one asks before
 * making it the current save, and once that's done, how it went shows by the current save.
 */
@Composable
internal fun SaveHistoryScreen(state: AppState, screen: Screen.SaveHistory) {
  // The game's, which the lower screen shows too.
  val game by gameModel(state, GameKey.Romm(screen.romId)).state.collectAsStateWithLifecycle()
  val rom = game.game as? Rom
  PlatformTone(rom?.platformSlug)
  Column(Modifier.fillMaxSize().testTag("save-history")) {
    PageHeader(screen.title, status = "Save history")
    rom?.let { SaveHistoryPanes(state, it, game, Modifier.fillMaxWidth().weight(1f)) }
      ?: Column(Modifier.weight(1f)) {}
    HintBar(
      listOf(
        Hint(Action.Confirm, "Restore"),
        Hint(Action.Search, "Search"),
        Hint(Action.Back, "Back"),
      ),
    )
  }
}

@Composable
private fun SaveHistoryPanes(state: AppState, rom: Rom, game: GameState, modifier: Modifier) {
  val saves = game.saves.read ?: GameSaves(emptyList(), null)
  val history = saves.history
  val now = remember(saves) { Clock.System.now() }
  val status = game.status
  val scope = rememberCoroutineScope()
  var asking by remember(rom) { mutableStateOf<EarlierSave?>(null) }
  var restoring by remember(rom) { mutableStateOf(false) }
  var note by remember(rom) { mutableStateOf<RestoreNote?>(null) }

  fun restore(version: EarlierSave) {
    asking = null
    val launcher = state.platform.launcher
    val path = (status as? RomStatus.OnDevice)?.path
    val refusal =
      when {
        launcher.playing.value != null || rom.key in state.data.adopter.unfinished.value ->
          STILL_PLAYING
        path == null -> "Game not on this device"
        else -> null
      }
    if (refusal != null || path == null) {
      note = RestoreNote(restoreLabel(version, RestoreOutcome.Failed(refusal), now), failed = true)
      return
    }
    restoring = true
    note = null
    scope.launch {
      // Once the player has confirmed, it finishes, even if the page goes away.
      val outcome =
        withContext(NonCancellable) {
          val collections = collectionsOf(state.data, rom)
          val rules = state.data.settings.settings.value.launch
          state.data.adopter.play(rom.key) {
            launcher.restoreSave(rom, path, rules, collections, version)
          }
        }
      note =
        RestoreNote(
          restoreLabel(version, outcome, Clock.System.now()),
          failed = outcome is RestoreOutcome.Failed,
        )
      restoring = false
    }
  }

  TwoPanes(
    modifier.padding(top = Space.m),
    startFraction = 0.4f,
    start = { paneModifier ->
      Column(
        paneModifier.padding(horizontal = RowTextInset, vertical = Space.s),
        verticalArrangement = Arrangement.spacedBy(Space.s),
      ) {
        Text("Current save", Modifier.semantics { heading() }, role = TextRole.Item)
        for (line in saveStatusLines(saves.statuses, history, now)) {
          Field(
            line.state,
            Modifier.testTag("save-history:status"),
            name = line.app,
            detail = line.detail,
          )
        }
        val shown = note
        when {
          restoring ->
            Text("Restoring", Modifier.testTag("note"), role = TextRole.Body, quiet = true)
          shown != null ->
            Text(
              shown.text,
              Modifier.testTag("note").semantics { liveRegion = LiveRegionMode.Polite },
              role = TextRole.Body,
              color = if (shown.failed) Design.colors.fail else Design.colors.ink,
            )
        }
        history?.rommError?.let {
          Text(labelled("RomM's saves not listed", it), role = TextRole.Body, quiet = true)
        }
      }
    },
    end = { paneModifier ->
      Column(paneModifier, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(
          "Earlier saves",
          Modifier.padding(horizontal = RowTextInset, vertical = Space.s).semantics { heading() },
          role = TextRole.Small,
          quiet = true,
        )
        val versions = history?.saves
        when {
          versions == null -> Unit
          versions.isEmpty() -> EmptyState("No earlier saves", Modifier.weight(1f))
          else -> {
            val severalApps = versions.mapNotNullTo(mutableSetOf()) { it.app }.size > 1
            FocusLazyColumn(
              Modifier.weight(1f),
              contentPadding = PaddingValues(bottom = Space.s),
              verticalArrangement = Arrangement.spacedBy(Space.xxs),
            ) {
              items(versions, key = { it.key }) { version ->
                ListRow(
                  "save:${version.key}",
                  deviceName(version.from),
                  value = ago(version.savedAt, now),
                  detail = versionDetail(version, severalApps, history.rommError == null),
                  enabled = !restoring,
                  onConfirm = { asking = version },
                )
              }
            }
          }
        }
      }
    },
  )

  asking?.let { version ->
    ConfirmDialog(
      "restore",
      "Restore this save?",
      "Restore",
      onConfirm = { restore(version) },
      onDismissRequest = { asking = null },
      fact =
        labelled(
          savedOnAt(version, now),
          appName(version.app).takeIf {
            history?.saves.orEmpty().mapNotNullTo(mutableSetOf()) { it.app }.size > 1
          },
        ),
    )
  }
}

/** How the last restore went, which [failed] shows as a failure. */
private data class RestoreNote(val text: String, val failed: Boolean)

/** What tells [this] version apart from the others in its list. */
private val EarlierSave.key: String
  get() =
    when (this) {
      is EarlierSave.OnRomm -> "romm:${save.id}"
      is EarlierSave.Kept -> "kept:${kept.path}"
    }

/**
 * What a version's row says under its device, only where it matters: its app, when the earlier
 * saves are of [severalApps], and that a copy kept here isn't on RomM, when [rommListed] says
 * RomM's saves are listed beside it.
 */
private fun versionDetail(version: EarlierSave, severalApps: Boolean, rommListed: Boolean) =
  listOfNotNull(
      appName(version.app).takeIf { severalApps },
      ONLY_ON_THIS_DEVICE.takeIf { version is EarlierSave.Kept && rommListed },
    )
    .joinToString("\n")
    .ifEmpty { null }

/** A kept copy that RomM doesn't hold, which restores without the connection. */
internal const val ONLY_ON_THIS_DEVICE = "Only on this device"
