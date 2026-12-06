package com.nexus.controller.themes

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable

@Serializable
enum class NexusThemeId {
    NEXUS_CYAN,
    CRIMSON_RED,
    PURPLE_NEON,
    EMERALD_GREEN,
    ARCTIC_BLUE,
    PURE_BLACK,
    PREMIUM_WHITE,
    CUSTOM
}

data class NexusPalette(
    val id: NexusThemeId,
    val name: String,
    val background: Color,
    val surface: Color,
    val glassSurface: Color,
    val accent: Color,
    val secondaryAccent: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val isLight: Boolean = false
)

object NexusThemes {
    fun getPalette(id: NexusThemeId, customAccentArgb: Long = 0xFF00E5FF): NexusPalette = when (id) {
        NexusThemeId.NEXUS_CYAN -> NexusPalette(
            id, "NEXUS Cyan", Color(0xFF0B0F17), Color(0xFF121926), Color(0xCC182235),
            Color(0xFF00E5FF), Color(0xFF7CEBFF), Color(0xFF263650), Color(0xFFF0F6FC), Color(0xFF8EA0B8)
        )
        NexusThemeId.CRIMSON_RED -> NexusPalette(
            id, "Crimson Red", Color(0xFF120A0D), Color(0xFF1E1116), Color(0xCC2A161E),
            Color(0xFFFF2E54), Color(0xFFFF7A93), Color(0xFF4A212C), Color(0xFFFFF0F3), Color(0xFFB88E99)
        )
        NexusThemeId.PURPLE_NEON -> NexusPalette(
            id, "Purple Neon", Color(0xFF0E0B1A), Color(0xFF19132E), Color(0xCC231A40),
            Color(0xFFB366FF), Color(0xFFE0B3FF), Color(0xFF3E2D6B), Color(0xFFF5F0FF), Color(0xFFA799C4)
        )
        NexusThemeId.EMERALD_GREEN -> NexusPalette(
            id, "Emerald Green", Color(0xFF081410), Color(0xFF10241D), Color(0xCC163329),
            Color(0xFF00E676), Color(0xFF69F0AE), Color(0xFF1E4D3B), Color(0xFFE8FFF4), Color(0xFF8AB8A4)
        )
        NexusThemeId.ARCTIC_BLUE -> NexusPalette(
            id, "Arctic Blue", Color(0xFF09131F), Color(0xFF112236), Color(0xCC18314D),
            Color(0xFF40C4FF), Color(0xFFB3E5FC), Color(0xFF284B70), Color(0xFFF0F9FF), Color(0xFF93B3CE)
        )
        NexusThemeId.PURE_BLACK -> NexusPalette(
            id, "Pure Black (AMOLED)", Color(0xFF000000), Color(0xFF0A0A0A), Color(0xCC141414),
            Color(0xFF00E5FF), Color(0xFFFFFFFF), Color(0xFF242424), Color(0xFFFFFFFF), Color(0xFF888888)
        )
        NexusThemeId.PREMIUM_WHITE -> NexusPalette(
            id, "Premium White", Color(0xFFF4F7FB), Color(0xFFFFFFFF), Color(0xE6FFFFFF),
            Color(0xFF0077CC), Color(0xFF00A8E8), Color(0xFFD0DCE8), Color(0xFF0E1726), Color(0xFF5A6B82),
            isLight = true
        )
        NexusThemeId.CUSTOM -> {
            val accent = Color(customAccentArgb)
            NexusPalette(
                id, "Custom Theme", Color(0xFF0C1018), Color(0xFF151C2B), Color(0xCC1C263B),
                accent, accent.copy(alpha = 0.7f), accent.copy(alpha = 0.35f), Color(0xFFF2F6FC), Color(0xFF91A3BC)
            )
        }
    }
}
