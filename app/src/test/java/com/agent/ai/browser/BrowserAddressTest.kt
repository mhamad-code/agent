package com.agent.ai.browser

import com.agent.ai.servers.BackgroundServers
import com.agent.ai.setup.LinuxProfile
import com.agent.ai.setup.SetupStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAddressTest {

    @Test
    fun `a bare host becomes https`() {
        assertEquals("https://example.com", normalizeAddress("example.com"))
    }

    @Test
    fun `a full address is kept as typed`() {
        assertEquals("http://example.com/a", normalizeAddress("http://example.com/a"))
        assertEquals("https://example.com/a", normalizeAddress(" https://example.com/a "))
    }

    @Test
    fun `words become a search`() {
        assertEquals(
            "https://duckduckgo.com/?q=hello+world",
            normalizeAddress("hello world"),
        )
    }

    @Test
    fun `localhost stays on plain http`() {
        assertEquals("http://localhost:8080/", normalizeAddress("localhost:8080/"))
        assertEquals("http://127.0.0.1:8000/", normalizeAddress("127.0.0.1:8000/"))
    }

    @Test
    fun `a lock is only shown for https`() {
        assertEquals("Secure", securityLabel("https://example.com"))
        assertEquals("Not secure", securityLabel("http://example.com"))
        assertEquals("", securityLabel(null))
    }

    @Test
    fun `local pages are recognised`() {
        assertTrue(isLocal("http://127.0.0.1:9000/"))
        assertTrue(isLocal("http://localhost/"))
        assertFalse(isLocal("https://example.com"))
    }

    @Test
    fun `a server port is read from its output`() {
        assertEquals(3000, BackgroundServers.portFromLine("Listening on http://localhost:3000"))
        assertEquals(8080, BackgroundServers.portFromLine("Serving at 0.0.0.0:8080"))
        assertEquals(5000, BackgroundServers.portFromLine("Running on port 5000"))
        assertEquals(null, BackgroundServers.portFromLine("installing packages"))
    }

    @Test
    fun `setup progress counts the four steps`() {
        val empty = SetupStatus()
        assertEquals(0, empty.complete)
        assertEquals(4, empty.total)

        val all = SetupStatus(notifications = true, battery = true, linux = true, workFolder = true)
        assertEquals(4, all.complete)

        val two = SetupStatus(notifications = true, linux = true, profile = LinuxProfile.Web)
        assertEquals(2, two.complete)
    }

    @Test
    fun `profiles list what they install`() {
        assertTrue(LinuxProfile.Web.packages.contains("nodejs"))
        assertTrue(LinuxProfile.Python.packages.contains("python3"))
        assertFalse(LinuxProfile.Basic.packages.contains("npm"))
    }
}
