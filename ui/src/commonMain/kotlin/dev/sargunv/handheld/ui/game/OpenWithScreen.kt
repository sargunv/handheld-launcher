package dev.sargunv.handheld.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.launch.LaunchChoice
import dev.sargunv.handheld.domain.launch.LaunchRules
import dev.sargunv.handheld.domain.launch.RuleChain
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.RowTextInset
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TwoPanes
import dev.sargunv.handheld.ui.focus.FocusLazyColumn
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * What the Open with screens show: the platform the choice is about, the game's collections when
 * it's for a game, and the apps the games can open in.
 */
internal class OpenWithContext(
  val scope: OpenWithScope,
  val platform: PlatformSlug,
  val platformName: String,
  val collections: List<Collection>,
  val apps: List<InstalledApp>,
) {
  val forGame: Boolean
    get() = scope is OpenWithScope.Game

  /** What the choice is for, such as "this game" or "Game Boy games in Favourites". */
  val subject: String
    get() =
      when (scope) {
        is OpenWithScope.Game -> "this game"
        is OpenWithScope.Platform -> "$platformName games"
        is OpenWithScope.Collection -> "$platformName games in ${collections.first().name}"
      }

  fun chain(rules: LaunchRules): RuleChain =
    chainFor(scope, platform, collections.mapTo(mutableSetOf()) { it.launchId }, rules, apps)

  /** The app that wins under [rules], by name, or null when none can open the games. */
  fun opensIn(rules: LaunchRules): String? = opensIn(chain(rules), apps)

  fun name(choice: LaunchChoice) = appName(choice, apps, platform)
}

/** The [OpenWithContext] for [scope], or null when what it's for is gone. */
internal suspend fun openWithContext(
  data: HandheldData,
  apps: AppCatalog,
  scope: OpenWithScope,
): OpenWithContext? {
  val library = data.library
  val (platform, collections) =
    when (scope) {
      is OpenWithScope.Game -> {
        val game = data.game(scope.game) ?: return null
        // A local game is in no collection.
        game.platformSlug to (game as? Rom)?.let { library.collectionsOf(it.id) }.orEmpty()
      }
      is OpenWithScope.Platform -> scope.platform to emptyList()
      is OpenWithScope.Collection -> {
        val collection =
          library.collections().first().find { it.launchId == scope.collection } ?: return null
        scope.platform to listOf(collection)
      }
    }
  val name = library.platforms().first().find { it.slug == platform }?.name ?: platform.value
  return OpenWithContext(scope, platform, name, collections, apps.apps())
}

/**
 * What the Open with screen shows: its [context], once [loaded], which is null when what it's for
 * is gone, and the [launch] rules as they stand.
 */
@Immutable
internal data class OpenWithState(
  val context: OpenWithContext?,
  val launch: LaunchRules,
  val loaded: Boolean,
)

/**
 * The Open with screen's state holder, in the store of its back stack entry, which both screens
 * read. [ready] says when its context has been read, so the screen can show whole.
 */
internal class OpenWithScreenModel(
  data: HandheldData,
  apps: AppCatalog,
  scope: OpenWithScope,
  holderScope: CoroutineScope,
) : ViewModel(holderScope) {
  private val context = MutableStateFlow<Remote<OpenWithContext?>>(Remote.Pending)

  val state: StateFlow<OpenWithState> =
    combine(context, data.settings.settings) { context, settings ->
        OpenWithState(context.read, settings.launch, context is Remote.Read)
      }
      .stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        OpenWithState(null, data.settings.settings.value.launch, false),
      )

  val ready: StateFlow<Boolean> =
    state.map { it.loaded }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

  init {
    viewModelScope.launch {
      context.value = Remote.Read(openWithContext(data, apps, scope))
    }
  }

  companion object {
    fun factory(state: AppState, scope: OpenWithScope) = viewModelFactory {
      initializer {
        OpenWithScreenModel(state.data, state.platform.apps, scope, state.holderScope())
      }
    }
  }
}

/** The holder of the Open with screen for [scope], from the current entry's store. */
@Composable
internal fun openWithModel(state: AppState, scope: OpenWithScope): OpenWithScreenModel =
  viewModel(factory = remember(state, scope) { OpenWithScreenModel.factory(state, scope) })

/**
 * Picks the app games open in, for what the screen was opened from: one game from its menu, a
 * platform's games from its menu or Settings → Emulators, or a collection's games on one platform
 * from the collection's menu. It lists the built-in session, the known emulators for the platform,
 * then every other installed app. Choosing one, or clearing the choice, goes back.
 */
@Composable
internal fun OpenWithScreen(state: AppState, screen: Screen.OpenWith) {
  val scope = screen.scope
  val shown by openWithModel(state, scope).state.collectAsStateWithLifecycle()
  val context = shown.context
  val launch = shown.launch
  Column(Modifier.fillMaxSize()) {
    PageHeader(
      when (scope) {
        is OpenWithScope.Game -> "Open ${screen.title} with"
        is OpenWithScope.Platform -> "Open ${screen.title} games with"
        is OpenWithScope.Collection ->
          context?.let { "Open ${it.subject} with" } ?: "Open ${screen.title} games with"
      },
    )
    Box(Modifier.fillMaxWidth().weight(1f).padding(top = Space.m)) {
      if (context != null) OpenWithPanes(state, context, launch)
    }
    HintBar(
      listOf(
        Hint(Action.Confirm, "Choose"),
        Hint(Action.Search, "Search"),
        Hint(Action.Back, "Back"),
      ),
    )
  }
}

/** The apps to choose from, and beside them what's chosen now. */
@Composable
private fun OpenWithPanes(state: AppState, context: OpenWithContext, launch: LaunchRules) {
  val scope = context.scope
  val current = launch.choiceAt(scope)
  val default = context.chain(launch).steps.firstOrNull { it.isDefault }?.choice?.withoutCore()
  fun choose(choice: LaunchChoice?) {
    state.data.settings.update { it.copy(launch = it.launch.withChoice(scope, choice)) }
    state.navigator.back()
  }
  val options = appOptions(context.platform, context.apps)
  TwoPanes(
    Modifier.fillMaxSize(),
    startFraction = 0.58f,
    start = { modifier ->
      if (options.isEmpty()) {
        EmptyState("No app for these games", modifier)
      } else {
        FocusLazyColumn(
          modifier,
          contentPadding = PaddingValues(bottom = Space.xl),
          verticalArrangement = Arrangement.spacedBy(Space.xxs),
        ) {
          items(options, key = AppOption::key) { option ->
            val notes =
              listOfNotNull(
                "${context.platformName} default"
                  .takeIf { option.known && option.choice.withoutCore() == default },
                "Current".takeIf { option.choice == current },
              )
            ListRow(
              option.key,
              option.label,
              value = notes.joinToString(", ").ifEmpty { null },
              selected = option.choice == current,
              onConfirm = { choose(option.choice) },
            )
          }
        }
      }
    },
    end = { modifier ->
      Column(
        modifier.padding(horizontal = RowTextInset),
        verticalArrangement = Arrangement.spacedBy(Space.m),
      ) {
        Choice(
          "Chosen for ${context.subject}",
          current?.let(context::name) ?: "Nothing chosen",
          "openWith:current",
        )
        if (current != null) {
          Choice(
            "If cleared",
            context.opensIn(launch.withChoice(scope, null)) ?: "No app",
            "openWith:cleared",
          )
        }
        if ((scope as? OpenWithScope.Game)?.game is GameKey.Local) {
          Text(
            "Kept for this file\nMoves to its game once on your server",
            role = TextRole.Body,
            quiet = true,
          )
        }
        if (current != null) Button("clear", "Clear choice", onConfirm = { choose(null) })
      }
    },
  )
}

/** One of the facts beside the apps: its [label] over its [value], with the test tag [tag]. */
@Composable
private fun Choice(label: String, value: String, tag: String) {
  Column(
    Modifier.testTag(tag).semantics(mergeDescendants = true) {},
    verticalArrangement = Arrangement.spacedBy(Space.xxs),
  ) {
    Text(label, role = TextRole.Body, quiet = true)
    Text(value, role = TextRole.Item)
  }
}

/**
 * The lower screen for Open with: where the game, or the platform's games, open, and the rule that
 * decides it. The whole chain is on a game's Details.
 */
@Composable
internal fun OpenWithSecondary(state: AppState, screen: Screen.OpenWith) {
  val shown by openWithModel(state, screen.scope).state.collectAsStateWithLifecycle()
  val context = shown.context ?: return
  val launch = shown.launch
  val chain = context.chain(launch)
  val opensIn = context.opensIn(launch)
  val subject =
    if (context.forGame) screen.title else context.subject.replaceFirstChar { it.uppercase() }
  Text(subject, role = TextRole.Body, quiet = true, maxLines = 1)
  Text(
    opensIn?.let { "Opens in $it" } ?: noEmulator(context.platform),
    Modifier.testTag("openWith:opensIn").semantics { heading() },
    role = TextRole.Title,
  )
  decidingRule(chain, context.collections, context.platformName)?.let {
    Text(it, Modifier.testTag("openWith:rule"), role = TextRole.Body, quiet = true)
  }
}

/** The app [this] picks, whichever core it loads. */
private fun LaunchChoice.withoutCore(): LaunchChoice =
  when (this) {
    is LaunchChoice.App -> copy(core = null)
    is LaunchChoice.BuiltIn -> copy(core = null)
  }
