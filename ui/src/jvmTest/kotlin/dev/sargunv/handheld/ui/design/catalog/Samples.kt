package dev.sargunv.handheld.ui.design.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.ButtonKind
import dev.sargunv.handheld.ui.design.ConfirmDialog
import dev.sargunv.handheld.ui.design.Cover
import dev.sargunv.handheld.ui.design.CoverArt
import dev.sargunv.handheld.ui.design.CoverGrid
import dev.sargunv.handheld.ui.design.CoverMark
import dev.sargunv.handheld.ui.design.CoverTile
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.FaceButtons
import dev.sargunv.handheld.ui.design.Fact
import dev.sargunv.handheld.ui.design.FactList
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.NeighborHeader
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.PlatformTile
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.SettingRow
import dev.sargunv.handheld.ui.design.Shelf
import dev.sargunv.handheld.ui.design.ShelfRow
import dev.sargunv.handheld.ui.design.SideMenu
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.ToggleRow
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.design.TwoPanes
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.FacePosition
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.PadButton
import java.io.File

/** A sample screen of the catalog, with the item that has focus. */
internal class Sample(
  val name: String,
  val initialFocus: String?,
  val content: @Composable BoxScope.() -> Unit,
)

internal val Samples: List<Sample>
  get() =
    listOf(
      Sample("home", "played:${FinalFantasyX.id}") { HomeSample() },
      Sample("grid", "grid:${FZeroGx.id}") { GridSample() },
      Sample("game", "game:play") { GameSample() },
      Sample("settings", "setting:confirm") { SettingsSample() },
      Sample("dialog", null) {
        HomeSample()
        ConfirmDialog(
          "remove",
          title = "Remove Ico?",
          confirmLabel = "Remove",
          fact = "Saves stay on your server",
          onConfirm = {},
          onDismissRequest = {},
        )
      },
      Sample("menu", null) {
        HomeSample()
        SideMenu({}, "Menu", initialFocus = "main:home") {
          ListRow("main:home", "Home", selected = true, onConfirm = {})
          ListRow("main:library", "Library", onConfirm = {})
          ListRow("main:downloads", "Downloads", value = "3", onConfirm = {})
          ListRow("main:settings", "Settings", onConfirm = {})
        }
      },
      Sample("lower", null) { LowerSample() },
      Sample("settings-lower", null) { SettingsLowerSample() },
    ) + PlaySamples

/** A game as the samples show it. */
internal data class FakeGame(
  val id: Long,
  val title: String,
  val platform: String,
  val platformName: String,
  val year: Int? = null,
  val genre: String? = null,
  val cover: String? = null,
  val region: String? = null,
) {
  val art: CoverArt
    get() = CoverArt(title, PlatformSlug(platform), platformName, cover?.let(::resource), region)

  val facts: String
    get() = listOfNotNull(platformName, year?.toString(), genre).joinToString(" · ")
}

private fun resource(name: String): File =
  File(checkNotNull(FakeGame::class.java.classLoader.getResource("catalog/$name.jpg")).toURI())

/** RomM's picture of [slug]'s hardware, or null for a platform the catalog has none for. */
internal fun platformArt(slug: String): File? =
  FakeGame::class.java.classLoader.getResource("catalog/platforms/$slug.ico")?.let {
    File(it.toURI())
  }

private const val PS2 = "PlayStation 2"
private const val NGC = "Nintendo GameCube"

internal val FinalFantasyX =
  FakeGame(5162, "Final Fantasy X", "ps2", PS2, 2001, "Adventure", "ps2-5162")
internal val FZeroGx = FakeGame(4490, "F-Zero GX", "ngc", NGC, 2003, "Racing", "ngc-4490")
private val BeyondGoodAndEvil =
  FakeGame(4502, "Beyond Good & Evil", "ngc", NGC, 2003, "Adventure", "ngc-4502")

internal val RecentlyPlayed =
  listOf(
    FakeGame(5160, "Dragon Quest VIII", "ps2", PS2, 2004, "Role-playing", "ps2-5160"),
    FZeroGx,
    FakeGame(6238, "Banjo-Kazooie", "n64", "Nintendo 64", 1998, "Platform", "n64-6238"),
    FakeGame(
      4674,
      "Castlevania: Symphony of the Night",
      "psx",
      "PlayStation",
      1997,
      null,
      "psx-4674",
    ),
    FakeGame(7128, "Final Fantasy V", "sfam", "Super Famicom", 1992, null, "sfam-7128"),
    FakeGame(4837, "Jet Grind Radio", "dc", "Dreamcast", 2000, null, "dc-4837"),
    FakeGame(5387, "Chrono Trigger", "nds", "Nintendo DS", 2008, null, "nds-5387"),
  )

private val Marks = listOf(CoverMark.OnDevice, CoverMark.OnDevice, CoverMark.OnDevice, null)

private class FakePlatform(val name: String, val slug: String, val games: Int, val onDevice: Int)

private val Platforms =
  listOf(
    FakePlatform(PS2, "ps2", 51, 9),
    FakePlatform(NGC, "ngc", 73, 18),
    FakePlatform("Game Boy Advance", "gba", 112, 40),
    FakePlatform("PlayStation", "psx", 51, 6),
    FakePlatform("Nintendo 64", "n64", 34, 11),
    FakePlatform("Dreamcast", "dc", 25, 3),
  )

private val HomeHints = listOf(Hint(Action.Confirm, "Play"), Hint(Action.Menu, "Menu"))

@Composable
private fun HomeSample() {
  val metrics = Design.metrics
  Column(Modifier.fillMaxSize()) {
    PageHeader("Home", status = "Syncing")
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
      Shelf("Recently played") {
        ShelfRow {
          item {
            CoverTile(
              "played:${FinalFantasyX.id}",
              FinalFantasyX.art,
              metrics.heroCoverHeight,
              facts = FinalFantasyX.facts,
              mark = CoverMark.OnDevice,
            )
          }
          items(RecentlyPlayed.withIndex().toList(), key = { it.value.id }) { (index, game) ->
            CoverTile(
              "played:${game.id}",
              game.art,
              metrics.shelfCoverHeight,
              facts = game.facts,
              mark = Marks.getOrNull(index),
            )
          }
        }
      }
      Shelf("Platforms") {
        ShelfRow {
          items(Platforms, key = { it.slug }) { platform ->
            PlatformTile(
              "platform:${platform.slug}",
              platform.name,
              PlatformSlug(platform.slug),
              Modifier.width(metrics.tileWidth),
              facts = "${platform.games} games · ${platform.onDevice} on this device",
              art = platformArt(platform.slug),
            )
          }
        }
      }
    }
    HintBar(HomeHints)
  }
}

private val GridGames: List<Pair<FakeGame, CoverMark?>> =
  listOf(
    FakeGame(4504, "Animal Crossing", "ngc", NGC, 2002, "Simulator", "ngc-4504") to
      CoverMark.OnDevice,
    BeyondGoodAndEvil to CoverMark.OnDevice,
    FakeGame(4498, "Burnout 2: Point of Impact", "ngc", NGC, 2002, "Racing", "ngc-4498") to
      CoverMark.Downloading(0.42f),
    FakeGame(9001, "Tales of Symphonia", "ngc", NGC, 2004, "Role-playing") to CoverMark.OnDevice,
    FZeroGx to CoverMark.OnDevice,
    FakeGame(9002, "Fire Emblem: Path of Radiance", "ngc", NGC, 2005) to CoverMark.Queued,
    FakeGame(9003, "Godzilla: Destroy All Monsters Melee", "ngc", NGC, 2002) to CoverMark.Failed,
    FakeGame(9004, "Ikaruga", "ngc", NGC, 2003, region = "Japan") to CoverMark.NotOnServer,
    FakeGame(9005, "Pikmin 2", "ngc", NGC, 2004) to null,
    FakeGame(9006, "The Legend of Zelda: Four Swords Adventures", "ngc", NGC, 2004) to null,
    FakeGame(9007, "Metroid Prime", "ngc", NGC, 2002) to CoverMark.OnDevice,
    FakeGame(9008, "Viewtiful Joe", "ngc", NGC, 2003) to null,
    FakeGame(9009, "Wave Race: Blue Storm", "ngc", NGC, 2001) to null,
    FakeGame(9010, "Super Monkey Ball", "ngc", NGC, 2001) to null,
  )

@Composable
private fun GridSample() {
  PlatformTone(PlatformSlug("ngc"))
  val metrics = Design.metrics
  Column(Modifier.fillMaxSize()) {
    NeighborHeader(PS2, NGC, "Game Boy Advance", status = "73 games · 18 on this device")
    CoverGrid(Modifier.weight(1f)) {
      items(GridGames, key = { it.first.id }) { (game, mark) ->
        CoverTile(
          "grid:${game.id}",
          game.art,
          metrics.gridCoverHeight,
          facts = game.facts,
          mark = mark,
        )
      }
    }
    HintBar(
      listOf(Hint(Action.Confirm, "Open"), Hint(Action.Menu, "Menu"), Hint(Action.Back, "Back")),
    )
  }
}

private const val Summary =
  "In the future, on the planet Hillys, the population suffers from constant attacks from the " +
    "alien DomZ. Jade, a reporter, uncovers a conspiracy that reaches the planet's own defenders, " +
    "and sets out with her camera to show everyone what she finds."

@Composable
private fun GameSample() {
  PlatformTone(PlatformSlug("ngc"))
  val metrics = Design.metrics
  val game = BeyondGoodAndEvil.copy(cover = null)
  Column(Modifier.fillMaxSize()) {
    Row(
      Modifier.weight(1f)
        .fillMaxWidth()
        .padding(start = metrics.pageMargin, end = metrics.pageMargin, top = Space.xxl),
      horizontalArrangement = Arrangement.spacedBy(Space.xxl),
    ) {
      Cover(game.art, metrics.pageCoverHeight, mark = CoverMark.OnDevice)
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(game.title, role = TextRole.GameTitle)
        Spacer(Modifier.height(Space.m))
        Text("$NGC · 2003 · Adventure · Ubisoft", role = TextRole.Facts)
        Spacer(Modifier.height(Space.xl))
        Row(
          horizontalArrangement = Arrangement.spacedBy(Space.l),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Button("game:play", "Play", onConfirm = {}, kind = ButtonKind.Primary)
          Text("Last played 3 days ago · Saved on Thor · Synced", role = TextRole.Facts)
        }
        Spacer(Modifier.height(Space.xxl))
        Text("About", role = TextRole.SectionTitle)
        Spacer(Modifier.height(Space.xs))
        Text(Summary, Modifier.widthIn(max = 560.dp), role = TextRole.Body)
      }
    }
    HintBar(
      listOf(Hint(Action.Confirm, "Play"), Hint(Action.Menu, "Menu"), Hint(Action.Back, "Back")),
    )
  }
}

@Composable
private fun SettingsSample() {
  Column(Modifier.fillMaxSize()) {
    PageHeader("Settings", status = "Synced")
    TwoPanes(
      Modifier.weight(1f).padding(vertical = Space.m),
      start = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
          ListRow("section:controls", "Controls", selected = true, onConfirm = {})
          ListRow("section:romm", "RomM", onConfirm = {})
          ListRow("section:ra", "RetroAchievements", onConfirm = {})
          ListRow("section:emulators", "Emulators", onConfirm = {})
          ListRow("section:storage", "Storage", onConfirm = {})
          ListRow("section:about", "About", onConfirm = {})
        }
      },
      end = { modifier ->
        Column(
          modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(Space.xxs),
        ) {
          SettingRow("setting:confirm", "Confirm button", "A", onConfirm = {})
          SettingRow("setting:abutton", "A button position", "Right", onConfirm = {})
          ToggleRow(
            "setting:hardcore",
            "Hardcore mode",
            checked = true,
            onToggle = {},
            consequence = "No save states or fast forward",
          )
          ToggleRow("setting:uploads", "Allow uploads", checked = false, onToggle = {})
          SettingRow("setting:server", "Server", "romm.example.com")
        }
      },
    )
    HintBar(listOf(Hint(Action.Confirm, "Change"), Hint(Action.Back, "Back")))
  }
}

@Composable
private fun LowerSample() {
  val game = FinalFantasyX
  Box(Modifier.fillMaxSize()) {
    LowerPage {
      Row(horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
        Cover(game.art, 160.dp, mark = CoverMark.OnDevice)
        Column(
          Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
          Text(game.title, role = TextRole.LowerTitle)
          Text(game.facts, role = TextRole.Facts)
        }
      }
      Text(
        "Tidus, a star athlete of the city of Zanarkand, is swept a thousand years into the " +
          "future by Sin, and joins a summoner on her pilgrimage to defeat it.",
        role = TextRole.Body,
        maxLines = 3,
      )
      Text("Last played 2 days ago\nSaved on Thor 2 days ago · Synced", role = TextRole.Facts)
      Spacer(Modifier.weight(1f))
      Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        TouchButton("Play", {}, Modifier.weight(1f), primary = true)
        TouchButton("Game page", {}, Modifier.weight(1f))
      }
    }
  }
}

@Composable
private fun SettingsLowerSample() {
  Column(
    Modifier.fillMaxSize().padding(horizontal = Space.xxl, vertical = Space.xl),
    verticalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    Text("Controls", role = TextRole.LowerTitle)
    FaceButtons(
      mapOf(
        FacePosition.North to PadButton.X,
        FacePosition.East to PadButton.A,
        FacePosition.South to PadButton.B,
        FacePosition.West to PadButton.Y,
      ),
      confirm = PadButton.B,
      back = PadButton.A,
      Modifier.align(Alignment.CenterHorizontally),
    )
    FactList(listOf(Fact("Confirm button", "B"), Fact("A button position", "Right")))
  }
}
