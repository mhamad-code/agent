package com.agent.ai.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agent.ai.R
import com.agent.ai.agent.AgentTools
import com.agent.ai.data.chat.ChatSettings
import com.agent.ai.data.chat.MessagePart
import com.agent.ai.data.chat.MessageStatus
import com.agent.ai.data.chat.ToolStatus
import com.agent.ai.markdown.MarkdownText
import com.agent.ai.motion.LocalReduceMotion
import com.agent.ai.ui.components.AgentIcons
import com.agent.ai.ui.components.LineIcon
import com.agent.ai.ui.theme.AgentTheme
import com.agent.ai.ui.theme.DisplayTokens
import com.agent.ai.ui.theme.InterFamily
import kotlinx.coroutines.delay

/** One user message and everything the agent did and said in answer to it. */
data class ChatTurn(
    val key: String,
    val user: ChatMessageUi?,
    val replies: List<ChatMessageUi>,
) {
    val streaming: Boolean get() = replies.any { it.streaming }
    val stopped: Boolean get() = replies.any { it.status == MessageStatus.STOPPED }
    val waiting: Boolean get() = replies.any { reply ->
        reply.tools.any { it.status == ToolStatus.WAITING }
    }

    /** The reply the header and the actions read from. */
    val lastReply: ChatMessageUi? get() = replies.lastOrNull()

    val startedAt: Long? get() = replies.mapNotNull { it.startedAt }.minOrNull()
    val endedAt: Long? get() = replies.mapNotNull { it.endedAt }.maxOrNull()
}

/**
 * The reply as it is being written: the stored parts plus the text that has not been
 * persisted yet. Reasoning and text come from the streaming state, the calls from the row.
 */
fun ChatMessageUi.withLiveText(text: String, reasoning: String): ChatMessageUi {
    if (!streaming) return this
    val parts = buildList {
        addAll(parts.filter { it !is MessagePart.Text && it !is MessagePart.Reasoning })
        if (reasoning.isNotBlank()) {
            add(MessagePart.Reasoning(reasoning, reasoningSeconds))
        }
        if (text.isNotBlank()) add(MessagePart.Text(text))
    }
    return copy(parts = parts, text = text, reasoning = reasoning)
}

/** Cuts the transcript into turns: a user message plus the replies that follow it. */
fun turnsOf(messages: List<ChatMessageUi>): List<ChatTurn> {
    val turns = mutableListOf<ChatTurn>()
    var user: ChatMessageUi? = null
    var replies = mutableListOf<ChatMessageUi>()

    fun flush() {
        if (user != null || replies.isNotEmpty()) {
            turns += ChatTurn(
                key = user?.id ?: replies.first().id,
                user = user,
                replies = replies.toList(),
            )
        }
        user = null
        replies = mutableListOf()
    }

    messages.forEach { message ->
        if (message.isUser) {
            flush()
            user = message
        } else {
            replies += message
        }
    }
    flush()
    return turns
}

/**
 * A turn: the user's bubble, one run header, the activity groups and the agent's short
 * messages between them, then the final answer — which stays visible when the turn folds.
 */
@Composable
fun TurnItem(
    turn: ChatTurn,
    settings: ChatSettings,
    onLongPress: () -> Unit,
    onCopy: (String) -> Unit,
    onRegenerate: () -> Unit,
    onMore: () -> Unit,
    onSwitchBranch: (Int) -> Unit,
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenAttachment: (MessagePart) -> Unit = {},
    onApproveTool: (String) -> Unit = {},
    onAlwaysAllowTool: (String) -> Unit = {},
    onRejectTool: (String) -> Unit = {},
    onRevertTool: (String) -> Unit = {},
) {
    val tokens = AgentTheme.tokens
    val reduceMotion = LocalReduceMotion.current
    val haptic = com.agent.ai.motion.rememberHaptics()

    Column(Modifier.fillMaxWidth()) {
        turn.user?.let { user ->
            UserBubble(user, onLongPress, onOpenAttachment)
        }

        val sources = remember(turn.replies) {
            turn.replies.map { reply ->
                TurnSource(
                    id = reply.id,
                    parts = reply.parts,
                    streaming = reply.streaming,
                )
            }
        }
        val display = remember(sources, turn.streaming) {
            ActivityModel.layout(ActivityModel.blocks(sources, turn.streaming))
        }

        var expanded by rememberSaveable(turn.key) { mutableStateOf(true) }
        val open = expanded || turn.waiting

        if (turn.replies.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
        }

        if (display.hasActivity || turn.streaming) {
            RunHeader(
                turn = turn,
                expanded = open,
                locked = turn.waiting,
                onToggle = { expanded = !expanded },
            )
        }

        AnimatedVisibility(
            visible = display.hasActivity && open,
            enter = if (reduceMotion) fadeIn(snap()) else expandVertically(tween(250)) + fadeIn(tween(180)),
            exit = if (reduceMotion) fadeOut(snap()) else shrinkVertically(tween(250)) + fadeOut(tween(120)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (display.body.isEmpty() && turn.streaming) {
                    RunningLine(
                        text = stringResource(R.string.activity_thinking),
                        tokens = tokens,
                        shimmer = !reduceMotion,
                    )
                }

                display.body.forEach { block ->
                    when (block) {
                        is TurnBlock.AgentText -> AgentText(block.text, streaming = turn.streaming)
                        is TurnBlock.Group -> ActivityGroupRow(
                            group = block.group,
                            reduceMotion = reduceMotion,
                            tokens = tokens,
                            onApprove = onApproveTool,
                            onAlwaysAllow = onAlwaysAllowTool,
                            onReject = onRejectTool,
                            onRevert = onRevertTool,
                        )

                        is TurnBlock.Approval -> ToolCallCard(
                            call = block.call,
                            onApprove = { onApproveTool(block.call.id) },
                            onAlwaysAllow = if (
                                com.agent.ai.agent.ApprovalPolicy.isAlwaysAsk(
                                    block.call.name,
                                    block.call.arguments,
                                )
                            ) {
                                null
                            } else {
                                { onAlwaysAllowTool(block.call.id) }
                            },
                            onReject = { onRejectTool(block.call.id) },
                            onRevert = { onRevertTool(block.call.id) },
                        )

                        is TurnBlock.Failed -> FailedCallCard(block.call)
                        is TurnBlock.Rejected -> RejectedLine(block.call)
                    }
                }
            }
        }

        if (display.finalText.isNotBlank()) {
            Box(Modifier.padding(top = 12.dp)) {
                MarkdownText(text = display.finalText, streaming = turn.streaming)
            }
        }

        val last = turn.lastReply
        if (last != null && last.status == MessageStatus.FAILED) {
            Box(Modifier.padding(top = 10.dp)) {
                FailedBox(
                    kind = last.errorKind,
                    detail = last.errorDetail,
                    onRetry = onRetry,
                    onOpenModels = onOpenModels,
                )
            }
        }

        if (last != null && !turn.streaming && (last.text.isNotBlank() || last.tools.isNotEmpty())) {
            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                IconAction(AgentIcons.Copy, stringResource(R.string.action_copy)) {
                    haptic()
                    onCopy(last.text)
                }
                IconAction(AgentIcons.Refresh, stringResource(R.string.action_regenerate), {
                    onRegenerate()
                })
                IconAction(AgentIcons.More, stringResource(R.string.action_more), onMore)
            }
        }

        if (last != null && last.truncated && !turn.streaming) {
            Box(Modifier.padding(top = 6.dp)) {
                PillAction(stringResource(R.string.chat_continue), onContinue)
            }
        }

        last?.branch?.let { (index, count) ->
            BranchSwitcher(index, count, onSwitchBranch)
        }

        if (last != null && !turn.streaming && last.modelId.isNotBlank()) {
            Text(
                text = last.modelId,
                fontSize = 10.sp,
                color = AgentTheme.palette.c4.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserBubble(
    message: ChatMessageUi,
    onLongPress: () -> Unit,
    onOpenAttachment: (MessagePart) -> Unit,
) {
    val tokens = AgentTheme.tokens
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxBubble = maxWidth * 0.88f
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = maxBubble)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tokens.userBubble)
                    .border(1.dp, tokens.line, RoundedCornerShape(16.dp))
                    .combinedClickable(onClick = {}, onLongClick = onLongPress)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MessageAttachmentStrip(message.parts, onOpenAttachment)
                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = TextStyle(
                            fontFamily = InterFamily,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                            color = tokens.text,
                            textDirection = TextDirection.Content,
                        ),
                    )
                }
                if (message.status == MessageStatus.WAITING) {
                    Text(
                        text = stringResource(R.string.offline_waiting),
                        fontSize = 11.sp,
                        color = tokens.textMuted,
                    )
                }
            }
        }
    }
}

/**
 * `Working for 1m 05s` with a live timer, `Worked for 17m 53s` after, or
 * `Stopped after 12s`. Tapping it folds or opens everything the agent did.
 */
@Composable
private fun RunHeader(
    turn: ChatTurn,
    expanded: Boolean,
    locked: Boolean,
    onToggle: () -> Unit,
) {
    val tokens = AgentTheme.tokens
    val reduceMotion = LocalReduceMotion.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(turn.streaming) {
        while (turn.streaming) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }

    val started = turn.startedAt
    val ended = turn.endedAt
    val liveSeconds = if (started != null) (now - started) / 1000L else 0L
    val totalSeconds = if (started != null && ended != null) (ended - started) / 1000L else 0L

    val label = when {
        turn.waiting -> stringResource(R.string.turn_waiting)
        turn.streaming -> stringResource(
            R.string.turn_working_for,
            TurnTime.format(liveSeconds),
        )

        started == null || ended == null -> stringResource(R.string.turn_worked)
        turn.stopped -> stringResource(R.string.turn_stopped_after, TurnTime.format(totalSeconds))
        else -> stringResource(R.string.turn_worked_for, TurnTime.format(totalSeconds))
    }

    val rotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        animationSpec = if (reduceMotion) snap() else tween(200),
        label = "runChevron",
    )
    val stateText = if (expanded) {
        stringResource(R.string.turn_collapse)
    } else {
        stringResource(R.string.turn_expand)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = !locked, onClickLabel = stateText, onClick = onToggle)
            .semantics {
                role = Role.Button
                stateDescription = if (expanded) "Expanded" else "Collapsed"
                contentDescription = label
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            color = tokens.textMuted,
        )
        LineIcon(
            AgentIcons.ChevronDown,
            size = 16.dp,
            tint = tokens.textMuted,
            modifier = Modifier.rotate(rotation),
        )
    }
}

/** One activity group: a single line that opens the real tool cards. */
@Composable
private fun ActivityGroupRow(
    group: ActivityGroup,
    reduceMotion: Boolean,
    tokens: DisplayTokens,
    onApprove: (String) -> Unit,
    onAlwaysAllow: (String) -> Unit,
    onReject: (String) -> Unit,
    onRevert: (String) -> Unit,
) {
    var open by rememberSaveable(group.key) { mutableStateOf(false) }
    val running = group.running
    val waiting = group.waiting
    val summary = groupSummary(group)
    val stateText = if (open) {
        stringResource(R.string.turn_close_details)
    } else {
        stringResource(R.string.turn_open_details)
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = stateText, onClick = { open = !open })
                .semantics {
                    role = Role.Button
                    stateDescription = if (open) "Expanded" else "Collapsed"
                    contentDescription = summary
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (running && !reduceMotion) {
                Spinner(tokens)
            } else {
                GroupIcon(group.icon, tokens, running)
            }

            if (running && !waiting) {
                RunningLabel(group, tokens, shimmer = !reduceMotion)
            } else {
                Text(
                    text = if (waiting) stringResource(R.string.activity_waiting) else summary,
                    fontSize = 15.5.sp,
                    lineHeight = 20.sp,
                    color = tokens.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        AnimatedVisibility(
            visible = open,
            enter = if (reduceMotion) fadeIn(snap()) else expandVertically(tween(220)) + fadeIn(tween(160)),
            exit = if (reduceMotion) fadeOut(snap()) else shrinkVertically(tween(220)) + fadeOut(tween(120)),
        ) {
            Column(
                modifier = Modifier.padding(start = 31.dp, top = 4.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                group.steps.forEach { step ->
                    val call = step.call
                    if (call == null) {
                        if (step.thinkingText.isNotBlank()) {
                            Text(
                                text = step.thinkingText,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = tokens.detailValue,
                            )
                        }
                    } else {
                        ToolCallCard(
                            call = call,
                            onApprove = { onApprove(call.id) },
                            onAlwaysAllow = if (
                                com.agent.ai.agent.ApprovalPolicy.isAlwaysAsk(
                                    call.name,
                                    call.arguments,
                                )
                            ) {
                                null
                            } else {
                                { onAlwaysAllow(call.id) }
                            },
                            onReject = { onReject(call.id) },
                            onRevert = { onRevert(call.id) },
                        )
                    }
                }
            }
        }
    }
}

/** The summary line, built from string resources with plural forms. */
@Composable
fun groupSummary(group: ActivityGroup): String {
    if (group.summary.isEmpty()) {
        val seconds = group.thoughtSeconds ?: 0
        return if (seconds > 0) {
            stringResource(R.string.activity_thought_for, TurnTime.format(seconds.toLong()))
        } else {
            stringResource(R.string.activity_thought)
        }
    }
    val texts = ArrayList<String>(group.summary.size)
    for (part in group.summary) {
        texts += pluralStringResource(
            when (part.category) {
                ActivityCategory.Command -> R.plurals.activity_command
                ActivityCategory.Browser -> R.plurals.activity_browser
                ActivityCategory.Web -> R.plurals.activity_web
                ActivityCategory.Mcp -> R.plurals.activity_mcp
                ActivityCategory.Read -> R.plurals.activity_read
                ActivityCategory.Edit -> R.plurals.activity_edit
                ActivityCategory.Subagent -> R.plurals.activity_subagent
                ActivityCategory.Memory -> R.plurals.activity_memory
                ActivityCategory.Other -> R.plurals.activity_other
            },
            part.count,
        )
    }
    return texts.joinToString(", ").replaceFirstChar { it.uppercase() }
}

/** The label of the group that is running now. */
@Composable
private fun runningText(group: ActivityGroup): String {
    val latest = group.latest
    if (latest.thinking) return stringResource(R.string.activity_thinking)
    return when (latest.category) {
        ActivityCategory.Command -> stringResource(R.string.activity_running_command)
        ActivityCategory.Browser -> stringResource(R.string.activity_using_browser)
        ActivityCategory.Web -> stringResource(R.string.activity_searching_web)
        ActivityCategory.Mcp -> stringResource(R.string.activity_using_tool)
        ActivityCategory.Read -> stringResource(R.string.activity_reading)
        ActivityCategory.Edit -> stringResource(R.string.activity_editing)
        ActivityCategory.Subagent -> stringResource(R.string.activity_subagent)
        ActivityCategory.Memory, ActivityCategory.Other ->
            stringResource(R.string.activity_working)
    }
}

/** A spinner and a shimmering label, for the first moment before any part arrives. */
@Composable
private fun RunningLine(text: String, tokens: DisplayTokens, shimmer: Boolean) {
    Row(
        modifier = Modifier.heightIn(min = 29.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (shimmer) Spinner(tokens) else LineIcon(AgentIcons.Sparkles, size = 19.dp, tint = tokens.iconThinking)
        if (shimmer) {
            val transition = rememberInfiniteTransition(label = "thinkingShimmer")
            val shift by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1400, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "thinkingShift",
            )
            val startX = -300f + shift * 1200f
            Text(
                text = text,
                fontSize = 15.5.sp,
                style = TextStyle(
                    brush = androidx.compose.ui.graphics.Brush.linearGradient(
                        colors = listOf(tokens.shimmerLow, tokens.shimmerHigh, tokens.shimmerLow),
                        start = androidx.compose.ui.geometry.Offset(startX, 0f),
                        end = androidx.compose.ui.geometry.Offset(startX + 300f, 0f),
                    ),
                ),
            )
        } else {
            Text(text = text, fontSize = 15.5.sp, color = tokens.textMuted)
        }
    }
}

/** The running label, with the shimmer moving across the letters. */
@Composable
private fun RunningLabel(group: ActivityGroup, tokens: DisplayTokens, shimmer: Boolean) {
    val text = runningText(group)
    val color = if (shimmer) {
        val transition = rememberInfiniteTransition(label = "shimmer")
        val shift by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shimmerShift",
        )
        val startX = -300f + shift * 1200f
        androidx.compose.ui.graphics.Brush.linearGradient(
            colors = listOf(tokens.shimmerLow, tokens.shimmerHigh, tokens.shimmerLow),
            start = androidx.compose.ui.geometry.Offset(startX, 0f),
            end = androidx.compose.ui.geometry.Offset(startX + 300f, 0f),
        )
    } else {
        null
    }

    Text(
        text = text,
        fontSize = 15.5.sp,
        lineHeight = 20.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = if (color != null) {
            TextStyle(brush = color)
        } else {
            TextStyle(color = tokens.textMuted)
        },
    )
}

@Composable
private fun GroupIcon(icon: ActivityIcon, tokens: DisplayTokens, running: Boolean) {
    val tint = when (icon) {
        ActivityIcon.Sparkle -> tokens.iconThinking
        ActivityIcon.Plug -> tokens.iconBrowser
        ActivityIcon.Globe -> tokens.iconBrowser
        ActivityIcon.File -> tokens.iconRead
        ActivityIcon.FileEdit -> tokens.iconEdit
        ActivityIcon.Terminal -> tokens.iconCommand
        ActivityIcon.People -> tokens.iconBrowser
        ActivityIcon.Note -> tokens.iconRead
        ActivityIcon.Tool -> tokens.textMuted
    }
    LineIcon(
        iconPaths(icon),
        size = 19.dp,
        tint = if (running) tokens.textMuted else tint,
    )
}

private fun iconPaths(icon: ActivityIcon): List<String> = when (icon) {
    ActivityIcon.Sparkle -> AgentIcons.Sparkles
    ActivityIcon.Plug -> AgentIcons.Plug
    ActivityIcon.Globe -> AgentIcons.Globe
    ActivityIcon.File -> AgentIcons.FileText
    ActivityIcon.FileEdit -> AgentIcons.FileEdit
    ActivityIcon.Terminal -> AgentIcons.Terminal
    ActivityIcon.People -> AgentIcons.Users
    ActivityIcon.Note -> AgentIcons.Note
    ActivityIcon.Tool -> AgentIcons.Tool
}

/** A 15dp ring, 2dp wide, one turn every 0.8s. */
@Composable
private fun Spinner(tokens: DisplayTokens) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing)),
        label = "spinnerAngle",
    )
    Canvas(Modifier.size(15.dp)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(
            color = tokens.spinnerTrack,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke),
        )
        drawArc(
            color = tokens.spinnerHead,
            startAngle = angle,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun FailedCallCard(call: MessagePart.ToolCall) {
    val tokens = AgentTheme.tokens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.activity_call_failed, call.name),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = tokens.text,
        )
        Text(
            text = call.output.take(240).ifBlank { stringResource(R.string.activity_no_detail) },
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = tokens.textMuted,
        )
    }
}

@Composable
private fun RejectedLine(call: MessagePart.ToolCall) {
    val tokens = AgentTheme.tokens
    val what = AgentTools.summary(call.name, call.arguments).ifBlank { call.name }
    Text(
        text = stringResource(R.string.activity_call_rejected, what),
        fontSize = 13.sp,
        color = tokens.textFaint,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surface.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** Agent text between groups: 17sp, line height 1.55. */
@Composable
private fun AgentText(text: String, streaming: Boolean) {
    MarkdownText(text = text, streaming = streaming)
}

@Composable
private fun BranchSwitcher(index: Int, count: Int, onSwitch: (Int) -> Unit) {
    val tokens = AgentTheme.tokens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            Modifier
                .minimumInteractiveComponentSize()
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(
                    enabled = index > 1,
                    onClickLabel = stringResource(R.string.action_prev_branch),
                ) { onSwitch(-1) },
            contentAlignment = Alignment.Center,
        ) {
            LineIcon(
                AgentIcons.ChevronLeft,
                size = 14.dp,
                tint = if (index > 1) tokens.text else tokens.textMuted.copy(alpha = 0.4f),
            )
        }
        Text("$index/$count", fontSize = 11.sp, color = tokens.textMuted)
        Box(
            Modifier
                .minimumInteractiveComponentSize()
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(
                    enabled = index < count,
                    onClickLabel = stringResource(R.string.action_next_branch),
                ) { onSwitch(1) },
            contentAlignment = Alignment.Center,
        ) {
            LineIcon(
                AgentIcons.ChevronRight,
                size = 14.dp,
                tint = if (index < count) tokens.text else tokens.textMuted.copy(alpha = 0.4f),
            )
        }
    }
}

@Composable
private fun IconAction(icon: List<String>, label: String, onClick: () -> Unit) {
    val tokens = AgentTheme.tokens
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(icon, size = 15.dp, tint = tokens.textMuted)
    }
}

@Composable
private fun PillAction(label: String, onClick: () -> Unit) {
    val tokens = AgentTheme.tokens
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.line, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LineIcon(AgentIcons.Play, size = 13.dp, tint = tokens.text)
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = tokens.text)
    }
}

@Composable
fun FailedBox(
    kind: com.agent.ai.providers.ProviderErrorKind?,
    detail: String?,
    onRetry: () -> Unit,
    onOpenModels: () -> Unit,
) {
    val tokens = AgentTheme.tokens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LineIcon(AgentIcons.Shield, size = 15.dp, tint = tokens.textMuted)
            Text(
                text = errorText(kind),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = tokens.text,
                modifier = Modifier.weight(1f),
            )
        }
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail.take(240),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = tokens.textMuted,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (kind == com.agent.ai.providers.ProviderErrorKind.ModelGone) {
                PillAction(stringResource(R.string.error_choose_model), onOpenModels)
            } else {
                PillAction(stringResource(R.string.chat_try_again), onRetry)
            }
        }
    }
}

fun humanSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

@Composable
fun errorText(kind: com.agent.ai.providers.ProviderErrorKind?): String = stringResource(
    when (kind) {
        com.agent.ai.providers.ProviderErrorKind.NoInternet -> R.string.error_no_internet
        com.agent.ai.providers.ProviderErrorKind.Timeout -> R.string.error_timeout
        com.agent.ai.providers.ProviderErrorKind.RateLimited -> R.string.error_rate_limit
        com.agent.ai.providers.ProviderErrorKind.ServerError -> R.string.error_server
        com.agent.ai.providers.ProviderErrorKind.ModelGone -> R.string.error_model_gone
        else -> R.string.error_unknown
    }
)
