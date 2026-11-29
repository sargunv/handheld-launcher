package dev.sargunv.handheld.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.downloads.StorageSettings
import dev.sargunv.handheld.data.downloads.StorageSpace
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.downloads.formatSize
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.RowTextInset
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.ToggleRow
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.places.AppState

/**
 * The mounted storage, in the order new games fill it, each turned on or off with Confirm and moved
 * from its menu. [refused] says that turning off the last storage that's on was just refused.
 */
internal fun LazyListScope.storage(
  settings: StorageSettings,
  spaces: List<StorageSpace>,
  refused: Boolean,
  onToggle: (StorageTarget) -> Unit,
  open: (SettingsDialog) -> Unit,
) {
  val byId = spaces.associateBy { it.target.id }
  items(settings.arrange(spaces.map { it.target }), key = { it.id }) { target ->
    ToggleRow(
      "settings:storage:${target.id}",
      target.label,
      settings.isOn(target),
      onToggle = { onToggle(target) },
      value = byId.getValue(target.id).free,
      onAction = { action ->
        if (action == Action.Menu) open(SettingsDialog.StorageMenu(target.id))
        action == Action.Menu
      },
    )
  }
  if (refused) {
    item(key = "refused") {
      Text(
        "Last storage stays on",
        Modifier.padding(horizontal = RowTextInset, vertical = Space.s)
          .testTag("settings:storage:refused")
          .semantics { liveRegion = LiveRegionMode.Polite },
        color = Design.colors.fail,
      )
    }
  }
}

/** How much room the storage has left. */
internal val StorageSpace.free: String
  get() = "${formatSize(freeBytes)} free"

/**
 * Turns [target] on or off among the [mounted] storage. Returns false, changing nothing, when it's
 * the last that's on.
 */
internal fun AppState.toggleStorage(target: StorageTarget, mounted: List<StorageTarget>): Boolean {
  var changed = false
  data.settings.update { settings ->
    val storage = settings.storage
    val next =
      if (storage.isOn(target)) storage.turnOff(target, mounted) else storage.turnOn(target)
    changed = next != null
    next?.let { settings.copy(storage = it) } ?: settings
  }
  return changed
}

/**
 * The menu on a storage: it moves [target] among the [mounted] storage, and turns it on or off.
 * Each choice closes the menu.
 */
@Composable
internal fun StorageMenu(
  target: StorageTarget,
  settings: StorageSettings,
  mounted: List<StorageTarget>,
  onMove: (StorageSettings) -> Unit,
  onToggle: () -> Unit,
  onDismissRequest: () -> Unit,
) {
  val shown = settings.arrange(mounted)
  Dialog(onDismissRequest, title = target.label) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
      if (shown.firstOrNull()?.id != target.id) {
        ListRow(
          "menu:up",
          "Move up",
          onConfirm = {
            onMove(settings.moveUp(target, mounted))
            onDismissRequest()
          },
        )
      }
      if (shown.lastOrNull()?.id != target.id) {
        ListRow(
          "menu:down",
          "Move down",
          onConfirm = {
            onMove(settings.moveDown(target, mounted))
            onDismissRequest()
          },
        )
      }
      ListRow(
        "menu:toggle",
        if (settings.isOn(target)) "Turn off" else "Turn on",
        onConfirm = {
          onToggle()
          onDismissRequest()
        },
      )
    }
  }
}
