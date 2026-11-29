package com.agent.ai.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The JSON theme file: the six slots plus every display token, so a theme carries the
 * whole look. Import reports the tokens that are missing instead of guessing them.
 */
object ThemeJson {

    sealed interface Decoded {
        data class Ok(val palette: AgentPalette, val tokens: DisplayTokens) : Decoded
        data class Missing(val tokens: List<String>) : Decoded
        data class Broken(val reason: String) : Decoded
    }

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun encode(palette: AgentPalette): String {
        val tokens = ThemeTokens.forPalette(palette)
        return buildJsonObject {
            put("name", palette.name)
            put("id", palette.id)
            put("isLight", palette.isLight)
            put("colors", buildJsonObject {
                tokens.colorValues().forEach { (key, color) -> put(key, hex(color)) }
            })
            put("effects", buildJsonObject {
                put("fontFamily", tokens.fontFamily)
                put("surfaceOpacity", tokens.surfaceOpacity)
                put("surfaceBlur", tokens.surfaceBlur)
                tokens.surfaceBorderHighlight?.let { put("surfaceBorderHighlight", hex(it)) }
                put("backgroundGradient", buildJsonArray {
                    tokens.backgroundGradient.forEach { add(JsonPrimitive(hex(it))) }
                })
                tokens.accentGlow?.let { put("accentGlow", hex(it)) }
                put("accentGlowRadius", tokens.accentGlowRadius)
                put("accentGlowOpacity", tokens.accentGlowOpacity)
                put("backgroundDrift", tokens.backgroundDrift)
            })
        }.toString()
    }

    fun decode(raw: String): Decoded {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            ?: return Decoded.Broken("Not a JSON object")
        val colors = root["colors"] as? JsonObject
            ?: return Decoded.Missing(ThemeTokens.colorNames)

        val missing = ThemeTokens.colorNames.filter { colors[it] == null }
        if (missing.isNotEmpty()) return Decoded.Missing(missing)

        val parsed = ThemeTokens.colorNames.associateWith { name ->
            parseColor((colors[name] as? JsonPrimitive)?.content.orEmpty())
        }
        if (parsed.values.any { it == null }) {
            val bad = parsed.filterValues { it == null }.keys.toList()
            return Decoded.Missing(bad)
        }

        @Suppress("UNCHECKED_CAST")
        val safe = parsed as Map<String, Color>
        val effects = root["effects"] as? JsonObject
        val name = (root["name"] as? JsonPrimitive)?.content ?: "Imported"
        val id = (root["id"] as? JsonPrimitive)?.content ?: "imported_" + name.lowercase().hashCode()

        val palette = AgentPalette(
            id = id,
            name = name,
            c0 = safe.getValue("background"),
            c1 = mix(safe.getValue("background"), safe.getValue("surface"), 0.5f),
            c2 = safe.getValue("surface"),
            c3 = safe.getValue("line"),
            c4 = safe.getValue("textMuted"),
            c5 = safe.getValue("text"),
            accent = safe.getValue("accent"),
            isLight = (root["isLight"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
            swatches = listOf(
                safe.getValue("background"), safe.getValue("surface"),
                safe.getValue("userBubble"), safe.getValue("line"),
                safe.getValue("textMuted"), safe.getValue("text"),
            ),
        )

        val tokens = DisplayTokens(
            background = safe.getValue("background"),
            surface = safe.getValue("surface"),
            userBubble = safe.getValue("userBubble"),
            text = safe.getValue("text"),
            textMuted = safe.getValue("textMuted"),
            textFaint = safe.getValue("textFaint"),
            detailLabel = safe.getValue("detailLabel"),
            detailValue = safe.getValue("detailValue"),
            line = safe.getValue("line"),
            accent = safe.getValue("accent"),
            onAccent = safe.getValue("onAccent"),
            stopButton = safe.getValue("stopButton"),
            iconThinking = safe.getValue("iconThinking"),
            iconBrowser = safe.getValue("iconBrowser"),
            iconRead = safe.getValue("iconRead"),
            iconEdit = safe.getValue("iconEdit"),
            iconCommand = safe.getValue("iconCommand"),
            shimmerLow = safe.getValue("shimmerLow"),
            shimmerHigh = safe.getValue("shimmerHigh"),
            spinnerTrack = safe.getValue("spinnerTrack"),
            spinnerHead = safe.getValue("spinnerHead"),
            codeChipBackground = safe.getValue("codeChipBackground"),
            codeChipBorder = safe.getValue("codeChipBorder"),
            scrollButtonBackground = safe.getValue("scrollButtonBackground"),
            scrollButtonBorder = safe.getValue("scrollButtonBorder"),
            fontFamily = (effects?.get("fontFamily") as? JsonPrimitive)?.content
                ?: DisplayTokens.FONT_INTER,
            surfaceOpacity = (effects?.get("surfaceOpacity") as? JsonPrimitive)
                ?.content?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f,
            surfaceBlur = (effects?.get("surfaceBlur") as? JsonPrimitive)
                ?.content?.toFloatOrNull()?.coerceAtLeast(0f) ?: 0f,
            surfaceBorderHighlight = (effects?.get("surfaceBorderHighlight") as? JsonPrimitive)
                ?.content?.let(::parseColor),
            backgroundGradient = (effects?.get("backgroundGradient") as? JsonArray)
                ?.mapNotNull { parseColor((it as? JsonPrimitive)?.content.orEmpty()) }
                ?: emptyList(),
            accentGlow = (effects?.get("accentGlow") as? JsonPrimitive)?.content?.let(::parseColor),
            accentGlowRadius = (effects?.get("accentGlowRadius") as? JsonPrimitive)
                ?.content?.toFloatOrNull() ?: 16f,
            accentGlowOpacity = (effects?.get("accentGlowOpacity") as? JsonPrimitive)
                ?.content?.toFloatOrNull() ?: 0.35f,
            backgroundDrift = (effects?.get("backgroundDrift") as? JsonPrimitive)
                ?.content?.toBooleanStrictOrNull() ?: false,
        )
        return Decoded.Ok(palette, tokens)
    }

    private fun DisplayTokens.colorValues(): Map<String, Color> = mapOf(
        "background" to background,
        "surface" to surface,
        "userBubble" to userBubble,
        "text" to text,
        "textMuted" to textMuted,
        "textFaint" to textFaint,
        "detailLabel" to detailLabel,
        "detailValue" to detailValue,
        "line" to line,
        "accent" to accent,
        "onAccent" to onAccent,
        "stopButton" to stopButton,
        "iconThinking" to iconThinking,
        "iconBrowser" to iconBrowser,
        "iconRead" to iconRead,
        "iconEdit" to iconEdit,
        "iconCommand" to iconCommand,
        "shimmerLow" to shimmerLow,
        "shimmerHigh" to shimmerHigh,
        "spinnerTrack" to spinnerTrack,
        "spinnerHead" to spinnerHead,
        "codeChipBackground" to codeChipBackground,
        "codeChipBorder" to codeChipBorder,
        "scrollButtonBackground" to scrollButtonBackground,
        "scrollButtonBorder" to scrollButtonBorder,
    )

    private fun hex(color: Color): String = String.format("#%08X", color.toArgb())

    private fun parseColor(raw: String): Color? = runCatching {
        val cleaned = raw.trim().removePrefix("#")
        when (cleaned.length) {
            6 -> Color(0xFF000000 or cleaned.toLong(16))
            8 -> Color(cleaned.toLong(16))
            else -> null
        }
    }.getOrNull()
}
