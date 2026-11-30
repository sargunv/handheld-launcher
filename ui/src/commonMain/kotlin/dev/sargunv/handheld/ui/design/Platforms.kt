package dev.sargunv.handheld.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import dev.sargunv.handheld.domain.platform.PlatformSlug

/**
 * How a platform looks: its hardware's [tone], the shape of its game boxes, a short name for the
 * band of a cover made for one of its games, and its screen's shape, width over height.
 */
@Immutable
data class PlatformLook(
  val tone: Color,
  val boxAspect: Float,
  val shortName: String? = null,
  val screenAspect: Float = 4f / 3f,
) {
  companion object {
    /** For a platform without a look of its own, and for pages of no platform. */
    val Neutral = PlatformLook(Color(0xFF7A756C), 0.75f)

    /** The look of [platform], or [Neutral]. */
    fun of(platform: PlatformSlug?): PlatformLook = platform?.let { Looks[it.value] } ?: Neutral
  }
}

// Tones are the hardware's colors; box aspects are width over height of the usual retail box or
// case, and screen aspects of the picture a game draws, where that isn't 4:3.
private val Looks: Map<String, PlatformLook> =
  mapOf(
    "nes" to PlatformLook(Color(0xFF8B8984), 0.72f, "NES"),
    "famicom" to PlatformLook(Color(0xFFA8343A), 1.36f, "Famicom"),
    "fds" to PlatformLook(Color(0xFFC9A93A), 0.75f, "Disk System"),
    "snes" to PlatformLook(Color(0xFF8C86AD), 1.38f, "Super NES"),
    "sfam" to PlatformLook(Color(0xFF8C86AD), 0.73f, "Super Famicom"),
    "n64" to PlatformLook(Color(0xFF3C3C46), 1.38f, "Nintendo 64"),
    "64dd" to PlatformLook(Color(0xFF3C3C46), 0.75f, "64DD"),
    "gb" to PlatformLook(Color(0xFFA3A091), 0.98f, "Game Boy", 10f / 9f),
    "gbc" to PlatformLook(Color(0xFF6B4A9A), 0.98f, "Game Boy Color", 10f / 9f),
    "gba" to PlatformLook(Color(0xFF5A44A8), 0.98f, "Game Boy Advance", 3f / 2f),
    "nds" to PlatformLook(Color(0xFF9AA0A8), 0.88f, "Nintendo DS"),
    "3ds" to PlatformLook(Color(0xFF3A5F8A), 0.86f, "Nintendo 3DS", 5f / 3f),
    "new-nintendo-3ds" to PlatformLook(Color(0xFF3A5F8A), 0.86f, "New 3DS", 5f / 3f),
    "ngc" to PlatformLook(Color(0xFF5B4FB0), 0.71f, "GameCube"),
    "wii" to PlatformLook(Color(0xFFB9BEC4), 0.71f, "Wii"),
    "wiiu" to PlatformLook(Color(0xFF4A6F8F), 0.71f, "Wii U", 16f / 9f),
    "switch" to PlatformLook(Color(0xFFC7463B), 0.62f, "Switch", 16f / 9f),
    "psx" to PlatformLook(Color(0xFF9A958C), 1.13f, "PlayStation"),
    "ps2" to PlatformLook(Color(0xFF2B3A78), 0.71f, "PlayStation 2"),
    "ps3" to PlatformLook(Color(0xFF2A2A30), 0.81f, "PlayStation 3", 16f / 9f),
    "psp" to PlatformLook(Color(0xFF3A3A40), 0.57f, "PSP", 30f / 17f),
    "psvita" to PlatformLook(Color(0xFF33363D), 0.75f, "PS Vita", 30f / 17f),
    "genesis" to PlatformLook(Color(0xFF2E2E33), 0.71f, "Genesis"),
    "sms" to PlatformLook(Color(0xFF8A2B2B), 0.71f, "Master System"),
    "gamegear" to PlatformLook(Color(0xFF34343A), 0.73f, "Game Gear", 10f / 9f),
    "segacd" to PlatformLook(Color(0xFF34343C), 1.0f, "Sega CD"),
    "sega32" to PlatformLook(Color(0xFF3A3A40), 0.71f, "32X"),
    "saturn" to PlatformLook(Color(0xFF4A4A52), 1.13f, "Saturn"),
    "dc" to PlatformLook(Color(0xFFE07A2E), 1.0f, "Dreamcast"),
    "tg16" to PlatformLook(Color(0xFF4A4A52), 0.73f, "TurboGrafx-16"),
    "turbografx-cd" to PlatformLook(Color(0xFF4A4A52), 1.13f, "TurboGrafx-CD"),
    "pokemon-mini" to PlatformLook(Color(0xFFC9B23E), 0.9f, "Pokémon mini", 3f / 2f),
    "xbox" to PlatformLook(Color(0xFF4C7A34), 0.71f, "Xbox"),
    "arcade" to PlatformLook(Color(0xFF9E3A30), 0.75f, "Arcade"),
  )
