package dev.sargunv.handheld.ui.input

/** What the player asked for, whatever button or key they used. Every screen speaks this. */
enum class Action {
  Up,
  Down,
  Left,
  Right,
  /** Activates the focused item. */
  Confirm,
  /** Closes the dialog or leaves the screen. */
  Back,
  /** Opens the context menu for the focused item. */
  Menu,
  /** Opens search (the Y button), from any launcher screen. */
  Search,
  /** Opens the current page's options (the Select button), such as a grid's sort and filter. */
  Options,
  /** Switches to the page's previous tab, or steps to the previous platform or collection. */
  PreviousShelf,
  /** Switches to the page's next tab, or steps to the next platform or collection. */
  NextShelf,
  /** Switches to the previous top-level place, such as Library to Home. */
  PreviousPlace,
  /** Switches to the next top-level place, such as Home to Library. */
  NextPlace,
  /**
   * Starts over on Home (the Start button), as the system's HOME does. Before sign-in, it shows
   * Settings over the sign-in, and closes it again.
   */
  Home;

  /** Whether holding the input repeats this action. Only movement repeats. */
  val repeats: Boolean
    get() = direction != null

  /** The direction this action moves focus in, or null if it doesn't move focus. */
  val direction: Direction?
    get() =
      when (this) {
        Up -> Direction.Up
        Down -> Direction.Down
        Left -> Direction.Left
        Right -> Direction.Right
        else -> null
      }
}

enum class Direction {
  Up,
  Down,
  Left,
  Right,
}

/**
 * A gamepad button the app uses, named by the key code it sends. Each device decides which physical
 * button sends which code, so A confirms and B goes back wherever the device puts them.
 */
enum class PadButton {
  A,
  B,
  X,
  Y,
  L1,
  R1,
  L2,
  R2,
  Select,
  Start,
  DpadUp,
  DpadDown,
  DpadLeft,
  DpadRight,
}

/** The action [button] performs, or null if it does nothing. */
fun actionFor(button: PadButton): Action? =
  when (button) {
    PadButton.A -> Action.Confirm
    PadButton.B -> Action.Back
    PadButton.X -> Action.Menu
    PadButton.Y -> Action.Search
    PadButton.Select -> Action.Options
    PadButton.L1 -> Action.PreviousShelf
    PadButton.R1 -> Action.NextShelf
    PadButton.L2 -> Action.PreviousPlace
    PadButton.R2 -> Action.NextPlace
    PadButton.Start -> Action.Home
    PadButton.DpadUp -> Action.Up
    PadButton.DpadDown -> Action.Down
    PadButton.DpadLeft -> Action.Left
    PadButton.DpadRight -> Action.Right
  }

/** The button that performs [action], or null when none does. */
fun buttonFor(action: Action): PadButton? =
  PadButton.entries.firstOrNull { actionFor(it) == action }
