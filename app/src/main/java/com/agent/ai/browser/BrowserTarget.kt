package com.agent.ai.browser

/** A URL another screen asked the browser to open, consumed once by the browser screen. */
object BrowserTarget {
    private var pending: String? = null

    fun set(url: String) {
        pending = url
    }

    fun consume(): String? = pending.also { pending = null }
}
