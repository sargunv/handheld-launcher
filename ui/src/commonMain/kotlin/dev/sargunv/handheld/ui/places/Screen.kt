package dev.sargunv.handheld.ui.places

import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.ui.game.OpenWithScope

/** The screens of the signed-in app. */
sealed interface Screen {
  /** The top-level places. */
  data object Places : Screen

  /**
   * A game, a ROM or a local game. Confirming on a game anywhere opens its page without [play]; the
   * page's primary action plays it. Only an explicit Play, such as the lower screen's touch
   * shortcut, asks the page to play the game as it opens, if it's on the device.
   */
  data class Game(val key: GameKey, val title: String, val play: Boolean = false) : Screen {
    constructor(
      romId: Long,
      title: String,
      play: Boolean = false,
    ) : this(GameKey.Romm(romId), title, play)
  }

  /**
   * A game's machinery, from its menu: its file and where it is, what its header says, and the rule
   * chain that decides where it opens.
   */
  data class Details(val key: GameKey, val title: String) : Screen

  /**
   * The earlier versions of the ROM [romId]'s saves, on RomM and on this device, from its game's
   * menu, where the player can restore one.
   */
  data class SaveHistory(val romId: Long, val title: String) : Screen

  /** The manual RomM keeps for the ROM [romId], from its game's menu. */
  data class Manual(val romId: Long, val title: String) : Screen

  /**
   * The app games open in, for [scope]: a game, from its menu, a platform, from its menu or
   * Settings, or a collection's games on one platform, from the collection's menu. [title] names
   * the game, the platform or the collection.
   */
  data class OpenWith(val scope: OpenWithScope, val title: String) : Screen

  /** About the app: its version, its licence, and the components it's built from. */
  data object About : Screen

  /** The licence texts of the component [componentId], from About. */
  data class Licence(val componentId: String, val name: String) : Screen

  /** Search, which Y opens from any screen. */
  data object Search : Screen
}
