package dev.sargunv.handheld.data.achievements

import dev.sargunv.handheld.data.Fixtures
import dev.sargunv.handheld.data.romm.MockServer
import dev.sargunv.handheld.data.romm.apiPath
import dev.sargunv.handheld.data.romm.json
import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class RommAchievementsTest {
  /** The user as RomM sends it once they've linked RetroAchievements and RomM has fetched it. */
  private val linked =
    Fixtures.me.replace(
      "\"current_device_id\": null,",
      """
      "current_device_id": null, "ra_username": "Player",
      "ra_progression": {"total": 2, "results": [
        {"rom_ra_id": 504, "max_possible": 40, "num_awarded": 2, "num_awarded_hardcore": 1,
         "most_recent_awarded_date": "2025-01-01 00:00:00", "earned_achievements": [
           {"id": "1", "date": "2025-01-01 00:00:00", "date_hardcore": "2025-01-01 00:00:00"},
           {"id": "3", "date": "2025-01-01 00:00:00", "date_hardcore": null}
         ]},
        {"rom_ra_id": 7, "max_possible": 10, "num_awarded": 10, "num_awarded_hardcore": 10,
         "most_recent_awarded_date": null, "earned_achievements": []}
      ]},
      """,
    )

  /** The user as RomM sends it when they haven't linked RetroAchievements. */
  private val unlinked =
    Fixtures.me.replace(
      "\"current_device_id\": null,",
      "\"current_device_id\": null, \"ra_username\": \"\", \"ra_progression\": {},",
    )

  private fun rom(id: Long, raId: Long?, achievements: Int) =
    Fixtures.rom(id)
      .replace(
        "\"igdb_id\": null,",
        """"igdb_id": null, "ra_id": ${raId ?: "null"},
        "merged_ra_metadata": {"first_release_date": null, "genres": [], "companies": [],
          "achievements": [${(1..achievements).joinToString { """{"ra_id": $it, "title": "A$it",
          "points": 5, "badge_path": "/b/$it.png", "badge_path_lock": "/b/${it}_lock.png",
          "display_order": ${achievements - it}}""" }}]},""",
      )

  private fun server(user: String, rom: String) = MockServer { request ->
    when (request.apiPath) {
      "users/me" -> json(user)
      "roms/5" -> json(rom)
      else -> error("unexpected ${request.apiPath}")
    }
  }

  @Test
  fun readsTheSetWithTheProgressRommSynced() = runTest {
    val server = server(linked, rom(5, raId = 504, achievements = 3))
    val achievements = server.client.achievements(5)!!
    // In the set's order, each with the badge for whether it's unlocked.
    assertEquals(listOf("A3", "A2", "A1"), achievements.items.map { it.title })
    assertEquals(
      RommAchievement(1, "A1", null, 5, "https://romm.test/b/1.png", true, true),
      achievements.items.last(),
    )
    assertEquals("https://romm.test/b/2_lock.png", achievements.items[1].badgeUrl)
    assertEquals(2, achievements.unlocked)
    assertEquals(1, achievements.unlockedHardcore)
    assertTrue(server.requests.all { it.method == HttpMethod.Get })
  }

  @Test
  fun aGameNotYetPlayedHasNoneEarned() = runTest {
    val achievements = server(linked, rom(5, raId = 99, achievements = 25)).client.achievements(5)
    assertEquals(25, achievements?.total)
    assertEquals(0, achievements?.unlocked)
  }

  @Test
  fun withoutALinkedAccountNothingIsUnlocked() = runTest {
    val achievements = server(unlinked, rom(5, raId = 504, achievements = 3)).client.achievements(5)
    assertEquals(false, achievements?.linked)
    assertEquals(0, achievements?.unlocked)
  }

  @Test
  fun nothingForAGameWithoutASet() = runTest {
    assertNull(server(linked, rom(5, raId = null, achievements = 0)).client.achievements(5))
    assertNull(server(linked, rom(5, raId = 99, achievements = 0)).client.achievements(5))
  }
}
