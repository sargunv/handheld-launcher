package dev.sargunv.handheld.ui.input

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.traverseAncestors
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * The keys held down in a window, which tells a repeat from a fresh press.
 *
 * The platform passes every key event the window receives to [track] before Compose dispatches it,
 * whatever has focus. A key that goes up while nothing in Compose has focus still counts as
 * released, so its next press isn't taken for a repeat.
 */
class HeldKeys {
  private val held = mutableSetOf<Key>()

  /** Whether the latest key down was of a key that was already down. */
  internal var lastDownRepeats = false
    private set

  /** Records a key going down or up. */
  fun track(event: KeyEvent) {
    when (event.type) {
      KeyEventType.KeyDown -> lastDownRepeats = !held.add(event.key)
      KeyEventType.KeyUp -> held.remove(event.key)
    }
  }

  /** Forgets every held key, as when the window loses focus and won't see them go up. */
  fun releaseAll() = held.clear()
}

/** Turns key events into [Action]s. One lives at the root of each window's content. */
internal class ActionDecoder(private val heldKeys: HeldKeys) {
  /**
   * The action [event] performs, or null if it performs none: key ups, unmapped keys, and repeats
   * of actions that don't repeat.
   */
  fun decode(event: KeyEvent): Action? {
    if (event.type != KeyEventType.KeyDown) return null
    val action = actionFor(event.key) ?: return null
    return if (heldKeys.lastDownRepeats && !action.repeats) null else action
  }
}

internal val LocalActionDecoder = staticCompositionLocalOf<ActionDecoder?> { null }

/**
 * Sends [Action]s as if their buttons were pressed, for what a touch presses, such as a hint. One
 * lives at the root of each window's content, as [LocalActionSender].
 */
@Stable
class ActionSender internal constructor(private val focusManager: FocusManager) {
  /**
   * Whether focus last moved at a touch, such as a tap on an item, rather than at a button. A list
   * scrolls an item a tap focused only as far as it shows whole, so it doesn't slide under the
   * finger, and keeps its room ahead of focus for the controller.
   */
  internal var touched = false

  /** The [onAction]s that focus is in: the focused element's, and those around it. */
  private val focusedHandlers = mutableSetOf<OnActionNode>()

  internal fun enter(node: OnActionNode) {
    focusedHandlers += node
  }

  internal fun leave(node: OnActionNode) {
    focusedHandlers -= node
  }

  /**
   * Sends [action] where a press of its button would go: to the [onAction]s around the focused
   * element, the innermost first, until one consumes it. A focus scope with no items holds focus
   * itself, so then it starts from the scope. A direction nobody consumes moves focus. While
   * nothing has focus, it does nothing.
   */
  fun send(action: Action) {
    if (action.direction != null) touched = false
    val innermost = focusedHandlers.maxByOrNull { it.depth() }
    val consumed = innermost != null && (innermost.onAction(action) || innermost.sendAbove(action))
    if (!consumed) action.direction?.let { focusManager.moveFocus(it.focusDirection) }
  }
}

/** The window's [ActionSender], or null outside an [ActionInputRoot]. */
internal val LocalActionSender = staticCompositionLocalOf<ActionSender?> { null }

/**
 * The root of a window's controller-driven content. It decodes key events into [Action]s for every
 * [onAction] below it, and moves focus for the directions nobody else handled. It consumes every
 * key that maps to an action, so an action nobody handles does nothing.
 *
 * @param heldKeys the window's held keys, which the platform keeps up to date.
 */
@Composable
fun ActionInputRoot(
  heldKeys: HeldKeys,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val decoder = remember(heldKeys) { ActionDecoder(heldKeys) }
  val focusManager = LocalFocusManager.current
  val sender = remember(focusManager) { ActionSender(focusManager) }
  val windowFocused = LocalWindowInfo.current.isWindowFocused
  LaunchedEffect(heldKeys, windowFocused) { if (!windowFocused) heldKeys.releaseAll() }

  CompositionLocalProvider(LocalActionDecoder provides decoder, LocalActionSender provides sender) {
    Box(
      modifier
        // Any key, before anything handles it, is a button rather than a touch.
        .onPreviewKeyEvent {
          sender.touched = false
          false
        }
        .onKeyEvent { event ->
          // A mapped key means its action and nothing else, even on its key up or a repeat, and
          // even when nothing handled the action. Left unconsumed, the platform would act on it
          // too: Tab traverses focus, and Android turns unhandled gamepad buttons into fallback
          // keys such as Back.
          val action = decoder.decode(event) ?: return@onKeyEvent actionFor(event.key) != null
          // At an edge this does nothing, and focus stays where it was.
          action.direction?.let { focusManager.moveFocus(it.focusDirection) }
          true
        },
    ) {
      content()
    }
  }
}

internal val Direction.focusDirection: FocusDirection
  get() =
    when (this) {
      Direction.Up -> FocusDirection.Up
      Direction.Down -> FocusDirection.Down
      Direction.Left -> FocusDirection.Left
      Direction.Right -> FocusDirection.Right
    }

/**
 * Calls [onAction] for each [Action] that reaches this element while it or a descendant has focus,
 * from a key or from the window's [ActionSender]. Return true to consume the action; unconsumed
 * actions continue to the ancestors, and unconsumed directions move focus. Other actions go
 * straight to the next [onAction] above, so no other key handler in between acts on their keys.
 */
fun Modifier.onAction(onAction: (Action) -> Boolean): Modifier = this then OnActionElement(onAction)

private data class OnActionElement(val onAction: (Action) -> Boolean) :
  ModifierNodeElement<OnActionNode>() {
  override fun create() = OnActionNode(onAction)

  override fun update(node: OnActionNode) {
    node.onAction = onAction
  }
}

internal class OnActionNode(var onAction: (Action) -> Boolean) :
  Modifier.Node(),
  KeyInputModifierNode,
  FocusEventModifierNode,
  CompositionLocalConsumerModifierNode,
  TraversableNode {
  override val traverseKey: Any = OnActionTraverseKey

  /** The sender that knows focus is in this element, while it is. */
  private var sender: ActionSender? = null

  override fun onFocusEvent(focusState: FocusState) {
    if (focusState.hasFocus) {
      if (sender == null) sender = currentValueOf(LocalActionSender)?.also { it.enter(this) }
    } else {
      leave()
    }
  }

  override fun onDetach() = leave()

  private fun leave() {
    sender?.leave(this)
    sender = null
  }

  /** How many [onAction]s are around this one. */
  fun depth(): Int {
    var depth = 0
    traverseAncestors(OnActionTraverseKey) {
      depth++
      true
    }
    return depth
  }

  override fun onKeyEvent(event: KeyEvent): Boolean {
    val decoder = currentValueOf(LocalActionDecoder) ?: return false
    val action = decoder.decode(event) ?: return false
    if (onAction(action)) return true
    // Directions go on as keys, so the root moves focus once nobody else wants them.
    if (action.direction != null) return false
    // Hand the action to the handlers above directly, rather than letting the key go on. Other key
    // handlers on the way, such as a lazy list's paging on PageUp and PageDown, would act on a key
    // that means an action here.
    sendAbove(action)
    return true
  }

  override fun onPreKeyEvent(event: KeyEvent): Boolean = false
}

/**
 * Hands [action] to the [onAction]s around this node until one consumes it, and says whether one
 * did.
 */
private fun DelegatableNode.sendAbove(action: Action): Boolean {
  var consumed = false
  traverseAncestors(OnActionTraverseKey) { node ->
    consumed = (node as OnActionNode).onAction(action)
    !consumed
  }
  return consumed
}

private object OnActionTraverseKey

/**
 * Keeps the keys that mean actions from the key handlers between this element and the [onAction]s
 * around it, such as a clickable's, which would act on Enter and the d-pad's centre itself, on
 * their key up. The actions still reach the [onAction]s around it, as they would without it. Put it
 * after such a handler.
 */
internal fun Modifier.keepActionKeys(): Modifier = this then KeepActionKeysElement

private data object KeepActionKeysElement : ModifierNodeElement<KeepActionKeysNode>() {
  override fun create() = KeepActionKeysNode()

  override fun update(node: KeepActionKeysNode) = Unit
}

private class KeepActionKeysNode :
  Modifier.Node(), KeyInputModifierNode, CompositionLocalConsumerModifierNode {
  override fun onKeyEvent(event: KeyEvent): Boolean {
    val decoder = currentValueOf(LocalActionDecoder) ?: return false
    if (actionFor(event.key) == null) return false
    // Key ups and repeats that mean nothing stop here too, as they would at the root.
    val action = decoder.decode(event) ?: return true
    // Directions go on as keys, which no handler in between acts on, so the root moves focus.
    if (action.direction != null) return false
    sendAbove(action)
    return true
  }

  override fun onPreKeyEvent(event: KeyEvent): Boolean = false
}
