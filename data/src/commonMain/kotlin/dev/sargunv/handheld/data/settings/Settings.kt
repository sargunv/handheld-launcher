package dev.sargunv.handheld.data.settings

import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.JsonFile
import dev.sargunv.handheld.data.downloads.StorageSettings
import dev.sargunv.handheld.domain.Adoption
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.launch.LaunchRules
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * The settings the app keeps between launches. Each is changed where it applies: a game's in its
 * menu, and the device-wide ones on the Settings page.
 *
 * Add a setting as a property with a default. The default is also its value on a device that stored
 * its settings before the property existed. A setting kept per game goes in a map keyed by
 * [GameKey], which [adopted] hands from a local game to its ROM, so add the map there too.
 */
@Serializable
data class Settings(
  val input: InputSettings = InputSettings(),
  val home: HomeSettings = HomeSettings(),
  val library: LibrarySettings = LibrarySettings(),
  /** The apps the user picked to open games in, on the Open with screen. */
  val launch: LaunchRules = LaunchRules(),
  /**
   * Whether the launcher checks if a standalone emulator is still running, and offers to close it,
   * on devices that let it.
   */
  val closeEmulators: Boolean = false,
  val achievements: AchievementSettings = AchievementSettings(),
  /** Which storage new downloads go to, and in what order. */
  val storage: StorageSettings = StorageSettings(),
) {
  /** These settings with what each of the [adoptions]' local games keeps handed to its ROM. */
  fun adopted(adoptions: List<Adoption>): Settings = copy(launch = launch.adopted(adoptions))
}

/**
 * The settings, kept in [file]. A change shows at once, and the latest one goes to the file after.
 * When storage fails, as on a full disk, the old file stays and the app carries on with the new
 * settings until it closes.
 */
class SettingsStore(file: File, scope: CoroutineScope) {
  private val stored = JsonFile(file, Settings.serializer())
  private val current = MutableStateFlow(stored.read() ?: Settings())

  val settings: StateFlow<Settings> = current.asStateFlow()

  fun update(change: (Settings) -> Settings) = current.update(change)

  init {
    // Undispatched, so it's following the settings before any change.
    scope.launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) {
      current.drop(1).collect {
        try {
          stored.write(it)
        } catch (e: IOException) {
          Logger.withTag("Settings").w(e) { "Couldn't write $file" }
        }
      }
    }
  }
}

/** Which face button confirms. The other one of the pair goes back. */
enum class ConfirmButton {
  A,
  B,
}

/**
 * Where the A button sits, and with it the other face buttons. Face buttons map by key code, not
 * position: a handheld's own layout setting decides which physical button sends `BUTTON_A`, and
 * navigation follows the key code. The layout matters only where position does: the built-in
 * session's RetroPad, which is positional, and showing the buttons where they sit.
 */
enum class AButtonPosition {
  /** A at the bottom: A south, B east, X west, Y north. Android's documented default. */
  South,

  /** A on the right: A east, B south, X north, Y west. */
  East,
}

/** The player's input preferences. */
@Serializable
data class InputSettings(
  val confirmButton: ConfirmButton = ConfirmButton.A,
  val aButtonPosition: AButtonPosition = AButtonPosition.South,
)

/** A shelf on the home screen, in the order they show by default. */
enum class HomeShelf(val title: String) {
  RecentlyPlayed("Recently played"),
  Platforms("Platforms"),
  Collections("Collections"),
  RecentlyAdded("Recently added"),
}

/** Which home shelves show, and in what order. Every shelf shows by default. */
@Serializable
data class HomeSettings(
  /** The shelves in the order they show, hidden ones included. */
  val order: List<HomeShelf> = HomeShelf.entries,
  val hidden: Set<HomeShelf> = emptySet(),
) {
  /** Every shelf in the order they show, hidden ones included. A shelf [order] misses goes last. */
  val shelves: List<HomeShelf>
    get() = order.distinct() + HomeShelf.entries.filter { it !in order }

  /** The shelves that show, in order. */
  val visible: List<HomeShelf>
    get() = shelves.filter { it !in hidden }

  fun hide(shelf: HomeShelf) = copy(hidden = hidden + shelf)

  fun show(shelf: HomeShelf) = copy(hidden = hidden - shelf)

  /**
   * Moves [shelf] before the shelf above it among [shown], the shelves on screen. Does nothing to
   * the first one.
   */
  fun moveUp(shelf: HomeShelf, shown: List<HomeShelf>) = swap(shelf, shown, -1)

  /**
   * Moves [shelf] after the shelf below it among [shown], the shelves on screen. Does nothing to
   * the last one.
   */
  fun moveDown(shelf: HomeShelf, shown: List<HomeShelf>) = swap(shelf, shown, 1)

  private fun swap(shelf: HomeShelf, shown: List<HomeShelf>, step: Int): HomeSettings {
    if (shelf !in shown) return this
    val neighbor = shown.getOrNull(shown.indexOf(shelf) + step) ?: return this
    val reordered = shelves.map {
      when (it) {
        shelf -> neighbor
        neighbor -> shelf
        else -> it
      }
    }
    return copy(order = reordered)
  }
}

/** Library's tabs, in the order L and R step through them. */
enum class LibraryTab(val title: String) {
  OnDevice("On device"),
  Platforms("Platforms"),
  Collections("Collections"),
  AllGames("All games"),
}

/** Library's settings. */
@Serializable
data class LibrarySettings(
  /** The tab Library shows when it opens: the one it was last left on. */
  val tab: LibraryTab = LibraryTab.Platforms,
  /** Each grid's sort and filter, for the grids the player changed them in. */
  val views: Map<LibraryGrid, GridView> = emptyMap(),
) {
  /** [grid]'s sort and filter. */
  fun view(grid: LibraryGrid): GridView = views[grid] ?: GridView()

  /** These settings with [grid]'s sort and filter changed to [view]. */
  fun withView(grid: LibraryGrid, view: GridView): LibrarySettings =
    copy(views = if (view == GridView()) views - grid else views + (grid to view))
}

/**
 * A grid of games in Library, which keeps its own sort and filter: a tab's, or the grid of a
 * platform's or a collection's games.
 */
@Serializable(with = LibraryGridSerializer::class)
sealed interface LibraryGrid {
  /** The grid of one of the tabs of games, On device or All games. */
  data class OfTab(val tab: LibraryTab) : LibraryGrid

  /** The grid of the games on the platform with RomM's id [platformId]. */
  data class OfPlatform(val platformId: Long) : LibraryGrid

  /** The grid of the games in the collection of [kind] with RomM's id [id]. */
  data class OfCollection(val kind: CollectionKind, val id: Long) : LibraryGrid
}

/** How a grid orders its games. */
enum class LibrarySort(val title: String) {
  Name("Name"),
  RecentlyAdded("Recently added"),
}

/** Which of its games a grid shows. */
enum class LibraryFilter(val title: String) {
  All("All"),
  OnDevice("On device"),
  NotOnDevice("Not on device"),
}

/** A grid's sort and filter. */
@Serializable
data class GridView(
  val sort: LibrarySort = LibrarySort.Name,
  val filter: LibraryFilter = LibraryFilter.All,
)

/**
 * Writes a [LibraryGrid] as a string, such as `platform:12`, so a map keyed by grids is a JSON
 * object.
 */
internal object LibraryGridSerializer : KSerializer<LibraryGrid> {
  override val descriptor =
    PrimitiveSerialDescriptor("dev.sargunv.handheld.LibraryGrid", PrimitiveKind.STRING)

  override fun serialize(encoder: Encoder, value: LibraryGrid) =
    encoder.encodeString(
      when (value) {
        is LibraryGrid.OfTab -> "tab:${value.tab.name}"
        is LibraryGrid.OfPlatform -> "platform:${value.platformId}"
        is LibraryGrid.OfCollection -> "collection:${value.kind.name}:${value.id}"
      },
    )

  override fun deserialize(decoder: Decoder): LibraryGrid {
    val text = decoder.decodeString()
    val parts = text.split(':')
    return when (parts.first()) {
      "tab" -> LibraryTab.entries.find { it.name == parts.getOrNull(1) }?.let(LibraryGrid::OfTab)
      "platform" -> parts.getOrNull(1)?.toLongOrNull()?.let(LibraryGrid::OfPlatform)
      "collection" -> {
        val kind = CollectionKind.entries.find { it.name == parts.getOrNull(1) }
        val id = parts.getOrNull(2)?.toLongOrNull()
        if (kind != null && id != null) LibraryGrid.OfCollection(kind, id) else null
      }
      else -> null
    } ?: throw SerializationException("Not a Library grid: $text")
  }
}

/** How games in the built-in session take part in RetroAchievements. */
@Serializable
data class AchievementSettings(
  /**
   * Whether unlocks count as hardcore. In hardcore, games with achievements can't load states or
   * fast forward, as RetroAchievements requires.
   */
  val hardcore: Boolean = false,
)
