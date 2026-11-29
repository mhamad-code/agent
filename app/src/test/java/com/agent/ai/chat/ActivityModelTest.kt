package com.agent.ai.chat

import com.agent.ai.agent.AgentToolNames
import com.agent.ai.data.chat.MessagePart
import com.agent.ai.data.chat.ToolStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reference script from the mockup, as fixtures: grouping, summaries, icons and the
 * running state.
 */
class ActivityModelTest {

    private fun call(
        name: String,
        status: String = ToolStatus.DONE,
        id: String = name + System.nanoTime(),
    ) = MessagePart.ToolCall(id = id, name = name, arguments = "{}", status = status)

    private fun source(
        text: String? = null,
        reasoning: Int? = null,
        vararg tools: MessagePart.ToolCall,
    ): TurnSource {
        val parts = buildList {
            reasoning?.let { add(MessagePart.Reasoning("thinking", it)) }
            text?.let { add(MessagePart.Text(it)) }
            tools.forEach { add(it) }
        }
        return TurnSource("m", parts)
    }

    private fun summaryOf(blocks: List<TurnBlock>): List<Pair<ActivityCategory, Int>> {
        val group = blocks.filterIsInstance<TurnBlock.Group>().first()
        return group.group.summary.map { it.category to it.count }
    }

    @Test
    fun `thinking then a command uses the sparkle and one command`() {
        val ctx = call(AgentToolNames.RunCommand)
        val blocks = ActivityModel.blocks(listOf(source(reasoning = 4, tools = arrayOf(ctx))))

        val group = blocks.filterIsInstance<TurnBlock.Group>().single().group
        assertEquals(ActivityIcon.Sparkle, group.icon)
        assertEquals(listOf(ActivityCategory.Command to 1), summaryOf(blocks))
        assertFalse(group.running)
    }

    @Test
    fun `browser then two commands then a read keeps the order of first appearance`() {
        val browser = call(AgentToolNames.BrowserOpen)
        val a = call(AgentToolNames.RunCommand)
        val b = call(AgentToolNames.RunCommand)
        val read = call(AgentToolNames.ReadFile)
        val blocks = ActivityModel.blocks(listOf(source(tools = arrayOf(browser, a, b, read))))

        val group = blocks.filterIsInstance<TurnBlock.Group>().single().group
        assertEquals(ActivityIcon.Plug, group.icon)
        assertEquals(
            listOf(
                ActivityCategory.Browser to 1,
                ActivityCategory.Command to 2,
                ActivityCategory.Read to 1,
            ),
            group.summary.map { it.category to it.count },
        )
    }

    @Test
    fun `reads then commands then the browser uses the file icon`() {
        val r1 = call(AgentToolNames.ReadFile)
        val r2 = call(AgentToolNames.ListDir)
        val c1 = call(AgentToolNames.RunCommand)
        val c2 = call(AgentToolNames.RunCommand)
        val browser = call(AgentToolNames.BrowserScreenshot)
        val blocks = ActivityModel.blocks(listOf(source(tools = arrayOf(r1, r2, c1, c2, browser))))

        val group = blocks.filterIsInstance<TurnBlock.Group>().single().group
        assertEquals(ActivityIcon.File, group.icon)
        assertEquals(
            listOf(
                ActivityCategory.Read to 2,
                ActivityCategory.Command to 2,
                ActivityCategory.Browser to 1,
            ),
            group.summary.map { it.category to it.count },
        )
    }

    @Test
    fun `two edits and a command uses the edit icon`() {
        val e1 = call(AgentToolNames.EditFile)
        val e2 = call(AgentToolNames.WriteFile)
        val cmd = call(AgentToolNames.RunCommand)
        val blocks = ActivityModel.blocks(listOf(source(tools = arrayOf(e1, e2, cmd))))

        val group = blocks.filterIsInstance<TurnBlock.Group>().single().group
        assertEquals(ActivityIcon.FileEdit, group.icon)
        assertEquals(
            listOf(ActivityCategory.Edit to 2, ActivityCategory.Command to 1),
            group.summary.map { it.category to it.count },
        )
    }

    @Test
    fun `thinking alone records its seconds`() {
        val blocks = ActivityModel.blocks(listOf(source(reasoning = 7)))
        val group = blocks.filterIsInstance<TurnBlock.Group>().single().group

        assertEquals(ActivityIcon.Sparkle, group.icon)
        assertEquals(7, group.thoughtSeconds)
        assertTrue(group.summary.isEmpty())
        assertTrue(ActivityModel.isThinkingOnly(group))
    }

    @Test
    fun `agent text ends a group and starts a new one`() {
        val read = call(AgentToolNames.ReadFile)
        val cmd = call(AgentToolNames.RunCommand)
        val blocks = ActivityModel.blocks(
            listOf(
                TurnSource("m1", listOf(read, MessagePart.Text("Now the build."))),
                TurnSource("m2", listOf(cmd, MessagePart.Text("Done."))),
            )
        )

        assertEquals(4, blocks.size)
        assertTrue(blocks[0] is TurnBlock.Group)
        assertTrue(blocks[1] is TurnBlock.AgentText)
        assertTrue(blocks[2] is TurnBlock.Group)
        assertTrue(blocks[3] is TurnBlock.AgentText)
        assertEquals("Done.", ActivityModel.layout(blocks).finalText)
        assertEquals(3, ActivityModel.layout(blocks).body.size)
    }

    @Test
    fun `an approval stands alone between two groups`() {
        val read = call(AgentToolNames.ReadFile)
        val waiting = call(AgentToolNames.WriteFile, ToolStatus.WAITING)
        val cmd = call(AgentToolNames.RunCommand)
        val blocks = ActivityModel.blocks(listOf(TurnSource("m", listOf(read, waiting, cmd))))

        assertTrue(blocks[0] is TurnBlock.Group)
        assertTrue(blocks[1] is TurnBlock.Approval)
        assertTrue(blocks[2] is TurnBlock.Group)
        assertEquals(1, (blocks[0] as TurnBlock.Group).group.steps.size)
        assertEquals(1, (blocks[2] as TurnBlock.Group).group.steps.size)
    }

    @Test
    fun `a failed call stands alone and a rejection is quiet`() {
        val failed = call(AgentToolNames.RunCommand, ToolStatus.FAILED)
        val rejected = call(AgentToolNames.WriteFile, ToolStatus.REJECTED)
        val blocks = ActivityModel.blocks(listOf(TurnSource("m", listOf(failed, rejected))))

        assertTrue(blocks[0] is TurnBlock.Failed)
        assertTrue(blocks[1] is TurnBlock.Rejected)
    }

    @Test
    fun `the last group runs while the reply streams`() {
        val cmd = call(AgentToolNames.RunCommand, ToolStatus.RUNNING)
        val blocks = ActivityModel.blocks(listOf(TurnSource("m", listOf(cmd), streaming = true)))

        val group = blocks.filterIsInstance<TurnBlock.Group>().single().group
        assertTrue(group.running)
        assertEquals(ActivityCategory.Command, group.latest.category)
    }

    @Test
    fun `a finished group is not running`() {
        val cmd = call(AgentToolNames.RunCommand)
        val blocks = ActivityModel.blocks(listOf(TurnSource("m", listOf(cmd), streaming = false)))
        assertFalse(blocks.filterIsInstance<TurnBlock.Group>().single().group.running)
    }

    @Test
    fun `a turn without activity has no header`() {
        val display = ActivityModel.layout(
            ActivityModel.blocks(listOf(TurnSource("m", listOf(MessagePart.Text("Hello.")))))
        )
        assertFalse(display.hasActivity)
        assertEquals("Hello.", display.finalText)
        assertTrue(display.body.isEmpty())
    }

    @Test
    fun `web and mcp calls get their own words`() {
        val search = call("web_search")
        val mcp = call("mcp_read")
        val group = ActivityModel
            .blocks(listOf(TurnSource("m", listOf(search, mcp))))
            .filterIsInstance<TurnBlock.Group>()
            .single()
            .group
        assertEquals(ActivityIcon.Globe, group.icon)
        assertEquals(
            listOf(ActivityCategory.Web to 1, ActivityCategory.Mcp to 1),
            group.summary.map { it.category to it.count },
        )
    }

    @Test
    fun `durations read as the header writes them`() {
        assertEquals("0s", TurnTime.format(0))
        assertEquals("12s", TurnTime.format(12))
        assertEquals("59s", TurnTime.format(59))
        assertEquals("1m 00s", TurnTime.format(60))
        assertEquals("1m 05s", TurnTime.format(65))
        assertEquals("17m 53s", TurnTime.format(1073))
        assertEquals("2h 07m", TurnTime.format(7620))
    }

    @Test
    fun `an unknown duration stays null for a thinking only group`() {
        val blocks = ActivityModel.blocks(listOf(source(reasoning = 0)))
        val group = blocks.filterIsInstance<TurnBlock.Group>().single().group
        assertNull(group.thoughtSeconds?.takeIf { it > 0 })
        assertEquals(0, group.thoughtSeconds)
    }
}
