package com.agent.ai.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The colours the activity display needs, beyond the six slots every screen already uses.
 *
 * Text tokens ([text], [textMuted], [textFaint], [detailLabel], [detailValue]) stay at 4.5
 * to 1 or better on [background] and [surface]; icon tokens stay at 3 to 1 or better.
 * [ThemeTokens] checks that in `ThemeTokensTest`.
 */
@Immutable
data class DisplayTokens(
    val background: Color,
    val surface: Color,
    val userBubble: Color,
    val text: Color,
    val textMuted: Color,
    val textFaint: Color,
    val detailLabel: Color,
    val detailValue: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val stopButton: Color,
    val iconThinking: Color,
    val iconBrowser: Color,
    val iconRead: Color,
    val iconEdit: Color,
    val iconCommand: Color,
    val shimmerLow: Color,
    val shimmerHigh: Color,
    val spinnerTrack: Color,
    val spinnerHead: Color,
    val codeChipBackground: Color,
    val codeChipBorder: Color,
    val scrollButtonBackground: Color,
    val scrollButtonBorder: Color,
    /** `inter` or `system`. Themes without it use Inter. */
    val fontFamily: String = FONT_INTER,
    /** 0 to 1. Panels are drawn at this opacity over the background. */
    val surfaceOpacity: Float = 1f,
    /** Blur radius in dp, 0 for none. Only used where the platform supports it. */
    val surfaceBlur: Float = 0f,
    /** A light edge along the top of panels, for the glass look. */
    val surfaceBorderHighlight: Color? = null,
    /** Two or more stops for the screen backdrop. Empty keeps the palette gradient. */
    val backgroundGradient: List<Color> = emptyList(),
    /** A soft light behind the main button. */
    val accentGlow: Color? = null,
    val accentGlowRadius: Float = 16f,
    val accentGlowOpacity: Float = 0.35f,
    /** A very slow movement of the background glows. */
    val backgroundDrift: Boolean = false,
) {
    companion object {
        const val FONT_INTER = "inter"
        const val FONT_SYSTEM = "system"
    }
}

/**
 * Every built-in theme has a full token set: the two themes that ship their own values
 * (Graphite and NOON) use them exactly, and the rest are derived from their palettes and
 * lightened or darkened until the contrast test passes.
 */
object ThemeTokens {

    /** The colour tokens an imported theme must carry. */
    val colorNames: List<String> = listOf(
        "background", "surface", "userBubble", "text", "textMuted", "textFaint",
        "detailLabel", "detailValue", "line", "accent", "onAccent", "stopButton",
        "iconThinking", "iconBrowser", "iconRead", "iconEdit", "iconCommand",
        "shimmerLow", "shimmerHigh", "spinnerTrack", "spinnerHead",
        "codeChipBackground", "codeChipBorder", "scrollButtonBackground", "scrollButtonBorder",
    )

    /** The effect tokens a theme may also define. */
    val effectNames: List<String> = listOf(
        "fontFamily", "surfaceOpacity", "surfaceBlur", "surfaceBorderHighlight",
        "backgroundGradient", "accentGlow", "accentGlowRadius", "accentGlowOpacity",
        "backgroundDrift",
    )

    /** The display's own colours, so it can be compared with the reference one to one. */
    val Graphite = DisplayTokens(
        background = Color(0xFF0E0E10),
        surface = Color(0xFF151517),
        userBubble = Color(0xFF1D1D20),
        text = Color(0xFFF2F2F3),
        textMuted = Color(0xFF8E8E93),
        textFaint = Color(0xFF9A9AA0),
        detailLabel = Color(0xFF9A9AA0),
        detailValue = Color(0xFFB0B0B6),
        line = Color(0xFF2C2C30),
        accent = Color(0xFF6BB34F),
        onAccent = Color(0xFF12301A),
        stopButton = Color(0xFF3A3A3F),
        iconThinking = Color(0xFF5AA9F0),
        iconBrowser = Color(0xFF5AA9F0),
        iconRead = Color(0xFF4FC38A),
        iconEdit = Color(0xFF4FC38A),
        iconCommand = Color(0xFFD28C4C),
        shimmerLow = Color(0xFF6C6C71),
        shimmerHigh = Color(0xFFD6D6DA),
        spinnerTrack = Color(0xFF3A3A3E),
        spinnerHead = Color(0xFF5AA9F0),
        codeChipBackground = Color(0xFF232326),
        codeChipBorder = Color(0xFF38383C),
        scrollButtonBackground = Color(0xFF1B1B1E),
        scrollButtonBorder = Color(0xFF3B3B40),
    )

    /** NOON, from its design file: amber, violet and teal glass over dark purple. */
    val Noon = DisplayTokens(
        background = Color(0xFF1B1230),
        surface = Color(0xFF221533),
        userBubble = Color(0xFF2E1F47),
        text = Color(0xFFF5F0FF),
        textMuted = Color(0xFFB9ABD6),
        textFaint = Color(0xFF9C8EC0),
        detailLabel = Color(0xFFA99BCB),
        detailValue = Color(0xFFC4B6E2),
        line = Color(0xFF45346A),
        accent = Color(0xFFFFB23E),
        onAccent = Color(0xFF1B1230),
        stopButton = Color(0xFF3A2B57),
        iconThinking = Color(0xFFB892FF),
        iconBrowser = Color(0xFFD3BDFF),
        iconRead = Color(0xFF5EEAD4),
        iconEdit = Color(0xFF5EEAD4),
        iconCommand = Color(0xFFFFB23E),
        shimmerLow = Color(0xFF8E7FB5),
        shimmerHigh = Color(0xFFF5F0FF),
        spinnerTrack = Color(0xFF3A2B57),
        spinnerHead = Color(0xFF5EEAD4),
        codeChipBackground = Color(0xFF2A1C42),
        codeChipBorder = Color(0xFF45346A),
        scrollButtonBackground = Color(0xFF2A1C42),
        scrollButtonBorder = Color(0xFF45346A),
        fontFamily = DisplayTokens.FONT_SYSTEM,
        surfaceOpacity = 0.66f,
        surfaceBlur = 0f,
        surfaceBorderHighlight = Color(0x2EFFFFFF),
        backgroundGradient = listOf(Color(0xFF1B1230), Color(0xFF221533)),
        accentGlow = Color(0xFFFFB23E),
        accentGlowRadius = 16f,
        accentGlowOpacity = 0.35f,
        backgroundDrift = true,
    )

    private val explicit: Map<String, DisplayTokens> = mapOf(
        "graphite" to Graphite,
        "noon" to Noon,
    )

    /** The tokens for a palette: its own values where it has them, derived otherwise. */
    fun forPalette(palette: AgentPalette): DisplayTokens =
        (explicit[palette.id] ?: derive(palette)).copy(
            background = palette.c0,
            surface = explicit[palette.id]?.surface ?: palette.c2,
            userBubble = explicit[palette.id]?.userBubble ?: palette.c2,
            line = explicit[palette.id]?.line ?: palette.c3,
        )

    /**
     * Builds a complete, contrast-safe set from the six slot palette.
     *
     * Muted text is pushed toward the primary text until it reads at 4.5 to 1 on both the
     * background and the surface; icons are pushed the same way until 3 to 1.
     */
    fun derive(palette: AgentPalette, light: Boolean = palette.isLight): DisplayTokens {
        val dark = !light
        val bg = palette.c0
        val surface = palette.c2
        val backs = listOf(bg, surface)
        val text = ensureContrast(palette.c5, backs, 4.5f, dark)
        val tint = if (dark) Color.White else Color.Black
        val muted = ensureContrast(palette.c4, backs, 4.5f, dark)
        val faint = ensureContrast(mix(palette.c4, tint, 0.06f), backs, 4.5f, dark)
        val detailLabel = ensureContrast(mix(palette.c4, tint, 0.14f), backs, 4.5f, dark)
        val detailValue = ensureContrast(mix(palette.c4, tint, 0.24f), backs, 4.5f, dark)
        val accent = palette.accent
        val blue = ensureContrast(if (dark) Color(0xFF6FB3F2) else Color(0xFF1F5FA8), backs, 3f, dark)
        val green = ensureContrast(if (dark) Color(0xFF4FC38A) else Color(0xFF1C7A4A), backs, 3f, dark)
        val orange = ensureContrast(if (dark) Color(0xFFD28C4C) else Color(0xFF8A4B12), backs, 3f, dark)
        return DisplayTokens(
            background = bg,
            surface = surface,
            userBubble = palette.c2,
            text = text,
            textMuted = muted,
            textFaint = faint,
            detailLabel = detailLabel,
            detailValue = detailValue,
            line = palette.c3,
            accent = accent,
            onAccent = bestInk(accent, palette.c0),
            stopButton = ensureContrast(mix(palette.c2, palette.c0, 0.4f), backs, 3f, dark),
            iconThinking = blue,
            iconBrowser = blue,
            iconRead = green,
            iconEdit = green,
            iconCommand = orange,
            shimmerLow = ensureContrast(mix(muted, bg, 0.45f), backs, 3f, dark),
            shimmerHigh = ensureContrast(mix(muted, tint, 0.65f), backs, 3f, dark),
            spinnerTrack = ensureContrast(mix(palette.c2, palette.c3, 0.6f), backs, 3f, dark),
            spinnerHead = blue,
            codeChipBackground = mix(palette.c0, palette.c2, 0.55f),
            codeChipBorder = palette.c3,
            scrollButtonBackground = palette.c2,
            scrollButtonBorder = palette.c3,
        )
    }

    /** The readable ink for a filled accent button. */
    fun bestInk(accent: Color, fallback: Color): Color {
        val candidates = listOf(fallback, Color.Black, Color.White)
        return candidates.maxBy { contrastRatio(it, accent) }
    }

    /** Mixes [color] toward white (dark themes) or black (light themes) until it passes. */
    fun ensureContrast(color: Color, backgrounds: List<Color>, ratio: Float, dark: Boolean): Color {
        if (backgrounds.all { contrastRatio(color, it) >= ratio }) return color
        val target = if (dark) Color.White else Color.Black
        var result = color
        repeat(24) {
            if (backgrounds.all { contrastRatio(result, it) >= ratio }) return result
            result = mix(result, target, 0.06f)
        }
        return result
    }
}
