package dev.sargunv.handheld.data.achievements

import dev.sargunv.handheld.data.romm.RommClient

/**
 * A game's RetroAchievements set as RomM keeps it, with the signed-in user's progress in it as RomM
 * syncs it from RetroAchievements. RomM fetches the progress when the user refreshes it there, so
 * it may be behind what the user has earned since.
 *
 * @param linked whether the user linked a RetroAchievements account in RomM. Without one, nothing
 *   is known to be unlocked.
 */
data class RommAchievements(val items: List<RommAchievement>, val linked: Boolean) {
  /** The achievements earned, in either mode. */
  val unlocked: Int
    get() = items.count { it.unlocked }

  /** The achievements earned in hardcore. */
  val unlockedHardcore: Int
    get() = items.count { it.unlockedHardcore }

  /** The achievements the game has. */
  val total: Int
    get() = items.size
}

/**
 * One achievement of a game's set.
 *
 * @param badgeUrl the absolute URL of the badge RomM keeps, its locked look while it's locked, or
 *   null when RomM keeps none.
 */
data class RommAchievement(
  val id: Long,
  val title: String,
  val description: String?,
  val points: Int,
  val badgeUrl: String?,
  val unlocked: Boolean,
  val unlockedHardcore: Boolean,
)

/**
 * The achievements of ROM [romId], in their set's order, with the signed-in user's progress, read
 * from RomM, or null when RomM knows no achievements for the game. It only reads: RomM keeps the
 * progress, and the app never changes it.
 */
suspend fun RommClient.achievements(romId: Long): RommAchievements? {
  val rom = rom(romId)
  val raId = rom.raId ?: return null
  val set = rom.raMetadata?.achievements.orEmpty().filter { it.raId != null }
  if (set.isEmpty()) return null
  val user = me()
  val linked = !user.raUsername.isNullOrBlank()
  val earned =
    if (!linked) emptyList()
    else user.raProgression?.results?.find { it.romRaId == raId }?.earned.orEmpty()
  val unlocked = earned.mapNotNullTo(mutableSetOf()) { it.id?.toLongOrNull() }
  val hardcore =
    earned
      .filter { !it.dateHardcore.isNullOrBlank() }
      .mapNotNullTo(mutableSetOf()) {
        it.id?.toLongOrNull()
      }
  val items =
    set
      .sortedBy { it.displayOrder ?: Int.MAX_VALUE }
      .map {
        val id = it.raId!!
        val isUnlocked = id in unlocked
        val badge = if (isUnlocked) it.badgePath else it.badgePathLock ?: it.badgePath
        RommAchievement(
          id = id,
          title = it.title?.ifBlank { null } ?: "Achievement $id",
          description = it.description?.ifBlank { null },
          points = it.points ?: 0,
          badgeUrl = badge?.ifBlank { null }?.let(::resolve),
          unlocked = isUnlocked,
          unlockedHardcore = id in hardcore,
        )
      }
  return RommAchievements(items, linked)
}
