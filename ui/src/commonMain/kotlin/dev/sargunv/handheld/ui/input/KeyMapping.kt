package dev.sargunv.handheld.ui.input

import androidx.compose.ui.input.key.Key

/**
 * The pad button [key] stands for, or null if it isn't one. A desktop gamepad source delivers the
 * same [Key]s. D-pad keys double as the keyboard's arrow keys.
 */
fun padButtonFor(key: Key): PadButton? =
  when (key) {
    Key.ButtonA -> PadButton.A
    Key.ButtonB -> PadButton.B
    Key.ButtonX -> PadButton.X
    Key.ButtonY -> PadButton.Y
    Key.ButtonL1 -> PadButton.L1
    Key.ButtonR1 -> PadButton.R1
    Key.ButtonL2 -> PadButton.L2
    Key.ButtonR2 -> PadButton.R2
    Key.ButtonSelect -> PadButton.Select
    Key.ButtonStart -> PadButton.Start
    Key.DirectionUp -> PadButton.DpadUp
    Key.DirectionDown -> PadButton.DpadDown
    Key.DirectionLeft -> PadButton.DpadLeft
    Key.DirectionRight -> PadButton.DpadRight
    else -> null
  }

/**
 * The action a non-gamepad [key] performs, or null if it does nothing.
 *
 * A keyboard isn't a pad, so its keys mean actions directly: Enter and the d-pad's centre confirm,
 * and the system back key (Android's back button, Escape on a keyboard) goes back.
 */
fun keyActionFor(key: Key): Action? =
  when (key) {
    Key.Enter,
    Key.NumPadEnter,
    Key.DirectionCenter -> Action.Confirm
    Key.Back,
    Key.Escape,
    Key.Backspace -> Action.Back
    Key.Tab,
    Key.Menu -> Action.Menu
    Key.PageUp -> Action.PreviousShelf
    Key.PageDown -> Action.NextShelf
    Key.LeftBracket -> Action.PreviousPlace
    Key.RightBracket -> Action.NextPlace
    Key.F1 -> Action.Home
    Key.F2 -> Action.Options
    Key.F3,
    Key.Search -> Action.Search
    else -> null
  }

/** The action [key] performs, or null if it does nothing. */
fun actionFor(key: Key): Action? = padButtonFor(key)?.let(::actionFor) ?: keyActionFor(key)
