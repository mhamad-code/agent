package com.agent.ai.browser

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.browserDataStore by preferencesDataStore(name = "agent_browser")

/** History and bookmarks, kept on this device in one preferences file and clearable. */
class BrowserPrefs(private val context: Context) {

    private object Keys {
        val History = stringPreferencesKey("history")
        val Bookmarks = stringPreferencesKey("bookmarks")
    }

    val history: Flow<List<String>> = context.browserDataStore.data.map { preferences ->
        preferences[Keys.History].orEmpty().lines().filter { it.isNotBlank() }
    }

    val bookmarks: Flow<List<String>> = context.browserDataStore.data.map { preferences ->
        preferences[Keys.Bookmarks].orEmpty().lines().filter { it.isNotBlank() }
    }

    suspend fun visit(url: String) {
        if (!url.startsWith("http")) return
        context.browserDataStore.edit { preferences ->
            val current = preferences[Keys.History].orEmpty().lines().filter { it.isNotBlank() }
            val next = (listOf(url) + current.filterNot { it == url }).take(200)
            preferences[Keys.History] = next.joinToString("\n")
        }
    }

    suspend fun toggleBookmark(url: String) {
        context.browserDataStore.edit { preferences ->
            val current = preferences[Keys.Bookmarks].orEmpty().lines().filter { it.isNotBlank() }
            val next = if (url in current) current - url else (listOf(url) + current).take(100)
            preferences[Keys.Bookmarks] = next.joinToString("\n")
        }
    }

    suspend fun clearHistory() {
        context.browserDataStore.edit { it.remove(Keys.History) }
    }

    suspend fun clearBookmarks() {
        context.browserDataStore.edit { it.remove(Keys.Bookmarks) }
    }
}

/**
 * The address field accepts a web address or search words. A missing scheme becomes https,
 * and words become a search instead of a broken address.
 */
fun normalizeAddress(raw: String, searchBase: String = "https://duckduckgo.com/?q="): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "about:blank"
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("about:")) {
        return trimmed
    }
    if (trimmed.startsWith("localhost") || trimmed.startsWith("127.0.0.1")) {
        return "http://$trimmed"
    }
    val looksLikeHost = !trimmed.contains(' ') && (
        trimmed.contains('.') || trimmed.contains(':')
        )
    return if (looksLikeHost) "https://$trimmed" else searchBase + java.net.URLEncoder.encode(trimmed, "UTF-8")
}

/** The label next to the address: a lock only for https, "Not secure" for plain http. */
fun securityLabel(url: String?): String = when {
    url == null -> ""
    url.startsWith("https://") -> "Secure"
    url.startsWith("http://") -> "Not secure"
    else -> ""
}

fun isLocal(url: String): Boolean =
    url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost") ||
        url.startsWith("https://127.0.0.1") || url.startsWith("https://localhost")
