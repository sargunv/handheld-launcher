package dev.sargunv.handheld.ui.focus

import androidx.compose.foundation.Indication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.sargunv.handheld.ui.design.Lift
import dev.sargunv.handheld.ui.design.Shapes
import dev.sargunv.handheld.ui.design.lift
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.LocalActionSender
import dev.sargunv.handheld.ui.input.keepActionKeys
import dev.sargunv.handheld.ui.input.onAction

/**
 * Makes this element a focusable item: it takes focus, lifts while focused, sinks a little while
 * pressed, and handles the actions sent to it. A tap focuses it and confirms it; a long press
 * focuses it and opens its menu, as [Action.Menu] does, wherever that's handled.
 *
 * [key] identifies the item within its [FocusScope], which puts focus back on it when the scope
 * becomes active again, and within its list (such as a [FocusLazyRow]), which puts focus back on it
 * when focus moves into the list. It has to be unique and stable within the scope. It's also the
 * item's test tag, unless a test tag before this modifier sets another.
 *
 * Accessibility services see the item as one element, with the text inside it as its label, and the
 * screen reader's focus follows the controller's. A screen reader's activation confirms it, and its
 * long press opens the menu. Only the items of the active [FocusScope] answer, so nothing behind a
 * dialog can be pressed.
 *
 * @param lift how it shows focus. A component that lifts only a part of itself, such as a cover
 *   tile's cover, passes [Lift.None] and lifts that part.
 * @param shape the item's outline, which the lift's shadow follows.
 * @param interactionSource receives its focus and presses, for a component that shows more while
 *   focused or lifts a part of itself.
 * @param onConfirm called on [Action.Confirm] and on a tap, after the tap focuses it.
 * @param role what kind of element accessibility services say it is. Items that confirm are buttons
 *   by default.
 * @param description the item's label for accessibility services, in place of the text inside it,
 *   for an item whose text doesn't say what it is, such as a cover.
 * @param stateDescription the item's state, for accessibility services, when its text doesn't say.
 * @param onAction called with the other actions; return true to consume one.
 */
@Composable
fun Modifier.focusItem(
  key: String,
  lift: Lift = Lift.Surface,
  shape: Shape = Shapes.control,
  interactionSource: MutableInteractionSource? = null,
  onConfirm: (() -> Unit)? = null,
  role: Role? = if (onConfirm != null) Role.Button else null,
  description: String? = null,
  stateDescription: String? = null,
  onAction: (Action) -> Boolean = { false },
): Modifier {
  val focusScope = LocalFocusScope.current
  val scope = focusScope?.memory
  val list = LocalFocusMemory.current
  val sender = LocalActionSender.current
  val requester = remember { FocusRequester() }
  val spot = remember(requester) { FocusSpot(requester) }
  val interactions = interactionSource ?: remember { MutableInteractionSource() }
  val focused by interactions.collectIsFocusedAsState()
  val pressed by interactions.collectIsPressedAsState()
  val currentOnConfirm by rememberUpdatedState(onConfirm)
  val currentOnAction by rememberUpdatedState(onAction)
  // Only in the active scope: a tap or a screen reader could otherwise reach items behind a dialog.
  val active = focusScope?.isActive != false

  DisposableEffect(scope, list, key, requester) {
    scope?.register(key, requester)
    list?.register(key, requester)
    list?.place(spot)
    onDispose {
      scope?.unregister(key, requester)
      list?.unregister(key, requester)
      list?.unplace(spot)
    }
  }
  // A tap focuses the item where it is: its list scrolls it only as far as it shows whole.
  val focusAtTouch = {
    sender?.touched = true
    requester.requestFocus()
  }

  return this.testTag(key)
    // Where it is, unlifted, so its list can find it on screen after a swipe.
    .onPlaced { spot.coordinates = it }
    .semantics(mergeDescendants = true) { stateDescription?.let { this.stateDescription = it } }
    .focusRequester(requester)
    .onFocusChanged {
      if (it.isFocused) {
        scope?.onItemFocused(key, list)
        list?.onItemFocused(key)
        list?.focusedSpot = spot
      }
    }
    .onAction { action ->
      val confirm = currentOnConfirm
      if (action == Action.Confirm && confirm != null) {
        confirm()
        true
      } else {
        currentOnAction(action)
      }
    }
    // A clickable takes focus only outside touch mode on Android, but an item takes it after a tap
    // too, so the controller carries on from there.
    .then(if (active) Modifier.focusProperties { canFocus = true } else Modifier)
    .combinedClickable(
      interactionSource = interactions,
      indication = null,
      enabled = active,
      role = role,
      onLongClick = {
        focusAtTouch()
        // Through the sender, since the menu is often an ancestor's, such as a shelf's.
        sender?.send(Action.Menu)
      },
      onClick = {
        focusAtTouch()
        currentOnConfirm?.invoke()
      },
    )
    // The clickable would confirm on Enter's key up too; keys go to the actions above, on key down.
    .keepActionKeys()
    // Inside the focus target, so a lifted item's rise and growth don't move where focus searches
    // from: lifted, a tile's top is above its neighbors', which Down would otherwise take for
    // below.
    .lift(focused, lift, shape, pressed)
    // Last, since it clears what the modifiers after it would add, but not what came before.
    .then(
      if (description != null) Modifier.clearAndSetSemantics { contentDescription = description }
      else Modifier,
    )
}

/**
 * Makes this element a [role] that a tap or a screen reader's activation calls [onTap] on. It never
 * takes focus, so the controller's focus stays where it is, as on the lower screen.
 *
 * @param indication how it shows a press, from the design.
 * @param interactionSource receives its presses, for a component that shows them itself.
 */
internal fun Modifier.touchOnly(
  role: Role = Role.Button,
  indication: Indication? = null,
  interactionSource: MutableInteractionSource? = null,
  onTap: () -> Unit,
): Modifier = focusProperties {
  canFocus = false
}
  .clickable(
    interactionSource = interactionSource,
    indication = indication,
    role = role,
    onClick = onTap,
  )
