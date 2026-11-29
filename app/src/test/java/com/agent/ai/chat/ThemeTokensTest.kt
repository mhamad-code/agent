package com.agent.ai.chat

import androidx.compose.ui.graphics.Color
import com.agent.ai.ui.theme.DisplayTokens
import com.agent.ai.ui.theme.Palettes
import com.agent.ai.ui.theme.ThemeJson
import com.agent.ai.ui.theme.ThemeTokens
import com.agent.ai.ui.theme.contrastRatio
import com.agent.ai.ui.theme.mix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every built-in theme must carry a complete token set, and the text tokens must read at
 * 4.5 to 1 and the icons at 3 to 1 on both the background and the surface.
 */
class ThemeTokensTest {

    @Test
    fun `every built-in theme has the full colour set`() {
        val names = ThemeTokens.colorNames
        assertEquals(25, names.size)
        Palettes.all.forEach { palette ->
            val tokens = ThemeTokens.forPalette(palette)
            assertTrue("${palette.id} has a surface", tokens.surface != Color.Unspecified)
            assertTrue("${palette.id} has an accent", tokens.accent != Color.Unspecified)
        }
    }

    @Test
    fun `text tokens pass 4 point 5 to 1 on every built-in theme`() {
        Palettes.all.forEach { palette ->
            val tokens = ThemeTokens.forPalette(palette)
            val backs = listOf("background" to tokens.background, "surface" to tokens.surface)
            val texts = mapOf(
                "text" to tokens.text,
                "textMuted" to tokens.textMuted,
                "textFaint" to tokens.textFaint,
                "detailLabel" to tokens.detailLabel,
                "detailValue" to tokens.detailValue,
            )
            texts.forEach { (name, color) ->
                backs.forEach { (where, back) ->
                    val ratio = contrastRatio(color, back)
                    assertTrue(
                        "${palette.id}: $name on $where is $ratio, wanted 4.5",
                        ratio >= 4.5f,
                    )
                }
            }
        }
    }

    @Test
    fun `icon tokens pass 3 to 1 on every built-in theme`() {
        Palettes.all.forEach { palette ->
            val tokens = ThemeTokens.forPalette(palette)
            val backs = listOf(tokens.background, tokens.surface)
            val icons = mapOf(
                "iconThinking" to tokens.iconThinking,
                "iconBrowser" to tokens.iconBrowser,
                "iconRead" to tokens.iconRead,
                "iconEdit" to tokens.iconEdit,
                "iconCommand" to tokens.iconCommand,
            )
            icons.forEach { (name, color) ->
                backs.forEach { back ->
                    val ratio = contrastRatio(color, back)
                    assertTrue(
                        "${palette.id}: $name is $ratio, wanted 3",
                        ratio >= 3f,
                    )
                }
            }
        }
    }

    @Test
    fun `the ink on a filled accent button is readable`() {
        Palettes.all.forEach { palette ->
            val tokens = ThemeTokens.forPalette(palette)
            val ratio = contrastRatio(tokens.onAccent, tokens.accent)
            assertTrue("${palette.id}: onAccent is $ratio", ratio >= 4.5f)
        }
    }

    @Test
    fun `graphite uses the reference colouses`() {
        val tokens = ThemeTokens.forPalette(Palettes.Graphite)
        assertEquals(Color(0xFF0E0E10), tokens.background)
        assertEquals(Color(0xFF151517), tokens.surface)
        assertEquals(Color(0xFFF2F2F3), tokens.text)
        assertEquals(Color(0xFF6BB34F), tokens.accent)
        assertEquals(Color(0xFF12301A), tokens.onAccent)
    }

    @Test
    fun `noon is the glass theme from its design file`() {
        val tokens = ThemeTokens.forPalette(Palettes.Noon)
        assertEquals(Color(0xFFFFB23E), tokens.accent)
        assertEquals(Color(0xFFB892FF), tokens.iconThinking)
        assertEquals(Color(0xFF5EEAD4), tokens.iconRead)
        assertEquals(DisplayTokens.FONT_SYSTEM, tokens.fontFamily)
        assertTrue(tokens.surfaceOpacity in 0.6f..0.7f)
        assertTrue(tokens.backgroundDrift)
        assertTrue(tokens.backgroundGradient.size >= 2)
    }

    @Test
    fun `a theme exported to json imports with every token`() {
        val raw = ThemeJson.encode(Palettes.Noon)
        val decoded = ThemeJson.decode(raw)
        assertTrue(decoded is ThemeJson.Decoded.Ok)
        val ok = decoded as ThemeJson.Decoded.Ok
        assertEquals(Palettes.Noon.id, ok.palette.id)
        assertEquals(Color(0xFFFFB23E), ok.tokens.accent)
        assertEquals(0.66f, ok.tokens.surfaceOpacity, 0.001f)
        assertEquals(DisplayTokens.FONT_SYSTEM, ok.tokens.fontFamily)
    }

    @Test
    fun `an imported theme that lacks a token says which ones`() {
        val raw = ThemeJson.encode(Palettes.Graphite)
        // Drop two tokens, the way an older file would.
        val broken = raw
            .replace(Regex("\"shimmerLow\":\\s*\"#[0-9A-Fa-f]{8}\","), "")
            .replace(Regex("\"spinnerHead\":\\s*\"#[0-9A-Fa-f]{8}\","), "")
        val decoded = ThemeJson.decode(broken)
        assertTrue("decoded=$decoded", decoded is ThemeJson.Decoded.Missing)
        val missing = (decoded as ThemeJson.Decoded.Missing).tokens
        assertTrue(missing.contains("shimmerLow"))
        assertTrue(missing.contains("spinnerHead"))
    }

    @Test
    fun `a light theme keeps its dark ink readable`() {
        val light = Palettes.Blossom
        val tokens = ThemeTokens.forPalette(light)
        assertTrue(contrastRatio(tokens.text, tokens.background) >= 4.5f)
        assertTrue(contrastRatio(tokens.textMuted, tokens.surface) >= 4.5f)
        assertTrue(contrastRatio(tokens.iconRead, tokens.background) >= 3f)
    }

    @Test
    fun `text faint is lighter than the reference greys`() {
        // The mockup uses #5d5d62 for hints; on Graphite the token is #9a9aa0.
        val tokens = ThemeTokens.Graphite
        assertTrue(tokens.textFaint != Color(0xFF5D5D62))
        assertTrue(contrastRatio(tokens.textFaint, tokens.background) >= 4.5f)
        assertTrue(contrastRatio(tokens.detailLabel, tokens.background) >= 4.5f)
    }

    @Test
    fun `mixing keeps the colour opaque`() {
        val mixed = mix(Color(0xFF102030), Color.White, 0.5f)
        assertEquals(1f, mixed.alpha)
    }
}
