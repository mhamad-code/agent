package com.agent.ai.chat

import com.agent.ai.agent.AgentToolNames
import com.agent.ai.data.chat.MessagePart
import com.agent.ai.data.chat.ToolStatus

/** The kind of work a step is, which decides the icon and the summary word. */
enum class ActivityCategory { Command, Browser, Web, Mcp, Read, Edit, Subagent, Memory, Other }

/** The icon a group shows, chosen from its first step (thinking wins). */
enum class ActivityIcon { Sparkle, Plug, Globe, File, FileEdit, Terminal, People, Note, Tool }

/**
 * One step inside a group: a tool call, or a thought with no call.
 * Thinking steps carry no call at all.
 */
data class ActivityStep(
    val category: ActivityCategory,
    val call: MessagePart.ToolCall? = null,
    val thinkingSeconds: Int = 0,
    val thinkingText: String = "",
) {
    val thinking: Boolean get() = call == null
    val status: String get() = call?.status ?: ToolStatus.DONE
    val running: Boolean get() = status == ToolStatus.RUNNING
}

/** One word of a summary, with how many calls of that kind the group holds. */
data class ActivitySummaryPart(val category: ActivityCategory, val count: Int)

/** One line in the transcript: what the agent did, grouped. */
data class ActivityGroup(
    val key: String,
    val steps: List<ActivityStep>,
    val icon: ActivityIcon,
    /** Empty for a group that only thought. */
    val summary: List<ActivitySummaryPart>,
    /** Seconds of thinking for a thinking only group, 0 when unknown, null otherwise. */
    val thoughtSeconds: Int?,
    val running: Boolean = false,
) {
    val hasThinking: Boolean get() = steps.any { it.thinking }
    val waiting: Boolean get() = steps.any { it.status == ToolStatus.WAITING }

    /** What is happening now, for the running label. */
    val latest: ActivityStep get() = steps.last()
}

/** A piece of a turn, in order: agent text, an activity group, or a card that never folds. */
sealed interface TurnBlock {
    val key: String

    data class AgentText(override val key: String, val text: String) : TurnBlock

    data class Group(val group: ActivityGroup) : TurnBlock {
        override val key: String get() = group.key
    }

    data class Approval(override val key: String, val call: MessagePart.ToolCall) : TurnBlock

    data class Failed(override val key: String, val call: MessagePart.ToolCall) : TurnBlock

    data class Rejected(override val key: String, val call: MessagePart.ToolCall) : TurnBlock
}

/** One assistant message's parts, in the order the model produced them. */
data class TurnSource(
    val id: String,
    val parts: List<MessagePart>,
    val streaming: Boolean = false,
)

/** The turn split into what folds and what stays visible. */
data class TurnDisplay(
    val blocks: List<TurnBlock>,
    val body: List<TurnBlock>,
    val finalText: String,
    val hasActivity: Boolean,
)

/**
 * Builds the activity display: consecutive thinking and tool calls form one group, any
 * agent text starts a new one, and an approval, a failure or a rejection always stands
 * alone. Pure, so all of it is unit tested.
 */
object ActivityModel {

    fun categoryOf(tool: String): ActivityCategory = when {
        tool.startsWith("browser_") -> ActivityCategory.Browser
        tool.startsWith("mcp_") || tool.startsWith("mcp.") -> ActivityCategory.Mcp
        tool == "web_search" || tool == "fetch_url" || tool == "http_request" ->
            ActivityCategory.Web
        tool == AgentToolNames.ReadFile || tool == AgentToolNames.ListDir ||
            tool == AgentToolNames.Search -> ActivityCategory.Read
        tool == AgentToolNames.WriteFile || tool == AgentToolNames.EditFile ||
            tool == "apply_patch" || tool == "delete" || tool == "move" ->
            ActivityCategory.Edit
        tool == AgentToolNames.RunCommand || tool == AgentToolNames.StartServer ||
            tool == AgentToolNames.ServerLog || tool == AgentToolNames.StopServer ||
            tool.startsWith("git") -> ActivityCategory.Command
        tool == "subagent" || tool == "task" -> ActivityCategory.Subagent
        tool == "remember" || tool == "recall" || tool == "memory" -> ActivityCategory.Memory
        else -> ActivityCategory.Other
    }

    fun iconFor(category: ActivityCategory): ActivityIcon = when (category) {
        ActivityCategory.Browser, ActivityCategory.Mcp -> ActivityIcon.Plug
        ActivityCategory.Web -> ActivityIcon.Globe
        ActivityCategory.Read -> ActivityIcon.File
        ActivityCategory.Edit -> ActivityIcon.FileEdit
        ActivityCategory.Command -> ActivityIcon.Terminal
        ActivityCategory.Subagent -> ActivityIcon.People
        ActivityCategory.Memory -> ActivityIcon.Note
        ActivityCategory.Other -> ActivityIcon.Tool
    }

    /** Thinking wins; otherwise the icon follows the first tool in the group. */
    fun iconOf(steps: List<ActivityStep>): ActivityIcon {
        if (steps.any { it.thinking }) return ActivityIcon.Sparkle
        val first = steps.firstOrNull { !it.thinking } ?: return ActivityIcon.Tool
        return iconFor(first.category)
    }

    /** Counts by kind, in order of first appearance, thinking skipped. */
    fun summaryOf(steps: List<ActivityStep>): List<ActivitySummaryPart> {
        val order = mutableListOf<ActivityCategory>()
        val counts = mutableMapOf<ActivityCategory, Int>()
        steps.filterNot { it.thinking }.forEach { step ->
            if (!counts.containsKey(step.category)) order += step.category
            counts[step.category] = (counts[step.category] ?: 0) + 1
        }
        return order.map { ActivitySummaryPart(it, counts.getValue(it)) }
    }

    /** The whole turn, in order. */
    fun blocks(source: List<TurnSource>, streaming: Boolean = false): List<TurnBlock> {
        val blocks = mutableListOf<TurnBlock>()
        val pending = mutableListOf<ActivityStep>()
        var counter = 0

        fun flush() {
            if (pending.isEmpty()) return
            val steps = pending.toList()
            val thought = if (steps.all { it.thinking }) {
                steps.sumOf { it.thinkingSeconds }
            } else {
                null
            }
            blocks += TurnBlock.Group(
                ActivityGroup(
                    key = "g${counter++}",
                    steps = steps,
                    icon = iconOf(steps),
                    summary = summaryOf(steps),
                    thoughtSeconds = thought,
                )
            )
            pending.clear()
        }

        source.forEach { message ->
            message.parts.forEach { part ->
                when (part) {
                    is MessagePart.Reasoning -> {
                        val text = part.text.trim()
                        if (text.isNotEmpty()) {
                            pending += ActivityStep(
                                category = ActivityCategory.Other,
                                call = null,
                                thinkingSeconds = part.seconds,
                                thinkingText = text,
                            )
                        }
                    }

                    is MessagePart.Text -> {
                        val text = part.text
                        if (text.isNotBlank()) {
                            flush()
                            blocks += TurnBlock.AgentText("t${counter++}", text)
                        }
                    }

                    is MessagePart.ToolCall -> {
                        when (part.status) {
                            ToolStatus.WAITING -> {
                                flush()
                                blocks += TurnBlock.Approval("a${counter++}", part)
                            }

                            ToolStatus.FAILED -> {
                                flush()
                                blocks += TurnBlock.Failed("f${counter++}", part)
                            }

                            ToolStatus.REJECTED -> {
                                flush()
                                blocks += TurnBlock.Rejected("r${counter++}", part)
                            }

                            else -> pending += ActivityStep(categoryOf(part.name), part)
                        }
                    }

                    else -> Unit
                }
            }
        }
        flush()

        val live = streaming || source.any { it.streaming }
        if (!live) return blocks
        val last = blocks.lastOrNull() as? TurnBlock.Group ?: return blocks
        return blocks.dropLast(1) + TurnBlock.Group(last.group.copy(running = true))
    }

    /**
     * Splits the turn: everything up to the last activity folds, the last agent text after
     * it is the final answer and stays visible when the turn is collapsed.
     */
    fun layout(blocks: List<TurnBlock>): TurnDisplay {
        val lastActivity = blocks.indexOfLast { it !is TurnBlock.AgentText }
        val body = if (lastActivity >= 0) blocks.take(lastActivity + 1) else emptyList()
        val finalText = blocks.drop(lastActivity + 1)
            .filterIsInstance<TurnBlock.AgentText>()
            .joinToString("\n\n") { it.text }
            .trim()
        return TurnDisplay(
            blocks = blocks,
            body = body,
            finalText = finalText,
            hasActivity = lastActivity >= 0,
        )
    }

    fun isThinkingOnly(group: ActivityGroup): Boolean =
        group.steps.isNotEmpty() && group.steps.all { it.thinking }
}

/** How long a turn took, as the header writes it: `12s`, `1m 05s`, `2h 07m`. */
object TurnTime {

    fun format(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        return when {
            s < 60 -> "${s}s"
            s < 3600 -> {
                val minutes = s / 60
                val rest = s % 60
                "${minutes}m ${rest.toString().padStart(2, '0')}s"
            }

            else -> {
                val hours = s / 3600
                val minutes = (s % 3600) / 60
                "${hours}h ${minutes.toString().padStart(2, '0')}m"
            }
        }
    }
}
