package dev.sargunv.handheld.ui.design.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.ButtonGlyph
import dev.sargunv.handheld.ui.design.ButtonKind
import dev.sargunv.handheld.ui.design.ChoiceCard
import dev.sargunv.handheld.ui.design.CollectionStack
import dev.sargunv.handheld.ui.design.Cover
import dev.sargunv.handheld.ui.design.CoverArt
import dev.sargunv.handheld.ui.design.CoverMark
import dev.sargunv.handheld.ui.design.CoverShelf
import dev.sargunv.handheld.ui.design.CoverStrip
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.Fact
import dev.sargunv.handheld.ui.design.FactList
import dev.sargunv.handheld.ui.design.FastForwardMark
import dev.sargunv.handheld.ui.design.GameRow
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.InfoRow
import dev.sargunv.handheld.ui.design.LetterJump
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.ManualSheet
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.PageNote
import dev.sargunv.handheld.ui.design.PageTrack
import dev.sargunv.handheld.ui.design.Picture
import dev.sargunv.handheld.ui.design.PictureRow
import dev.sargunv.handheld.ui.design.PictureTile
import dev.sargunv.handheld.ui.design.PlaceholderCover
import dev.sargunv.handheld.ui.design.PlaceholderLine
import dev.sargunv.handheld.ui.design.PlaceholderTile
import dev.sargunv.handheld.ui.design.PlateSlot
import dev.sargunv.handheld.ui.design.PlatformTile
import dev.sargunv.handheld.ui.design.ProgressBar
import dev.sargunv.handheld.ui.design.QrCode
import dev.sargunv.handheld.ui.design.RestingScreen
import dev.sargunv.handheld.ui.design.Section as PageSection
import dev.sargunv.handheld.ui.design.SettingRow
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.TabPlate
import dev.sargunv.handheld.ui.design.TabTier
import dev.sargunv.handheld.ui.design.Tabs
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextField
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.Thumbnail
import dev.sargunv.handheld.ui.design.ToastPanel
import dev.sargunv.handheld.ui.design.ToggleRow
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.PadButton

/** The component sheet's focused item. */
internal const val ComponentsFocus = "sheet:primary"

/** Every component, in its states, on one tall page. */
@Composable
internal fun ComponentSheet() {
  Row(
    Modifier.fillMaxWidth().padding(vertical = Space.xl),
    horizontalArrangement = Arrangement.spacedBy(Space.xxl),
  ) {
    Column(Modifier.width(520.dp).padding(start = Space.xxl)) {
      Section("Text") {
        for (role in TextRole.entries) {
          Text("${role.name}, 2001, 42%", role = role, maxLines = 1)
        }
      }
      Section("Buttons") {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
          Button(ComponentsFocus, "Play", {}, kind = ButtonKind.Primary)
          Button("sheet:download", "Download", {}, detail = "1.2 GB")
          Button("sheet:quiet", "Open with", {}, kind = ButtonKind.Quiet)
          Button("sheet:disabled", "Stop", {}, enabled = false)
        }
        // The lower screen's plate, with a shortcut in each of its slots.
        Box(Modifier.fillMaxWidth().height(100.dp)) {
          LowerPage(
            shortcuts = {
              TouchButton(PlateSlot.First, "Play", {}, primary = true)
              TouchButton(PlateSlot.Second, "Game page", {})
              TouchButton(PlateSlot.Third, "Next", {}, hint = Action.NextShelf)
            },
          ) {}
        }
      }
      Section("Rows") {
        ListRow("sheet:row", "Library", value = "3", onConfirm = {})
        ListRow("sheet:selected", "Home", selected = true, onConfirm = {})
        SettingRow("sheet:setting", "Confirm button", "A", onConfirm = {})
        ToggleRow(
          "sheet:toggle-on",
          "Hardcore mode",
          true,
          {},
          consequence = "No save states or fast forward",
        )
        ToggleRow("sheet:toggle-off", "Allow uploads", false, {})
        ToggleRow("sheet:toggle-value", "SD card", true, {}, value = "212 GiB free")
        ListRow("sheet:component", "kotlinx-coroutines", detail = "Apache-2.0", value = "1.11.0")
        LetterJump("sheet:jump", "#ABCDFGKMPRSTZ".toList(), {})
      }
      Section("Text fields") {
        TextField(
          "sheet:address",
          rememberTextFieldState(),
          "Server address",
          "romm.example.com",
          KeyboardOptions.Default,
          {},
        )
        TextField(
          "sheet:token",
          rememberTextFieldState("rmm_0123456789"),
          "API token",
          "API token",
          KeyboardOptions.Default,
          {},
          secure = true,
        )
      }
      Section("Progress") {
        ProgressBar(0.42f)
        ProgressBar(null)
      }
      Section("Game rows") {
        GameRow(
          "sheet:game-row",
          FZeroGx.art,
          "Nintendo GameCube, 412 MiB of 1.3 GiB",
          status = "31%",
          showsProgress = true,
          progress = 0.31f,
          onConfirm = {},
        )
        GameRow(
          "sheet:game-row-failed",
          FinalFantasyX.art,
          "PlayStation 2, 3.1 GiB",
          status = "Download failed\nNo space",
          failed = true,
          onConfirm = {},
        )
      }
      Section("Choices") {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
          ChoiceCard(
            "sheet:choice-device",
            "This device",
            listOf("Saved 2 days ago", "512 KiB"),
            {},
          )
          ChoiceCard(
            "sheet:choice-server",
            "RomM",
            listOf("Saved 1 hour ago", "512 KiB"),
            {},
            mark = "Newer",
          )
        }
      }
      Section("Page sections, read rows and pictures") {
        PageSection("Achievements", fact = "12 of 40 unlocked") {
          InfoRow(
            "Class Dismissed!",
            value = "Unlocked",
            detail = "Complete Field Training",
            leading = { Thumbnail(FZeroGx.art.url) },
          )
          InfoRow(
            "Good First Impressions",
            value = "Locked",
            detail = "Earn A-Ranks on all Field Training missions",
            quiet = true,
            leading = { Thumbnail(null) },
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
          Picture(checkNotNull(FinalFantasyX.art.url), Modifier.height(120.dp))
          Picture(checkNotNull(FZeroGx.art.url), Modifier.height(120.dp))
        }
      }
    }
    Column(Modifier.weight(1f).padding(end = Space.xxl)) {
      Section("Headers") {
        PageHeader("Library", status = "Syncing")
        TabPlate {
          Tabs(
            listOf("Home", "Library", "Downloads", "Settings"),
            1,
            {},
            tier = TabTier.Places,
            previous = Action.PreviousPlace,
            next = Action.NextPlace,
            badge = { if (it == 2) "3" else null },
          )
          Tabs(listOf("On device", "Platforms", "Collections", "All games"), 1, {})
        }
        TabPlate { Tabs(listOf("PlayStation 2", "Nintendo GameCube", "Game Boy Advance"), 1, {}) }
        HintBar(
          listOf(
            Hint(Action.Confirm, "Open"),
            Hint(Action.Menu, "Menu"),
            Hint(Action.Back, "Back"),
          ),
          facts = "73 games, 18 on device",
          status = "Syncing",
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(Space.m),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          for (button in PadButton.entries) ButtonGlyph(button)
          ButtonGlyph(PadButton.DpadDown, axis = true)
          ButtonGlyph(PadButton.DpadRight, axis = true)
        }
        // As a finger holds down a hint.
        Row(
          horizontalArrangement = Arrangement.spacedBy(Space.m),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          for (button in PadButton.entries) ButtonGlyph(button, pressed = true)
          ButtonGlyph(PadButton.DpadDown, axis = true, pressed = true)
          ButtonGlyph(PadButton.DpadRight, axis = true, pressed = true)
        }
      }
      Section("Covers and marks") {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(Space.l),
          verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
          Cover(FinalFantasyX.art, 150.dp)
          Cover(FinalFantasyX.art, 150.dp, mark = CoverMark.OnDevice)
          Cover(FZeroGx.art, 150.dp, mark = CoverMark.Queued)
          Cover(FZeroGx.art, 150.dp, mark = CoverMark.Downloading(0.42f))
          Cover(FZeroGx.art, 150.dp, mark = CoverMark.Failed)
          Cover(
            CoverArt("Ikaruga", PlatformSlug("ngc"), "Nintendo GameCube", region = "Japan"),
            150.dp,
            mark = CoverMark.NotOnServer,
          )
        }
      }
      Section("Made covers") {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(Space.m),
          verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
          for ((title, slug, region) in MadeCovers) {
            Cover(CoverArt(title, PlatformSlug(slug), slug, region = region), 118.dp)
          }
        }
      }
      Section("QR code and empty state") {
        Row(
          horizontalArrangement = Arrangement.spacedBy(Space.xxl),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          QrCode("https://romm.example.com/pair/device?user_code=ABCD2345", 150.dp)
          Box(Modifier.width(320.dp).height(150.dp)) {
            EmptyState("Queue empty", detail = "Games download from their page")
          }
        }
      }
      Section("Facts") {
        FactList(
          listOf(
            Fact("Server", "romm.example.com"),
            Fact("Last sync", "Synced"),
            Fact("Library", "1,204 games, 31 platforms"),
          ),
        )
      }
      Section("Tiles and placeholders") {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
          PlatformTile(
            "sheet:ps2",
            "PlayStation 2",
            PlatformSlug("ps2"),
            Modifier.width(168.dp),
            facts = "51 games, 9 on device",
            art = platformArt("ps2"),
          )
          PlatformTile(
            "sheet:fds",
            "Family Computer Disk System",
            PlatformSlug("fds"),
            Modifier.width(168.dp),
            facts = "25 games, 3 on device",
          )
          CollectionStack(
            "sheet:collection",
            "Couch co-op",
            listOf(FinalFantasyX.art, FZeroGx.art, FinalFantasyX.art),
            112.dp,
            facts = "14 games",
          )
        }
        Row(
          horizontalArrangement = Arrangement.spacedBy(Space.l),
          verticalAlignment = Alignment.Bottom,
        ) {
          PlaceholderTile()
          PlaceholderCover(92.dp, platform = PlatformSlug("ps2"))
          PlaceholderCover(92.dp, platform = PlatformSlug("n64"))
          Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            PlaceholderLine(140.dp)
            PlaceholderLine(90.dp)
          }
        }
      }
      Section("Cover strips and shelves") {
        val arts = (listOf(FinalFantasyX) + RecentlyPlayed).map { it.art }
        CoverStrip(arts, 92.dp, Modifier.width(520.dp))
        CoverShelf(arts, 92.dp, Modifier.width(520.dp), name = "Recently played")
      }
      Section("During play") {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
          Column(Modifier.weight(1f)) {
            PictureRow("sheet:slot", "Slot 2", SheetFrame, detail = "Saved 3 hours ago")
            PictureRow("sheet:slot-empty", "Slot 4", null, detail = "Empty")
            InfoRow(
              "Village",
              detail = "Reach 500 people\n10 points",
              value = "312/500",
              quiet = true,
            )
          }
          PictureTile(
            "Slot 2",
            SheetFrame,
            Modifier.width(150.dp),
            detail = "3 hours ago",
            marked = true,
          )
        }
        Row(
          horizontalArrangement = Arrangement.spacedBy(Space.l),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ToastPanel("Achievement unlocked", detail = "Town Founder\n1 point")
          FastForwardMark()
          RestingScreen(Modifier.width(220.dp).height(70.dp), label = "Tap for manual and saves")
        }
      }
      Section("Reading a manual") {
        Row(
          horizontalArrangement = Arrangement.spacedBy(Space.l),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ManualSheet(null, 0.7f, Modifier.height(120.dp))
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            PageNote(
              "3 of 24",
              listOf(Hint(Action.NextShelf, "Page"), Hint(Action.Confirm, "Zoom")),
              shown = true,
            )
            PageTrack(2, 8, {})
            PageTrack(40, 120, {})
          }
        }
      }
    }
  }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
  Column(
    Modifier.fillMaxWidth().padding(bottom = Space.xl),
    verticalArrangement = Arrangement.spacedBy(Space.s),
  ) {
    Text(title, role = TextRole.Small, quiet = true)
    content()
  }
}

private val SheetFrame = fakeFrame(2)

private val MadeCovers =
  listOf(
    Triple("Gran Turismo 4", "ps2", null),
    Triple("Ikaruga", "ngc", "Japan"),
    Triple("Vagrant Story", "psx", null),
    Triple("Mischief Makers", "n64", null),
    Triple("Seiken Densetsu 3", "sfam", "Japan"),
    Triple("Mother 3", "gba", "Japan"),
    Triple("Hotel Dusk: Room 215", "nds", null),
    Triple("Skies of Arcadia", "dc", null),
    Triple("Patapon", "psp", null),
    Triple("The Legend of Zelda: Four Swords Adventures", "ngc", null),
    Triple("Earthbound", "snes", null),
    Triple("Kirby's Dream Land", "gb", null),
    Triple("Panzer Dragoon Saga", "saturn", null),
    Triple("Streets of Rage 2", "genesis", null),
    Triple("Xenoblade Chronicles", "wii", null),
    Triple("Metroid Dread", "switch", null),
    Triple("Some Homebrew", "unknown", null),
  )
