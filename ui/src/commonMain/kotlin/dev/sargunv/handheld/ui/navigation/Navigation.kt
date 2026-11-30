package dev.sargunv.handheld.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.FlightLayer
import dev.sargunv.handheld.ui.design.LocalStage
import dev.sargunv.handheld.ui.design.PageVisibility
import dev.sargunv.handheld.ui.design.closeScreen
import dev.sargunv.handheld.ui.design.motion
import dev.sargunv.handheld.ui.design.openScreen
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.onAction

/**
 * The screens the player came through to reach the current one, oldest first, and the state each
 * one holds.
 *
 * Each entry on the back stack owns a [ViewModelStore] for its state holders, its `ViewModel`s. The
 * store is made the first time either screen shows the entry, and cleared once the entry has left
 * the back stack and neither screen shows it any more, as after its closing transition. So a holder
 * lives exactly as long as its entry is on the back stack, whether or not the entry is composed:
 * Home's holder keeps running under a Game page, and Back finds it as it was.
 *
 * The upper screen gets each entry's store from [NavigationHost]'s decorator, and the lower screen,
 * a composition of its own, from [HoldersOf]; `viewModel { }` in either finds the same holder.
 * Entries are told apart as navigation3 tells their saved state apart, by their content key, so two
 * equal screens on the back stack share their holders.
 */
@Stable
class Navigator<T : Any>(start: T) {
  val backStack: SnapshotStateList<T> = mutableStateListOf(start)

  val current: T
    get() = backStack.last()

  fun push(screen: T) {
    backStack.add(screen)
  }

  /** Leaves the current screen. Returns false at the first screen, which stays. */
  fun back(): Boolean {
    if (backStack.size <= 1) return false
    backStack.removeAt(backStack.lastIndex)
    release()
    return true
  }

  /** Puts [new] in [old]'s place, if [old] is on the way back. */
  fun replace(old: T, new: T) {
    val index = backStack.lastIndexOf(old)
    if (index >= 0) backStack[index] = new
    release()
  }

  /** Leaves every screen but the first. */
  fun backToStart() {
    while (back()) continue
  }

  /** The entries' stores, by content key, with how many compositions show each. */
  private val entries = mutableMapOf<Any, Entry>()

  private class Entry(val key: Any) : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    var showing = 0
  }

  /**
   * The owner of the holders of the entry with [contentKey], made the first time it's asked for.
   */
  internal fun owner(contentKey: Any): ViewModelStoreOwner =
    entries.getOrPut(contentKey) { Entry(contentKey) }

  /** Notes that a composition shows [owner]'s entry until the returned call. */
  internal fun show(owner: ViewModelStoreOwner): () -> Unit {
    val entry = owner as Entry
    entry.showing++
    return {
      entry.showing--
      release()
    }
  }

  /** Clears the stores of the entries that have left the back stack and that nothing shows. */
  private fun release() {
    val onStack = backStack.mapTo(mutableSetOf()) { contentKey(it) }
    val gone = entries.values.filter { it.showing == 0 && it.key !in onStack }
    for (entry in gone) {
      entries.remove(entry.key)
      entry.viewModelStore.clear()
    }
  }

  /** Clears every entry's store, once the navigator itself has gone. */
  fun clear() {
    for (entry in entries.values) entry.viewModelStore.clear()
    entries.clear()
  }

  companion object {
    /** The content key of [screen]'s entry, which its saved state and its store go by. */
    fun contentKey(screen: Any): Any = screen.toString()
  }
}

/**
 * Shows [content] with the holders of [navigator]'s entry for [screen], as the lower screen does
 * for the current entry. While it shows, the entry's store stays.
 */
@Composable
fun <T : Any> HoldersOf(navigator: Navigator<T>, screen: T, content: @Composable () -> Unit) {
  EntryHolders(navigator, Navigator.contentKey(screen), content)
}

@Composable
private fun EntryHolders(
  navigator: Navigator<*>,
  contentKey: Any,
  content: @Composable () -> Unit,
) {
  val owner = remember(navigator, contentKey) { navigator.owner(contentKey) }
  DisposableEffect(owner) {
    val done = navigator.show(owner)
    onDispose { done() }
  }
  CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}

/**
 * Shows the [navigator]'s current screen, with its entry's holders. Each screen is a [FocusScope],
 * so returning to a screen puts focus back on the item that opened the next one. [Action.Back] and
 * the system back gesture both leave the current screen. A screen opens from the focused item that
 * opened it, and closing one reverses that.
 */
@Composable
fun <T : Any> NavigationHost(
  navigator: Navigator<T>,
  modifier: Modifier = Modifier,
  entryProvider: (T) -> NavEntry<T>,
) {
  val stage = LocalStage.current
  val motion = Design.motion
  // Where each screen opened from, so it closes back toward the same place.
  val origins = remember { mutableMapOf<Any, TransformOrigin>() }
  val focusScopeDecorator = remember {
    NavEntryDecorator<T> { entry ->
      // Its transition, for what flies between screens as it opens and closes.
      PageVisibility(LocalNavAnimatedContentScope.current) {
        FocusScope(Modifier.fillMaxSize()) { entry.Content() }
      }
    }
  }
  // Each entry's holders, from the store the navigator keeps for it.
  val holdersDecorator =
    remember(navigator) {
      NavEntryDecorator<T> { entry ->
        EntryHolders(navigator, entry.contentKey) { entry.Content() }
      }
    }
  FlightLayer(modifier) {
    NavDisplay(
      backStack = navigator.backStack,
      modifier =
        Modifier.onAction { action ->
          if (action != Action.Back) return@onAction false
          // Back on the first screen does nothing, rather than leaving the app.
          navigator.back()
          true
        },
      onBack = { navigator.back() },
      entryDecorators =
        listOf(
          rememberSaveableStateHolderNavEntryDecorator(),
          holdersDecorator,
          focusScopeDecorator,
        ),
      // The focused item is still the one that opened the screen when its transition starts.
      transitionSpec = {
        val origin = stage?.focusOrigin ?: TransformOrigin.Center
        origins[targetState.key] = origin
        motion.openScreen(origin)
      },
      popTransitionSpec = {
        motion.closeScreen(origins[initialState.key] ?: TransformOrigin.Center)
      },
      predictivePopTransitionSpec = {
        motion.closeScreen(origins[initialState.key] ?: TransformOrigin.Center)
      },
      entryProvider = { screen ->
        val entry = entryProvider(screen)
        NavEntry(screen, Navigator.contentKey(screen), entry.metadata) { entry.Content() }
      },
    )
  }
}
