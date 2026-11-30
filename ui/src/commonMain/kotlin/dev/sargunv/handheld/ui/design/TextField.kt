package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.input.Action

/**
 * A text field for a controller, with its [label] above it: an item that focus moves over like any
 * other, and that starts editing on [Action.Confirm] or a tap. The system's on-screen keyboard
 * shows while it's editing, and goes away when editing stops. [Action.Back], [Action.Confirm] or
 * moving focus away stops editing; the keyboard's action key, such as Done or Search, stops it and
 * calls [onSubmit]. While it holds text, a Clear at its end empties it on a tap, without moving
 * focus; a controller player selects the text with the keyboard instead.
 *
 * @param key the field's focus key; see [focusItem].
 * @param label names the field, above it and to accessibility services.
 * @param placeholder shows in the empty field, such as an example of what goes in it.
 * @param secure hides what's typed, for secrets.
 * @param editOnStart starts editing as soon as the field first takes focus, as a search's field
 *   does, so the player can type straight away.
 */
@Composable
fun TextField(
  key: String,
  field: TextFieldState,
  label: String,
  placeholder: String,
  keyboardOptions: KeyboardOptions,
  onSubmit: () -> Unit,
  modifier: Modifier = Modifier,
  secure: Boolean = false,
  editOnStart: Boolean = false,
) {
  var editing by remember { mutableStateOf(false) }
  // Waits for the field to take focus, so the screen putting focus on it doesn't end the editing.
  var startPending by remember { mutableStateOf(editOnStart) }
  val keyboard = rememberSoftKeyboard()
  val itemRequester = remember { FocusRequester() }
  val fieldRequester = remember { FocusRequester() }
  fun stopEditing() {
    itemRequester.requestFocus()
    editing = false
  }
  val text = field.text
  // Shown text that a screen reader would read as dots, or as a placeholder, says nothing; the
  // label names the field and says what it holds.
  val value =
    when {
      text.isEmpty() -> "empty"
      secure -> "entered"
      else -> text.toString()
    }
  val colors = Design.colors
  val textStyle = Design.type[TextRole.Body].copy(color = colors.ink)
  Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s)) {
    // The field's description says it, so it's said once.
    Text(label, Modifier.clearAndSetSemantics {}, role = TextRole.Small, quiet = true)
    val clears = text.isNotEmpty()
    Row(
      Modifier.fillMaxWidth()
        // Before the item, whose description hides the Clear inside from accessibility services.
        .then(
          if (clears) {
            Modifier.semantics {
              customActions =
                listOf(
                  CustomAccessibilityAction(CLEAR) {
                    field.clearText()
                    true
                  },
                )
            }
          } else {
            Modifier
          },
        )
        .focusRequester(itemRequester)
        .onFocusChanged {
          if (it.isFocused && startPending) {
            startPending = false
            editing = true
          }
        }
        .focusItem(
          key,
          lift = Lift.Button,
          onConfirm = { if (editing) stopEditing() else editing = true },
          description = if (editing) null else "$label: $value",
          onAction = { action ->
            if (action == Action.Back && editing) {
              stopEditing()
              true
            } else {
              false
            }
          },
        )
        .background(colors.raised, Shapes.control)
        .then(if (editing) Modifier.border(1.5.dp, colors.ink, Shapes.control) else Modifier)
        .heightIn(min = FieldHeight)
        .padding(start = FieldInset),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        Modifier.weight(1f)
          .padding(top = Space.m, bottom = Space.m, end = if (clears) 0.dp else FieldInset),
        contentAlignment = Alignment.CenterStart,
      ) {
        if (editing) {
          var hadFocus by remember { mutableStateOf(false) }
          val fieldModifier =
            Modifier.fillMaxWidth().focusRequester(fieldRequester).onFocusChanged {
              if (it.isFocused) {
                hadFocus = true
                // Android shows no keyboard of its own for a field focused from a controller.
                keyboard.show()
              } else if (hadFocus) {
                // Focus that moves on, such as with the D-pad, ends editing too.
                editing = false
              }
            }
          // However editing ends, the keyboard goes with it.
          DisposableEffect(keyboard) { onDispose { keyboard.hide() } }
          val cursor = SolidColor(colors.ink)
          val submit = {
            stopEditing()
            onSubmit()
          }
          if (secure) {
            BasicSecureTextField(
              state = field,
              modifier = fieldModifier,
              textStyle = textStyle,
              keyboardOptions = keyboardOptions,
              onKeyboardAction = { submit() },
              cursorBrush = cursor,
              textObfuscationMode = TextObfuscationMode.Hidden,
            )
          } else {
            BasicTextField(
              state = field,
              modifier = fieldModifier,
              textStyle = textStyle,
              keyboardOptions = keyboardOptions,
              onKeyboardAction = { submit() },
              lineLimits = TextFieldLineLimits.SingleLine,
              cursorBrush = cursor,
            )
          }
          LaunchedEffect(Unit) { fieldRequester.requestFocus() }
        } else {
          Text(
            when {
              text.isEmpty() -> placeholder
              secure -> "•".repeat(minOf(text.length, 32))
              else -> text.toString()
            },
            role = TextRole.Body,
            color = if (text.isEmpty()) colors.quiet else colors.ink,
            maxLines = 1,
          )
        }
      }
      if (clears) {
        // Touch only, and as tall as the field, so it's easy to hit.
        Box(
          Modifier.heightIn(min = FieldHeight)
            .testTag("$key:clear")
            .touchOnly { field.clearText() }
            .padding(horizontal = FieldInset),
          contentAlignment = Alignment.Center,
        ) {
          Text(CLEAR, role = TextRole.Small, quiet = true, maxLines = 1)
        }
      }
    }
  }
}

private const val CLEAR = "Clear"

private val FieldHeight = 48.dp

/** The room between a field's outline and its text. */
private val FieldInset = 16.dp
