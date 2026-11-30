package dev.sargunv.handheld.ui.saves

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import dev.sargunv.handheld.data.saves.StillRunningChoice
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole

/**
 * A game whose newer save on RomM can't come to the device yet, because [emulatorName] may still be
 * running with the game, and would write the save it holds in memory over the new one. [canClose]
 * is set when the launcher can close the emulator.
 */
@Immutable
data class StillRunning(val gameName: String, val emulatorName: String, val canClose: Boolean)

/**
 * Asks what to do before a launch when [prompt]'s emulator may still hold the game: quit it from
 * its own menu first, which cancels the launch, play with this device's save, or close it now.
 * [Action.Back][dev.sargunv.handheld.ui.input.Action.Back] cancels the launch too.
 */
@Composable
fun StillRunningDialog(prompt: StillRunning, onChoose: (StillRunningChoice) -> Unit) {
  val emulator = prompt.emulatorName
  Dialog(
    onDismissRequest = { onChoose(StillRunningChoice.QuitFirst) },
    title = "$emulator may still be running",
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
      Text(
        "May overwrite RomM's newer save of ${prompt.gameName}",
        Modifier.padding(bottom = Space.s),
        role = TextRole.Body,
        quiet = true,
      )
      ListRow(
        "stillRunning:quitFirst",
        "Quit from $emulator first",
        onConfirm = { onChoose(StillRunningChoice.QuitFirst) },
      )
      ListRow(
        "stillRunning:playDevice",
        "Play with this device's save",
        onConfirm = { onChoose(StillRunningChoice.PlayDeviceSave) },
      )
      if (prompt.canClose) {
        ListRow(
          "stillRunning:closeNow",
          "Close $emulator now",
          onConfirm = { onChoose(StillRunningChoice.CloseNow) },
        )
      }
    }
  }
}
