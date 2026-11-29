package dev.sargunv.handheld.ui.settings

import androidx.compose.foundation.lazy.LazyListScope
import dev.sargunv.handheld.data.settings.AButtonPosition
import dev.sargunv.handheld.data.settings.ConfirmButton
import dev.sargunv.handheld.data.settings.InputSettings
import dev.sargunv.handheld.ui.design.SettingRow
import dev.sargunv.handheld.ui.places.AppState

internal fun LazyListScope.controls(state: AppState, input: InputSettings) {
  item(key = "confirm") {
    val other =
      when (input.confirmButton) {
        ConfirmButton.A -> ConfirmButton.B
        ConfirmButton.B -> ConfirmButton.A
      }
    SettingRow(
      "settings:confirm",
      "Confirm button",
      input.confirmButton.label,
      onConfirm = {
        state.data.settings.update { it.copy(input = it.input.copy(confirmButton = other)) }
      },
    )
  }
  item(key = "aButton") {
    val other =
      when (input.aButtonPosition) {
        AButtonPosition.South -> AButtonPosition.East
        AButtonPosition.East -> AButtonPosition.South
      }
    SettingRow(
      "settings:aButton",
      "A button position",
      input.aButtonPosition.label,
      consequence = "For built-in games",
      onConfirm = {
        state.data.settings.update { it.copy(input = it.input.copy(aButtonPosition = other)) }
      },
    )
  }
}

/** The button's name, as the controller prints it. */
internal val ConfirmButton.label: String
  get() =
    when (this) {
      ConfirmButton.A -> "A"
      ConfirmButton.B -> "B"
    }

/** Where the A button sits, in words. */
internal val AButtonPosition.label: String
  get() =
    when (this) {
      AButtonPosition.South -> "Bottom"
      AButtonPosition.East -> "Right"
    }
