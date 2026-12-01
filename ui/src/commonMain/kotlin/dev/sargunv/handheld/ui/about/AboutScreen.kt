package dev.sargunv.handheld.ui.about

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.entity.License
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Fact
import dev.sargunv.handheld.ui.design.FactList
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.RowTextInset
import dev.sargunv.handheld.ui.design.ScrollingPane
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TwoPanes
import dev.sargunv.handheld.ui.focus.FocusLazyColumn
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.places.AppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * About's state holder, in the store of its back stack entry, or a licence's, which both screens
 * read: the third-party [libraries], once read, and the one in question, [shown], which is the one
 * focused on About, its first until focus lands, or the one whose licence shows.
 */
internal class AboutModel(info: AppInfo, licenceOf: String?, scope: CoroutineScope) :
  ViewModel(scope) {
  /** The components, or null until they're read. */
  val libraries: StateFlow<List<Library>?> = flow {
    emit(info.libraries())
  }
    .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  private val focused = MutableStateFlow(licenceOf)

  /** The component in question, or null while there's none. */
  val shown: StateFlow<Library?> =
    combine(libraries, focused) { libraries, id ->
        libraries?.let { it.find { library -> library.uniqueId == id } ?: it.firstOrNull() }
      }
      .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  /** Whether the components have been read, as [shown] has them. */
  val ready: StateFlow<Boolean> =
    combine(libraries, shown) { libraries, shown ->
        libraries != null && (shown != null || libraries.isEmpty())
      }
      .stateIn(viewModelScope, SharingStarted.Eagerly, false)

  /** Notes that the component with [id] has focus. */
  fun focus(id: String) {
    focused.value = id
  }

  companion object {
    fun factory(state: AppState, licenceOf: String?) = viewModelFactory {
      initializer { AboutModel(state.platform.appInfo, licenceOf, state.holderScope()) }
    }
  }
}

/**
 * The holder of About, or with [licenceOf], of that component's licence, from the current entry's
 * store.
 */
@Composable
internal fun aboutModel(state: AppState, licenceOf: String? = null): AboutModel =
  viewModel(factory = remember(state, licenceOf) { AboutModel.factory(state, licenceOf) })

/**
 * About: the app's name and version, its licence and where its source is, and the third-party
 * components it's built from. Confirming a component shows its licence texts with [onLicence].
 */
@Composable
internal fun AboutScreen(state: AppState, onLicence: (Library) -> Unit) {
  val model = aboutModel(state)
  val libraries = model.libraries.collectAsStateWithLifecycle().value
  Column(Modifier.fillMaxSize()) {
    PageHeader("About")
    TwoPanes(
      Modifier.fillMaxWidth().weight(1f).padding(top = Space.m),
      startFraction = 0.4f,
      start = { modifier ->
        Column(
          modifier.padding(horizontal = RowTextInset, vertical = Space.s).testTag("about:app"),
          verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
          Text(AppName, Modifier.semantics { heading() }, role = TextRole.Item)
          FactList(
            listOf(
              Fact("Version", state.platform.appInfo.version, tag = "about:version"),
              Fact("Licence", APP_LICENCE),
              Fact("Warranty", "None"),
              Fact("Source", SourceUrl.removePrefix("https://"), tag = "about:source"),
            ),
          )
        }
      },
      end = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
          Text(
            "Third-party components",
            Modifier.padding(horizontal = RowTextInset, vertical = Space.s).semantics { heading() },
            role = TextRole.Small,
            quiet = true,
          )
          when {
            libraries == null -> Unit
            libraries.isEmpty() ->
              Text(
                "No components listed",
                Modifier.padding(horizontal = RowTextInset),
                role = TextRole.Body,
                quiet = true,
              )
            else -> {
              val list = rememberLazyListState()
              ScrollingPane(list, Modifier.weight(1f)) { drags ->
                FocusLazyColumn(
                  Modifier.fillMaxSize(),
                  state = list,
                  contentPadding = PaddingValues(bottom = Space.s),
                  verticalArrangement = Arrangement.spacedBy(Space.xxs),
                  scrollbarDrags = drags,
                ) {
                  items(libraries, key = { it.uniqueId }) { library ->
                    ListRow(
                      "component:${library.uniqueId}",
                      library.name,
                      Modifier.onFocusChanged { if (it.isFocused) model.focus(library.uniqueId) },
                      value = library.version,
                      detail = library.licenses.joinToString(", ") { it.id }.ifEmpty { null },
                      onConfirm = { onLicence(library) },
                    )
                  }
                }
              }
            }
          }
        }
      },
    )
    HintBar(listOf(Hint(Action.Confirm, "Licence"), Hint(Action.Back, "Back")))
  }
}

/** A component's version, when it has one. */
private val Library.version: String?
  get() = artifactVersion?.ifBlank { null }

/** A licence's SPDX identifier, or its name when it has none. */
private val License.id: String
  get() = spdxId?.ifBlank { null } ?: name

/**
 * A component's licence texts, from About. Up and down scroll a little; the shoulder buttons a page
 * at a time.
 */
@Composable
internal fun LicenceScreen(state: AppState, componentId: String, name: String) {
  val library by aboutModel(state, componentId).shown.collectAsStateWithLifecycle()
  val list = rememberLazyListState()
  val scope = rememberCoroutineScope()
  val step = with(LocalDensity.current) { (Space.xxl * 3).toPx() }
  val margin = Design.metrics.pageMargin
  // Nothing here takes focus, so the scope holds it and hears the scrolling actions.
  FocusScope(
    Modifier.fillMaxSize().testTag("licence").onAction { action ->
      val page = list.layoutInfo.viewportSize.height - step
      val distance =
        when (action) {
          Action.Up -> -step
          Action.Down -> step
          Action.PreviousShelf -> -page
          Action.NextShelf -> page
          else -> return@onAction false
        }
      scope.launch { list.scrollBy(distance) }
      true
    },
  ) {
    Column(Modifier.fillMaxSize()) {
      PageHeader(name)
      LazyColumn(
        Modifier.fillMaxWidth().weight(1f),
        state = list,
        contentPadding = PaddingValues(horizontal = margin, vertical = Space.l),
        verticalArrangement = Arrangement.spacedBy(Space.m),
      ) {
        for ((index, licence) in library?.licenses.orEmpty().withIndex()) {
          item(key = "licence:$index") {
            Text(
              licence.name,
              Modifier.padding(top = if (index > 0) Space.xl else Space.xxs)
                .testTag("licence:${licence.id}")
                .semantics { heading() },
              role = TextRole.Item,
            )
          }
          // A paragraph at a time, so a long licence composes only what shows.
          items(licence.licenseContent.orEmpty().trim().split(ParagraphBreak)) { paragraph ->
            Text(paragraph, role = TextRole.Body)
          }
        }
      }
      HintBar(
        listOf(
          Hint(Action.Down, "Scroll", axis = true),
          Hint(Action.NextShelf, "Next page"),
          Hint(Action.Back, "Back"),
        ),
      )
    }
  }
}

private val ParagraphBreak = Regex("""\n\s*\n""")

/**
 * The lower screen for About and a licence: what the component in question is, its version, its
 * licences and where it's from. That's the component whose licence shows, [licenceOf], or else the
 * one focused on About.
 */
@Composable
internal fun AboutSecondary(state: AppState, licenceOf: String? = null) {
  val shown by aboutModel(state, licenceOf).shown.collectAsStateWithLifecycle()
  val library = shown ?: return
  Column(verticalArrangement = Arrangement.spacedBy(Space.l)) {
    Text(library.name, Modifier.semantics { heading() }, role = TextRole.Title)
    library.description?.ifBlank { null }?.let { Text(it, role = TextRole.Body, maxLines = 6) }
    FactList(
      listOfNotNull(
        library.version?.let { Fact("Version", it) },
        library.licenses
          .joinToString(", ") { it.name }
          .ifEmpty { null }
          ?.let { Fact("Licence", it, tag = "about:licence") },
        library.website?.ifBlank { null }?.let { Fact("Website", it.substringAfter("://")) },
      ),
    )
  }
}
