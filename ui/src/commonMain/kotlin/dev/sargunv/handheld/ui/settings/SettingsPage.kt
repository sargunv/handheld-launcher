package dev.sargunv.handheld.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import dev.sargunv.handheld.data.downloads.StorageSpace
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.romm.RommAccount
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.ScrollingPane
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.TwoPanes
import dev.sargunv.handheld.ui.downloads.rememberStorageSpaces
import dev.sargunv.handheld.ui.focus.FocusLazyColumn
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.focus.LocalFocusScope
import dev.sargunv.handheld.ui.game.InstalledApp
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.SyncHintBar
import dev.sargunv.handheld.ui.places.signedIn
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first

/** The sections of Settings, in the order the page lists them. */
enum class SettingsSection(val title: String) {
  RomM("RomM"),
  OpenWith("Open with"),
  BuiltInPlayer("Built-in player"),
  Storage("Storage"),
  About("About");

  /** The section's item in the list, and its test tag. */
  internal val key: String
    get() = "settings:$name"
}

/** The sections Settings offers: Built-in player and About, and the rest once [signedIn]. */
internal fun settingsSections(signedIn: Boolean): List<SettingsSection> =
  SettingsSection.entries.filter {
    when (it) {
      SettingsSection.BuiltInPlayer,
      SettingsSection.About -> true
      SettingsSection.RomM,
      SettingsSection.OpenWith,
      SettingsSection.Storage -> signedIn
    }
  }

/** What the Settings page shows, kept outside it so a link or development tools can jump to it. */
@Stable
class SettingsView {
  /** The section last focused in the list or jumped to, which shows while it's offered. */
  var section: SettingsSection by mutableStateOf(SettingsSection.RomM)
    internal set

  /** The section on the right: [section], or else the first of [offered]. */
  internal fun shown(offered: List<SettingsSection>): SettingsSection =
    section.takeIf { it in offered } ?: offered.first()

  /** The library's platforms, once read, which Open with lists. */
  internal var platforms: List<Platform>? by mutableStateOf(null)

  /** The installed apps, read while Open with shows. */
  internal var apps: List<InstalledApp>? by mutableStateOf(null)

  /** The mounted storage and the room each has, read while Storage shows. */
  internal var spaces: List<StorageSpace> by mutableStateOf(emptyList())

  /** Sections to move focus to once the page shows, for development tools. */
  internal val jumps = Channel<SettingsSection>(Channel.CONFLATED)

  /** Shows [section], with focus on it in the list. */
  fun jumpTo(section: SettingsSection) {
    this.section = section
    jumps.trySend(section)
  }
}

/**
 * Settings: the sections in a list on the left, and the focused section's settings on the right.
 * About's row opens it with [onAbout].
 */
@Composable
internal fun SettingsPage(state: AppState, onAbout: () -> Unit) {
  val view = state.settingsView
  val romm by state.data.romm.state.collectAsState()
  val sync by state.data.romm.sync.collectAsState()
  val uploadAccess by state.data.romm.uploadAccess.collectAsState()
  val settings by state.data.settings.settings.collectAsState()
  val raAccount = state.platform.retroAchievements?.account?.collectAsState()?.value
  val raAttempt = state.platform.retroAchievements?.attempt?.collectAsState()?.value
  val signedIn = romm.signedIn == true
  val sections = settingsSections(signedIn)
  val section = view.shown(sections)
  var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
  val open = { it: SettingsDialog -> dialog = it }
  val close = { dialog = null }
  SectionData(state, section, signedIn)
  val mounted = view.spaces.map { it.target }
  var storageRefused by remember(section) { mutableStateOf(false) }
  val toggleStorage = { target: StorageTarget ->
    storageRefused = !state.toggleStorage(target, mounted)
  }
  // The section's settings, which Right from the list enters at the top.
  val pane = remember { FocusRequester() }
  var inPane by remember { mutableStateOf(false) }
  var inList by remember { mutableStateOf(false) }

  FocusScope(Modifier.fillMaxSize(), initialFocus = section.key) {
    val focusScope = LocalFocusScope.current
    LaunchedEffect(view, focusScope) {
      for (jump in view.jumps) focusScope?.focus(jump.key)
    }
    // Signing in to RetroAchievements or out of it replaces the rows that had focus, so focus goes
    // to the rows that take their place, below the A button's. Signing out is confirmed in a
    // dialog, which may still hold focus when the account goes, so this waits for it to close.
    val raSignedIn = raAccount != null
    val raSignedInBefore = remember { mutableStateOf(raSignedIn) }
    LaunchedEffect(raSignedIn) {
      val changed = raSignedIn != raSignedInBefore.value
      raSignedInBefore.value = raSignedIn
      val focused = section == SettingsSection.BuiltInPlayer && !inList
      if (changed && focused && focusScope != null) {
        snapshotFlow { focusScope.isActive }.first { it }
        focusScope.focus(if (raSignedIn) "settings:ra:account" else "settings:ra:username")
      }
    }
    Column(Modifier.fillMaxSize()) {
      TwoPanes(
        Modifier.fillMaxWidth().weight(1f),
        start = { modifier ->
          // Up and Down stay within each column, so the section on the right doesn't change while
          // moving through its settings.
          FocusLazyColumn(
            modifier.onFocusChanged { inList = it.hasFocus },
            contentPadding = PaddingValues(top = Space.l, bottom = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.xxs),
            walls = VerticalWalls,
          ) {
            items(sections, key = { it.key }) {
              SectionRow(
                it,
                selected = it == section,
                onFocus = { view.section = it },
                // A section whose settings are still loading keeps focus in the list.
                onRight = { pane.requestFocus(FocusDirection.Enter) || true },
              )
            }
          }
        },
        end = { modifier ->
          key(section) {
            val list = rememberLazyListState()
            ScrollingPane(list, modifier) { drags ->
              FocusLazyColumn(
                Modifier.fillMaxSize().focusRequester(pane).onFocusChanged { inPane = it.hasFocus },
                state = list,
                contentPadding = PaddingValues(top = Space.l, bottom = Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.xxs),
                walls = VerticalWalls,
                scrollbarDrags = drags,
              ) {
                when (section) {
                  SettingsSection.RomM ->
                    (romm as? RommAccount)?.let { account ->
                      romm(state, account, sync, uploadAccess, open) {
                        state.signOut(keepQueue = true)
                      }
                    }
                  SettingsSection.OpenWith ->
                    openWith(state, settings, view.platforms, view.apps, open)
                  SettingsSection.BuiltInPlayer ->
                    builtInPlayer(state, settings, raAccount, raAttempt, open)
                  SettingsSection.Storage ->
                    storage(settings.storage, view.spaces, storageRefused, toggleStorage, open)
                  SettingsSection.About -> about(state, onAbout)
                }
              }
            }
          }
        },
      )
      SyncHintBar(
        state,
        listOfNotNull(
          Hint(Action.Confirm, "Choose"),
          // Signed in, Settings is a place, which Back leaves for Home.
          Hint(Action.Back, if (signedIn) "Home" else "Back"),
          // Each storage volume has a menu, which moves it.
          Hint(Action.Menu, "Menu").takeIf { inPane && section == SettingsSection.Storage },
        ),
      )
    }
    when (val shown = dialog) {
      null -> {}
      SettingsDialog.SignOut ->
        SignOutDialog(
          onSignOut = {
            close()
            state.signOut()
          },
          onDismissRequest = close,
        )
      SettingsDialog.SignOutOfRetroAchievements ->
        RetroAchievementsSignOutDialog(
          onSignOut = {
            close()
            state.platform.retroAchievements?.signOut()
          },
          onDismissRequest = close,
        )
      SettingsDialog.CloseEmulators ->
        CloseEmulatorsDialog(
          onTurnOn = {
            state.data.settings.update { it.copy(closeEmulators = true) }
            close()
          },
          onDismissRequest = close,
        )
      is SettingsDialog.StorageMenu ->
        mounted
          .find { it.id == shown.id }
          ?.let { target ->
            StorageMenu(
              target,
              settings.storage,
              mounted,
              onMove = { moved -> state.data.settings.update { it.copy(storage = moved) } },
              onToggle = { toggleStorage(target) },
              onDismissRequest = close,
            )
          }
    }
  }
}

/**
 * Reads what the [section] shows into the [AppState.settingsView]: the library's platforms once
 * [signedIn], the installed apps while Open with shows, and the storage while Storage does.
 */
@Composable
private fun SectionData(state: AppState, section: SettingsSection, signedIn: Boolean) {
  val view = state.settingsView
  val spaces by
    rememberStorageSpaces(state.data.downloads, active = section == SettingsSection.Storage)
  LaunchedEffect(spaces) { view.spaces = spaces }
  LaunchedEffect(state.data.library, signedIn) {
    if (signedIn) state.data.library.platforms().collect { view.platforms = it }
  }
  LaunchedEffect(state.platform.apps, section) {
    if (section == SettingsSection.OpenWith) view.apps = state.platform.apps.apps()
  }
}

/** The dialog open over Settings. */
internal sealed interface SettingsDialog {
  data object SignOut : SettingsDialog

  data object SignOutOfRetroAchievements : SettingsDialog

  data object CloseEmulators : SettingsDialog

  /** The menu on the storage with [id]. */
  data class StorageMenu(val id: String) : SettingsDialog
}

/** Directions that can't leave a column through its ends. */
private val VerticalWalls = setOf(FocusDirection.Up, FocusDirection.Down)

@Composable
private fun SectionRow(
  section: SettingsSection,
  selected: Boolean,
  onFocus: () -> Unit,
  onRight: () -> Boolean,
) {
  ListRow(
    section.key,
    section.title,
    Modifier.onFocusChanged { if (it.isFocused) onFocus() },
    selected = selected,
    // Confirming selects it too, for accessibility services, which move their own focus.
    onConfirm = onFocus,
    onAction = { action -> action == Action.Right && onRight() },
  )
}
