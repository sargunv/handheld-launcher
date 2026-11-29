package dev.sargunv.handheld.ui.screens

import dev.sargunv.handheld.ui.TestServer
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * The library the screens show: a RomM server's platforms, games and collections, like a player's,
 * with box art for the games the catalog has covers of and made covers for the rest. RomM's
 * pictures of the platforms' hardware are there for all but the Super Famicom, so its tile shows
 * what a platform without one does.
 */
internal object FakeLibrary {
  val platforms =
    listOf(
      FakePlatform(1, "ps2", "PlayStation 2"),
      FakePlatform(2, "ngc", "Nintendo GameCube"),
      FakePlatform(3, "gba", "Game Boy Advance"),
      FakePlatform(4, "psx", "PlayStation"),
      FakePlatform(5, "n64", "Nintendo 64"),
      FakePlatform(6, "dc", "Dreamcast"),
      FakePlatform(7, "nds", "Nintendo DS"),
      FakePlatform(8, "sfam", "Super Famicom"),
    )

  private val ps2 = platforms[0]
  private val ngc = platforms[1]
  private val gba = platforms[2]
  private val psx = platforms[3]
  private val n64 = platforms[4]
  private val dc = platforms[5]
  private val nds = platforms[6]
  private val sfam = platforms[7]

  /**
   * The game with everything: on the device, played last, with saves, a manual and achievements.
   */
  val AdvanceWars =
    FakeRom(
      5853,
      "Advance Wars",
      gba,
      2001,
      listOf("Strategy", "Turn-based strategy"),
      cover = "gba-5853",
      developer = "Intelligent Systems",
      publisher = "Nintendo",
      players = "1-4",
      summary =
        "Command the Orange Star army across island campaigns, moving infantry, tanks and " +
          "bombers turn by turn. Each commander has a power that can swing a battle, and the " +
          "war room's maps test everything the campaign taught.",
      sizeBytes = 4L * MiB,
      onDevice = true,
      lastPlayed = 3.hours,
      added = "2025-02-11",
      screenshots = 3,
      manual = true,
      achievements = true,
    )

  /** A game whose download runs, held part of the way. */
  val Burnout =
    FakeRom(
      4498,
      "Burnout 2: Point of Impact",
      ngc,
      2002,
      listOf("Racing"),
      cover = "ngc-4498",
      developer = "Criterion Games",
      publisher = "Acclaim",
      players = "1-2",
      sizeBytes = 120L * MiB,
      extension = "rvz",
      added = "2025-03-02",
    )

  /** A game queued behind [Burnout]. */
  val FireEmblem =
    FakeRom(
      9202,
      "Fire Emblem: Path of Radiance",
      ngc,
      2005,
      listOf("Role-playing", "Strategy"),
      sizeBytes = 1_459_978_240,
      extension = "rvz",
      added = "2025-03-01",
    )

  /** A game whose download failed. */
  val Godzilla =
    FakeRom(
      9203,
      "Godzilla: Destroy All Monsters Melee",
      ngc,
      2002,
      listOf("Fighting"),
      sizeBytes = 1_459_978_240,
      extension = "rvz",
      added = "2025-02-27",
    )

  /** A game that isn't on the device, with box art. */
  val BanjoKazooie =
    FakeRom(
      6238,
      "Banjo-Kazooie",
      n64,
      1998,
      listOf("Platform", "Adventure"),
      cover = "n64-6238",
      developer = "Rare",
      publisher = "Nintendo",
      summary =
        "A bear and the bird in his backpack climb Spiral Mountain to rescue his sister from a " +
          "witch, collecting puzzle pieces and notes through nine worlds.",
      sizeBytes = 16L * MiB,
      lastPlayed = 4.days,
      added = "2024-11-20",
      screenshots = 2,
    )

  /** A game on the device without art, screenshots or a summary. */
  val Ico =
    FakeRom(9101, "Ico", ps2, 2001, listOf("Adventure"), sizeBytes = 650L * MiB, onDevice = true)

  val roms: List<FakeRom> =
    listOf(
      FakeRom(
        5162,
        "Final Fantasy X",
        ps2,
        2001,
        listOf("Role-playing"),
        cover = "ps2-5162",
        developer = "Square",
        publisher = "Square Electronic Arts",
        summary =
          "A star athlete is swept a thousand years into a future ravaged by a monster, and joins " +
            "a young summoner on her pilgrimage to defeat it.",
        sizeBytes = 2_800L * MiB,
        onDevice = true,
        added = "2024-10-05",
      ),
      FakeRom(
        5160,
        "Dragon Quest VIII: Journey of the Cursed King",
        ps2,
        2004,
        listOf("Role-playing"),
        cover = "ps2-5160",
        developer = "Level-5",
        publisher = "Square Enix",
        sizeBytes = 3_900L * MiB,
        onDevice = true,
        lastPlayed = 1.days,
        added = "2024-10-05",
      ),
      Ico,
      FakeRom(9102, "Shadow of the Colossus", ps2, 2005, listOf("Adventure")),
      FakeRom(9103, "Katamari Damacy", ps2, 2004, listOf("Puzzle")),
      FakeRom(9104, "Okami", ps2, 2006, listOf("Adventure"), added = "2025-03-04"),
      FakeRom(
        4490,
        "F-Zero GX",
        ngc,
        2003,
        listOf("Racing"),
        cover = "ngc-4490",
        developer = "Amusement Vision",
        publisher = "Nintendo",
        sizeBytes = 1_459_978_240,
        extension = "rvz",
        onDevice = true,
        lastPlayed = 2.days,
        added = "2024-09-14",
      ),
      Burnout,
      FakeRom(
        4502,
        "Beyond Good & Evil",
        ngc,
        2003,
        listOf("Adventure"),
        cover = "ngc-4502",
        developer = "Ubisoft Montpellier",
        publisher = "Ubisoft",
        summary =
          "A reporter on the planet Hillys uncovers a conspiracy that reaches its own defenders, " +
            "and sets out with her camera to show everyone what she finds.",
        sizeBytes = 1_459_978_240,
        extension = "rvz",
        onDevice = true,
        added = "2024-09-14",
      ),
      FakeRom(
        4504,
        "Animal Crossing",
        ngc,
        2002,
        listOf("Simulator"),
        cover = "ngc-4504",
        sizeBytes = 1_459_978_240,
        extension = "rvz",
        onDevice = true,
        added = "2024-09-14",
      ),
      FakeRom(
        9201,
        "Tales of Symphonia",
        ngc,
        2004,
        listOf("Role-playing"),
        sizeBytes = 1_459_978_240,
        extension = "rvz",
        onDevice = true,
      ),
      FireEmblem,
      Godzilla,
      FakeRom(9204, "Pikmin 2", ngc, 2004, listOf("Strategy"), extension = "rvz"),
      FakeRom(
        9205,
        "The Legend of Zelda: Four Swords Adventures",
        ngc,
        2004,
        listOf("Adventure"),
        extension = "rvz",
      ),
      FakeRom(
        9206,
        "Metroid Prime",
        ngc,
        2002,
        listOf("Shooter", "Adventure"),
        extension = "rvz",
        onDevice = true,
      ),
      FakeRom(9207, "Viewtiful Joe", ngc, 2003, listOf("Platform"), extension = "rvz"),
      FakeRom(9208, "Wave Race: Blue Storm", ngc, 2001, listOf("Racing"), extension = "rvz"),
      FakeRom(9209, "Super Monkey Ball", ngc, 2001, listOf("Party"), extension = "rvz"),
      AdvanceWars,
      FakeRom(9301, "Golden Sun", gba, 2001, listOf("Role-playing"), sizeBytes = 8L * MiB),
      FakeRom(
        9302,
        "Metroid Fusion",
        gba,
        2002,
        listOf("Platform"),
        sizeBytes = 8L * MiB,
        onDevice = true,
      ),
      FakeRom(
        9303,
        "The Legend of Zelda: The Minish Cap",
        gba,
        2004,
        listOf("Adventure"),
        sizeBytes = 16L * MiB,
        added = "2025-03-03",
      ),
      FakeRom(
        4674,
        "Castlevania: Symphony of the Night",
        psx,
        1997,
        listOf("Platform", "Role-playing"),
        cover = "psx-4674",
        developer = "Konami",
        publisher = "Konami",
        sizeBytes = 580L * MiB,
        extension = "chd",
        onDevice = true,
        lastPlayed = 6.days,
        added = "2024-08-30",
      ),
      FakeRom(9401, "Final Fantasy VII", psx, 1997, listOf("Role-playing"), extension = "chd"),
      FakeRom(9402, "Crash Bandicoot", psx, 1996, listOf("Platform"), extension = "chd"),
      BanjoKazooie,
      FakeRom(9501, "Super Mario 64", n64, 1996, listOf("Platform"), sizeBytes = 8L * MiB),
      FakeRom(
        9502,
        "The Legend of Zelda: Ocarina of Time",
        n64,
        1998,
        listOf("Adventure"),
        sizeBytes = 32L * MiB,
      ),
      FakeRom(
        4837,
        "Jet Grind Radio",
        dc,
        2000,
        listOf("Sport"),
        cover = "dc-4837",
        developer = "Smilebit",
        publisher = "Sega",
        sizeBytes = 1_100L * MiB,
        extension = "chd",
        lastPlayed = 12.days,
        added = "2024-07-21",
      ),
      FakeRom(9601, "Crazy Taxi", dc, 2000, listOf("Racing"), extension = "chd"),
      FakeRom(9602, "Shenmue", dc, 2000, listOf("Adventure"), extension = "chd"),
      FakeRom(
        5387,
        "Chrono Trigger",
        nds,
        2008,
        listOf("Role-playing"),
        cover = "nds-5387",
        developer = "Square Enix",
        publisher = "Square Enix",
        sizeBytes = 64L * MiB,
        onDevice = true,
        lastPlayed = 20.days,
        added = "2024-07-02",
      ),
      FakeRom(9701, "Mario Kart DS", nds, 2005, listOf("Racing"), sizeBytes = 32L * MiB),
      FakeRom(
        7128,
        "Final Fantasy V",
        sfam,
        1992,
        listOf("Role-playing"),
        cover = "sfam-7128",
        developer = "Square",
        publisher = "Square",
        sizeBytes = 2L * MiB,
        extension = "sfc",
        lastPlayed = 31.days,
        added = "2024-06-11",
        regions = listOf("Japan"),
      ),
      FakeRom(
        9801,
        "Super Mario World",
        sfam,
        1990,
        listOf("Platform"),
        sizeBytes = 512L * 1024,
        extension = "sfc",
        regions = listOf("Japan"),
      ),
    )

  val collections =
    listOf(
      FakeCollection(1, "Favourites", listOf(5853, 5162, 4490, 4674, 5387), favorite = true),
      FakeCollection(2, "Couch co-op", listOf(4498, 9209, 9701, 9601, 4504)),
      FakeCollection(3, "Backlog", listOf(9102, 9104, 9401, 9502, 9202)),
    )

  /** The game on the device that matches nothing on the server, in [ngc]'s folder. */
  const val LocalGameFile = "ROMs/ngc/Ikaruga (Japan).iso"

  /**
   * The saves of [AdvanceWars] on the server, from two apps: the built-in player's, the newest from
   * the Steam Deck, then older ones from this device, the Steam Deck and a device RomM no longer
   * names, as after a reinstall, and Pizza Boy GBA Pro's one, from the Steam Deck.
   */
  fun savesJson(romId: Long): String {
    if (romId != AdvanceWars.id.toLong()) return "[]"
    val now = Clock.System.now()
    fun save(id: Int, emulator: String, device: String?, at: Instant): String {
      val name = DeviceNames[device]
      val syncs = if (name == null) "" else """{"device_id": "$device", "device_name": "$name"}"""
      return """{"id": $id, "rom_id": $romId, "file_name": "Advance Wars (USA).srm",
      "file_size_bytes": 65536, "emulator": "$emulator", "slot": "autosave",
      "download_path": "/api/saves/$id/content", "origin_device_id": ${device?.let { "\"$it\"" }},
      "device_syncs": [$syncs], "created_at": "$at", "updated_at": "$at"}"""
    }
    val builtIn =
      listOf(save(30, BuiltInMgba, "deck", now - 2.hours)) +
        (1..7).map { n ->
          val device = listOf("thor", "deck", "gone")[n % 3]
          save(n, BuiltInMgba, device, now - n.days - (n * 3).hours)
        }
    val pizzaBoy = save(20, "pizza_boy_gba_pro", "deck", now - 1.days)
    return (builtIn + pizzaBoy).joinToString(", ", "[", "]")
  }

  /** RomM's tag for the built-in player's saves under mGBA, which plays [AdvanceWars]. */
  const val BuiltInMgba = "builtin-mgba_libretro"

  /** The devices RomM names, by id. This device is "thor", as the app signs in. */
  private val DeviceNames = mapOf("deck" to "Steam Deck", "thor" to "AYN Thor")

  /** What RomM answers an upload of a save with. */
  const val UploadedSaveJson =
    """{"id": 99, "rom_id": 5853, "file_name": "Advance Wars (USA).srm",
    "file_size_bytes": 65536, "emulator": "$BuiltInMgba", "slot": null,
    "download_path": "/api/saves/99/content", "origin_device_id": "thor", "device_syncs": [],
    "created_at": "2025-01-01T00:00:00Z", "updated_at": "2025-01-01T00:00:00Z"}"""

  /** The signed-in user, with their RetroAchievements progress in [AdvanceWars]. */
  val userJson =
    """{"id": 1, "username": "player", "ra_username": "player", "oauth_scopes": ["roms.read",
    "roms.write", "tasks.run"], "ra_progression": {"results": [{"rom_ra_id": $RaGameId,
    "max_possible": ${AdvanceWarsAchievements.size}, "num_awarded": 3, "num_awarded_hardcore": 0,
    "earned_achievements": [{"id": "1"}, {"id": "2"}, {"id": "3"}]}]}}"""
}

internal const val MiB = 1024L * 1024

/** RetroAchievements' id for [FakeLibrary.AdvanceWars]. */
internal const val RaGameId = 9

/** The achievements of [FakeLibrary.AdvanceWars]: title, description and points. */
internal val AdvanceWarsAchievements =
  listOf(
    Triple("Field Training", "Finish the training missions", 5),
    Triple("Andy's Time", "Win your first battle as Andy", 5),
    Triple("Max Rebels", "Clear Max's campaign mission", 10),
    Triple("Air Ace", "Win a battle with only air units", 25),
    Triple("Sturm's Fall", "Finish the campaign", 50),
    Triple("S Rank", "Earn an S rank on every campaign map", 100),
  )

internal data class FakePlatform(val id: Int, val slug: String, val name: String)

internal data class FakeCollection(
  val id: Int,
  val name: String,
  val roms: List<Int>,
  val favorite: Boolean = false,
)

/**
 * A game of the fake server: its file is [title] with [extension], [sizeBytes] large, and its
 * [cover] is a catalog resource. [lastPlayed] is how long ago it was played.
 */
internal data class FakeRom(
  val id: Int,
  val title: String,
  val platform: FakePlatform,
  val year: Int,
  val genres: List<String>,
  val cover: String? = null,
  val developer: String? = null,
  val publisher: String? = null,
  val players: String? = "1",
  val summary: String? = null,
  val sizeBytes: Long = 700L * MiB,
  val extension: String = platform.slug,
  val onDevice: Boolean = false,
  val lastPlayed: kotlin.time.Duration? = null,
  val added: String = "2024-05-01",
  val regions: List<String> = listOf("USA"),
  val screenshots: Int = 0,
  val manual: Boolean = false,
  val achievements: Boolean = false,
) {
  val stem = "$title (${regions.first()})".replace(":", " -")
  val fileName = "$stem.$extension"

  /** The id of its one file. */
  val fileId = id * 10 + 1

  /** Its file's path on a storage volume. */
  val path = "ROMs/${platform.slug}/$fileName"

  fun json(now: Instant = Clock.System.now()): String {
    val releaseMillis = Instant.parse("$year-06-01T00:00:00Z").toEpochMilliseconds()
    val metadata =
      """{"genres": ${strings(genres)}, "developers": ${strings(listOfNotNull(developer))},
      "publishers": ${strings(listOfNotNull(publisher))},
      "companies": ${strings(listOfNotNull(developer, publisher))},
      "player_count": ${players?.let(::quote) ?: "null"},
      "first_release_date": $releaseMillis}"""
    val user = lastPlayed?.let { """, "rom_user": {"last_played": "${now - it}"}""" }.orEmpty()
    val coverPath = cover?.let { quote("/$CoversPath/$it.jpg") } ?: "\"\""
    val shots = (1..screenshots).map { quote("/$ScreenshotsPath/${id}-$it.png") }
    val manualPath =
      if (manual) """, "has_manual": true, "path_manual": "roms/$id/manual/$id.pdf"""" else ""
    val ra =
      if (achievements) {
        val items = AdvanceWarsAchievements.mapIndexed { index, (title, description, points) ->
          """{"ra_id": ${index + 1}, "title": ${quote(title)},
            "description": ${quote(description)}, "points": $points,
            "display_order": $index}"""
        }
        """, "ra_id": $RaGameId, "merged_ra_metadata": {"achievements": [${items.joinToString()}]}"""
      } else ""
    return """{"id": $id, "platform_id": ${platform.id}, "platform_slug": "${platform.slug}",
    "platform_fs_slug": "${platform.slug}", "platform_display_name": ${quote(platform.name)},
    "name": ${quote(title)}, "fs_name": ${quote(fileName)}, "fs_name_no_tags": ${quote(title)},
    "fs_name_no_ext": ${quote(stem)}, "fs_extension": "$extension", "fs_size_bytes": $sizeBytes,
    "summary": ${summary?.let(::quote) ?: "null"}, "metadatum": $metadata,
    "path_cover_small": $coverPath, "path_cover_large": $coverPath, "url_cover": "",
    "merged_screenshots": [${shots.joinToString()}], "regions": ${strings(regions)},
    "files": [{"id": $fileId, "file_name": ${quote(fileName)},
    "file_path": ${quote("roms/${platform.slug}")}, "file_size_bytes": $sizeBytes}],
    "created_at": "${added}T00:00:00+00:00", "updated_at": "${added}T00:00:00+00:00"
    $user$manualPath$ra}"""
  }
}

internal fun FakePlatform.json(roms: Int) =
  """{"id": $id, "slug": "$slug", "fs_slug": "$slug", "name": ${quote(name)},
  "display_name": ${quote(name)}, "rom_count": $roms,
  "created_at": "2024-01-01T00:00:00+00:00", "updated_at": "2024-01-01T00:00:00+00:00"}"""

internal fun FakeCollection.json() =
  """{"id": $id, "name": ${quote(name)}, "rom_ids": $roms, "rom_count": ${roms.size},
  "is_favorite": $favorite, "user_id": 1, "owner_username": "player",
  "created_at": "2024-01-01T00:00:00+00:00", "updated_at": "2024-01-01T00:00:00+00:00"}"""

/** Where the fake server keeps covers, screenshots and its platforms' pictures, below its root. */
internal const val CoversPath = "assets/covers"
internal const val ScreenshotsPath = "assets/screenshots"
internal const val PlatformsPath = "assets/platforms"

/** The URL prefix of the fake server's assets. */
internal val AssetsUrl = "$TestServer/assets/"

private fun strings(values: List<String>) =
  values.joinToString(prefix = "[", postfix = "]") {
    quote(it)
  }

internal fun quote(text: String): String = buildString {
  append('"')
  for (c in text) {
    when (c) {
      '"' -> append("\\\"")
      '\\' -> append("\\\\")
      '\n' -> append("\\n")
      else -> append(c)
    }
  }
  append('"')
}
