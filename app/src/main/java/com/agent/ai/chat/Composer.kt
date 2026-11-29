package com.agent.ai.chat

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agent.ai.R
import com.agent.ai.data.chat.AttachmentDraft
import com.agent.ai.data.chat.SlashCommandEntity
import com.agent.ai.data.chat.SlashCommandEntry
import com.agent.ai.motion.pressFx
import com.agent.ai.motion.rememberHaptics
import com.agent.ai.ui.components.AgentIcons
import com.agent.ai.ui.components.LineIcon
import com.agent.ai.ui.theme.AgentTheme
import com.agent.ai.ui.theme.DisplayTokens
import com.agent.ai.ui.theme.InterFamily
import com.agent.ai.ui.theme.LocalReduceEffects
import com.agent.ai.motion.LocalReduceMotion

private enum class MainAction { Voice, Send, Stop }

/**
 * The input, as the reference has it: one rounded container, the suggestion as the empty
 * field's hint with a `Use suggestion` button under it, a `+` menu on the left and one
 * main button on the right that is voice, send or stop.
 */
@Composable
fun Composer(
    state: ChatUiState,
    listening: Boolean,
    suggestion: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttachImage: () -> Unit,
    onAttachFile: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onOpenAttachment: (AttachmentDraft) -> Unit,
    onAttachmentError: (AttachmentDraft) -> Unit,
    onPasteImage: () -> Boolean,
    /** Words the recognizer has heard so far, shown while the user is still speaking. */
    partialVoice: String?,
    onVoice: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenContext: () -> Unit,
    onSlashCommand: (SlashCommandEntry) -> Unit,
    onFillCommand: (SlashCommandEntity) -> Unit,
    onDeepThink: (Boolean) -> Unit,
    onVoiceLanguage: (String) -> Unit,
    onSendNow: () -> Unit,
    onCancelPending: () -> Unit,
) {
    val tokens = AgentTheme.tokens
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val haptics = rememberHaptics()
    val enterToSend = state.settings.enterToSend
    val showSlash = state.slash.isNotEmpty() && state.draft.startsWith("/")
    var menuOpen by remember { mutableStateOf(false) }

    val hasText = state.draft.isNotBlank()
    val mode = when {
        state.streaming -> MainAction.Stop
        hasText || state.attachments.isNotEmpty() -> MainAction.Send
        else -> MainAction.Voice
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(tokens.surface.copy(alpha = tokens.surfaceOpacity))
            .border(1.5.dp, tokens.line, RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (state.pendingMessageId != null) {
            OfflineBanner(onSendNow = onSendNow, onCancel = onCancelPending)
        }

        if (state.error != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = errorText(state.error),
                    fontSize = 12.sp,
                    color = tokens.text,
                    modifier = Modifier.weight(1f),
                )
                if (state.error == com.agent.ai.providers.ProviderErrorKind.ModelGone) {
                    SmallPill(stringResource(R.string.error_choose_model), onOpenModels)
                }
            }
        }

        if (state.attachments.isNotEmpty()) {
            DraftAttachmentStrip(
                drafts = state.attachments,
                onOpen = onOpenAttachment,
                onRemove = { onRemoveAttachment(it.id) },
                onShowError = onAttachmentError,
            )
        }

        if (!partialVoice.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LineIcon(AgentIcons.Mic, size = 12.dp, tint = tokens.textMuted)
                Text(
                    text = partialVoice,
                    fontSize = 12.sp,
                    color = tokens.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (showSlash) {
            SlashMenu(
                entries = state.slash.take(6),
                onPick = { entry ->
                    if (entry.custom != null) {
                        onFillCommand(entry.custom)
                    } else {
                        onSlashCommand(entry)
                    }
                },
            )
        }

        if (menuOpen) {
            PlusMenu(
                state = state,
                onDismiss = { menuOpen = false },
                onAttachImage = { menuOpen = false; onAttachImage() },
                onAttachFile = { menuOpen = false; onAttachFile() },
                onTools = { menuOpen = false; onOpenTools() },
                onDeepThink = { onDeepThink(!state.deepThink) },
                onSlash = {
                    menuOpen = false
                    onDraftChange("/")
                    focusRequester.requestFocus()
                },
                onContext = { menuOpen = false; onOpenContext() },
                onVoiceLanguage = onVoiceLanguage,
            )
        }

        BasicTextField(
            value = state.draft,
            onValueChange = onDraftChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp, max = 170.dp)
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    // Ctrl and V pastes an image from the clipboard into the message.
                    if (event.isCtrlPressed && event.key == Key.V) {
                        return@onPreviewKeyEvent onPasteImage()
                    }
                    if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                        if (!enterToSend || event.isShiftPressed) {
                            false
                        } else {
                            haptics()
                            onSend()
                            true
                        }
                    } else {
                        false
                    }
                },
            textStyle = TextStyle(
                fontFamily = InterFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = tokens.text,
                textDirection = TextDirection.Content,
            ),
            cursorBrush = SolidColor(tokens.text),
            maxLines = 6,
            keyboardOptions = KeyboardOptions(
                imeAction = if (enterToSend) ImeAction.Send else ImeAction.Default,
            ),
            keyboardActions = KeyboardActions(onSend = {
                haptics()
                onSend()
                focus.clearFocus()
            }),
            decorationBox = { innerTextField ->
                Box {
                    if (state.draft.isEmpty()) {
                        Text(
                            text = suggestion.ifBlank { stringResource(R.string.composer_empty_hint) },
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                            color = tokens.textFaint,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            // The button below already says it once, so it is not read twice.
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                    innerTextField()
                }
            },
        )

        if (state.draft.isEmpty() && !state.streaming && suggestion.isNotBlank()) {
            Text(
                text = stringResource(R.string.composer_use_suggestion),
                fontSize = 15.sp,
                color = tokens.text,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        onDraftChange(suggestion)
                        focusRequester.requestFocus()
                    }
                    .padding(horizontal = 2.dp, vertical = 6.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlusButton(
                percent = state.contextPercent,
                open = menuOpen,
                onClick = { menuOpen = !menuOpen },
            )
            Spacer(Modifier.weight(1f))
            MainButton(mode = mode, tokens = tokens, onClick = {
                when (mode) {
                    MainAction.Voice -> onVoice()
                    MainAction.Send -> {
                        haptics()
                        onSend()
                    }

                    MainAction.Stop -> {
                        haptics()
                        onStop()
                    }
                }
            })
        }

        if (state.almostFull) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenContext)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LineIcon(AgentIcons.Info, size = 14.dp, tint = tokens.text)
                Text(
                    text = stringResource(R.string.context_almost_full) + " · " +
                        state.contextPercent + "%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.text,
                )
                Text(text = "/compact", fontSize = 11.sp, color = tokens.textMuted)
            }
        }
    }
}

/** Everything that used to be a chip, in one menu under the `+`. */
@Composable
private fun PlusMenu(
    state: ChatUiState,
    onDismiss: () -> Unit,
    onAttachImage: () -> Unit,
    onAttachFile: () -> Unit,
    onTools: () -> Unit,
    onDeepThink: () -> Unit,
    onSlash: () -> Unit,
    onContext: () -> Unit,
    onVoiceLanguage: (String) -> Unit,
) {
    val tokens = AgentTheme.tokens
    var languages by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.line, RoundedCornerShape(14.dp))
            .padding(vertical = 4.dp),
    ) {
        MenuRow(stringResource(R.string.composer_add_photo), onClick = onAttachImage)
        MenuRow(stringResource(R.string.composer_add_file), onClick = onAttachFile)
        MenuRow(
            label = if (state.toolsEnabled) {
                stringResource(R.string.composer_tools)
            } else {
                stringResource(R.string.composer_tools_off)
            },
            onClick = onTools,
            detail = state.toolsReason,
        )
        MenuRow(
            label = if (state.deepThink) {
                stringResource(R.string.composer_deep_think_on)
            } else {
                stringResource(R.string.composer_deep_think)
            },
            onClick = onDeepThink,
            enabled = state.reasoningEnabled,
            detail = if (state.reasoningEnabled) null else stringResource(R.string.model_no_reasoning),
        )
        MenuRow(stringResource(R.string.composer_slash), onClick = onSlash)
        MenuRow(
            label = stringResource(R.string.composer_context_usage),
            onClick = onContext,
            detail = stringResource(R.string.composer_context_high, state.contextPercent),
        )
        MenuRow(
            label = stringResource(R.string.composer_voice_language),
            onClick = { languages = !languages },
            detail = if (state.settings.voiceLanguage == "ar-SA") {
                stringResource(R.string.voice_language_ar)
            } else {
                stringResource(R.string.voice_language_en)
            },
        )
        if (languages) {
            MenuRow(
                label = stringResource(R.string.voice_language_en),
                indent = true,
                onClick = { onVoiceLanguage("en-US"); onDismiss() },
            )
            MenuRow(
                label = stringResource(R.string.voice_language_ar),
                indent = true,
                onClick = { onVoiceLanguage("ar-SA"); onDismiss() },
            )
        }
    }
}

@Composable
private fun MenuRow(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    detail: String? = null,
    indent: Boolean = false,
) {
    val tokens = AgentTheme.tokens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = if (indent) 24.dp else 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 14.sp,
                color = if (enabled) tokens.text else tokens.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(
                    text = detail,
                    fontSize = 11.sp,
                    color = tokens.textFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PlusButton(percent: Int, open: Boolean, onClick: () -> Unit) {
    val tokens = AgentTheme.tokens
    val high = percent >= 80
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(36.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (high) {
            // A thin ring, so colour is not the only signal; the menu repeats it in words.
            Canvas(Modifier.size(36.dp)) {
                val stroke = 1.5.dp.toPx()
                drawArc(
                    color = tokens.accent,
                    startAngle = -90f,
                    sweepAngle = 360f * (percent.coerceIn(0, 100) / 100f),
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(
                    onClickLabel = stringResource(R.string.composer_more),
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            LineIcon(
                AgentIcons.Plus,
                size = 22.dp,
                tint = if (open) tokens.text else tokens.textMuted,
            )
        }
    }
}

/** 48 by 38, one shape, three icons that swap in 150ms without changing its size. */
@Composable
private fun MainButton(mode: MainAction, tokens: DisplayTokens, onClick: () -> Unit) {
    val reduceMotion = LocalReduceMotion.current
    val reduceEffects = LocalReduceEffects.current
    val shape = RoundedCornerShape(11.dp)
    val glow = tokens.accentGlow
    val glowLayer = if (glow != null && !reduceEffects && !reduceMotion) {
        Modifier.shadow(
            elevation = tokens.accentGlowRadius.dp,
            shape = shape,
            clip = false,
            ambientColor = glow.copy(alpha = tokens.accentGlowOpacity),
            spotColor = glow.copy(alpha = tokens.accentGlowOpacity),
        )
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .then(glowLayer)
            .size(width = 48.dp, height = 38.dp)
            .clip(shape)
            .background(if (mode == MainAction.Stop) tokens.stopButton else tokens.accent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(
            targetState = mode,
            animationSpec = tween(if (reduceMotion) 0 else 150),
            label = "mainAction",
        ) { current ->
            val tint = if (current == MainAction.Stop) tokens.text else tokens.onAccent
            when (current) {
                MainAction.Voice -> LineIcon(AgentIcons.Wave, size = 22.dp, tint = tint)
                MainAction.Send -> LineIcon(
                    AgentIcons.ArrowUp,
                    size = 22.dp,
                    tint = tint,
                    strokeWidth = 2.4f,
                )

                MainAction.Stop -> Box(
                    Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tint)
                )
            }
        }
    }
}

@Composable
private fun OfflineBanner(onSendNow: () -> Unit, onCancel: () -> Unit) {
    val tokens = AgentTheme.tokens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.line, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.offline_banner),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = tokens.text,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallPill(stringResource(R.string.offline_send_now), onSendNow)
            SmallPill(stringResource(R.string.cancel), onCancel)
        }
    }
}

@Composable
private fun SlashMenu(entries: List<SlashCommandEntry>, onPick: (SlashCommandEntry) -> Unit) {
    val tokens = AgentTheme.tokens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.line, RoundedCornerShape(12.dp))
            .padding(vertical = 4.dp),
    ) {
        entries.forEach { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = entry.enabled) { onPick(entry) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = entry.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (entry.enabled) tokens.text else tokens.textMuted,
                )
                Text(
                    text = when {
                        entry.custom != null -> entry.custom.description.ifBlank {
                            stringResource(R.string.commands_yours)
                        }

                        entry.enabled -> stringResource(entry.description)
                        else -> stringResource(entry.reason ?: R.string.slash_disabled)
                    },
                    fontSize = 11.sp,
                    color = tokens.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!entry.enabled) {
                    Text(
                        text = stringResource(R.string.slash_disabled),
                        fontSize = 10.sp,
                        color = tokens.textFaint,
                    )
                }
            }
        }
    }
}

/** The small ring beside the input: used context as a percentage of the window. */
@Composable
fun ContextRing(percent: Int, onClick: () -> Unit) {
    val tokens = AgentTheme.tokens
    val full = percent >= 80
    Box(
        modifier = Modifier
            .size(34.dp)
            .clickable(onClickLabel = stringResource(R.string.context_open), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(28.dp)) {
            val stroke = if (full) 3.5.dp.toPx() else 2.5.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = tokens.line,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = tokens.text,
                startAngle = -90f,
                sweepAngle = 360f * (percent.coerceIn(0, 100) / 100f),
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Text(text = "$percent", fontSize = 9.sp, color = tokens.textMuted)
    }
}

@Composable
fun SmallPill(label: String, onClick: () -> Unit) {
    val tokens = AgentTheme.tokens
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.line, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = tokens.text)
    }
}

/** Shown on the empty chat when the model cannot do something the composer offers. */
@Composable
fun CapabilityNote(capabilities: com.agent.ai.providers.ModelCapabilities) {
    val tokens = AgentTheme.tokens
    if (capabilities.vision && capabilities.reasoning) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!capabilities.vision) {
            Text(
                text = stringResource(R.string.model_no_images),
                fontSize = 10.sp,
                color = tokens.textMuted,
            )
        }
        if (!capabilities.reasoning) {
            Text(
                text = stringResource(R.string.model_no_reasoning),
                fontSize = 10.sp,
                color = tokens.textMuted,
            )
        }
    }
}
