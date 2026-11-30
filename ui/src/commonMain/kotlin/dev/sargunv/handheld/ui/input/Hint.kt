package dev.sargunv.handheld.ui.input

import androidx.compose.runtime.Immutable

/**
 * A button hint: what the button for [action] does on this screen. The design's `HintBar` shows a
 * screen's hints. An [axis] hint is for a direction and its opposite, such as Up and Down to
 * scroll.
 */
@Immutable data class Hint(val action: Action, val label: String, val axis: Boolean = false)

/** The name printed on the button: a face button's name is its key code's. */
internal val PadButton.label: String
  get() =
    when (this) {
      PadButton.A -> "A"
      PadButton.B -> "B"
      PadButton.X -> "X"
      PadButton.Y -> "Y"
      PadButton.L1 -> "L"
      PadButton.R1 -> "R"
      PadButton.L2 -> "L2"
      PadButton.R2 -> "R2"
      PadButton.Select -> "Select"
      PadButton.Start -> "Start"
      PadButton.DpadUp -> "Up"
      PadButton.DpadDown -> "Down"
      PadButton.DpadLeft -> "Left"
      PadButton.DpadRight -> "Right"
    }
