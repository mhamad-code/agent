package com.agent.ai.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agent.ai.browser.BrowserBridge
import com.agent.ai.browser.BrowserPrefs
import com.agent.ai.browser.PreviewServer
import com.agent.ai.browser.isLocal
import com.agent.ai.browser.normalizeAddress
import com.agent.ai.browser.securityLabel
import com.agent.ai.files.WorkspaceEvents
import com.agent.ai.ui.components.AgentIcons
import com.agent.ai.ui.components.AgentScreen
import com.agent.ai.ui.components.LineIcon
import com.agent.ai.ui.components.SegmentedControl
import com.agent.ai.ui.theme.AgentTheme
import com.agent.ai.ui.theme.MonoStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class Viewport(val label: String, val width: Int)

private val viewports = listOf(
    Viewport("Phone", 390),
    Viewport("Tablet", 768),
    Viewport("Desktop", 1280),
)

/**
 * The browser. One WebView, tabs that remember their address, the three device widths from
 * the mockup, a console and network panel under the page, and a badge that says when the
 * agent is the one driving.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    onBack: () -> Unit,
    onOpenEditor: () -> Unit,
) {
    val context = LocalContext.current
    val palette = AgentTheme.palette
    val scope = rememberCoroutineScope()
    val preferences = remember { BrowserPrefs(context) }

    var address by remember { mutableStateOf("") }
    var url by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("Browser") }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var tabs by remember { mutableStateOf(listOf("Preview")) }
    var tabIndex by remember { mutableIntStateOf(0) }
    var viewport by remember { mutableStateOf(viewports.first()) }
    var panel by remember { mutableIntStateOf(0) }
    var showPanel by remember { mutableStateOf(true) }
    var desktop by remember { mutableStateOf(false) }
    var findOpen by remember { mutableStateOf(false) }
    var sheets by remember { mutableStateOf(false) }
    var sslHost by remember { mutableStateOf<String?>(null) }
    var sslHandler by remember { mutableStateOf<SslErrorHandler?>(null) }
    var downloadUrl by remember { mutableStateOf<String?>(null) }
    var permissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }
    var elements by remember { mutableStateOf("") }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageError by remember { mutableStateOf<String?>(null) }

    val bridging by BrowserBridge.browsing.collectAsStateWithLifecycle()
    val console by BrowserBridge.console.collectAsStateWithLifecycle()
    val network by BrowserBridge.network.collectAsStateWithLifecycle()
    val history by preferences.history.collectAsStateWithLifecycle(emptyList())
    val bookmarks by preferences.bookmarks.collectAsStateWithLifecycle(emptyList())

    // The project preview is the first tab, served from the app itself.
    val previewUrl = remember { PreviewServer.start(context).getOrNull()?.let { "http://127.0.0.1:$it/" } }

    fun load(target: String) {
        val normalized = normalizeAddress(target)
        address = normalized
        webView?.loadUrl(normalized)
    }

    LaunchedEffect(Unit) {
        val requested = com.agent.ai.browser.BrowserTarget.consume()
        when {
            requested != null -> load(requested)
            previewUrl != null && url == null -> load(previewUrl)
        }
    }

    // Saving a file reloads the preview, so the page matches the code.
    val changes by WorkspaceEvents.changed.collectAsStateWithLifecycle()
    LaunchedEffect(changes.size) {
        if (url != null && isLocal(url.orEmpty()) && changes.isNotEmpty()) {
            delay(700)
            webView?.reload()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { BrowserBridge.detach(it) }
        }
    }

    AgentScreen(scrollable = false, gap = 6.dp) {
        // Address row
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon48(AgentIcons.ChevronLeft, "Back") { onBack() }
            Row(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.c2)
                    .border(1.dp, palette.c3, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val label = securityLabel(url)
                if (label.isNotEmpty()) {
                    LineIcon(
                        if (url?.startsWith("https://") == true) AgentIcons.Shield else AgentIcons.Alert,
                        size = 14.dp,
                        tint = palette.c4,
                    )
                    Text(
                        label,
                        fontSize = 10.sp,
                        color = palette.c4,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
                Box(Modifier.weight(1f).padding(start = 6.dp)) {
                    if (address.isEmpty()) {
                        Text("Search or type a web address", fontSize = 13.sp, color = palette.c4)
                    }
                    BasicTextField(
                        value = address,
                        onValueChange = { address = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 13.sp, color = palette.c5),
                        cursorBrush = SolidColor(palette.c4),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { load(address) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Icon48(AgentIcons.Grid, "Tabs, ${tabs.size} open") { sheets = true }
        }

        // Navigation and viewports
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon44(AgentIcons.ChevronLeft, "Back in page") {
                if (webView?.canGoBack() == true) webView?.goBack()
            }
            Icon44(AgentIcons.ChevronRight, "Forward in page") {
                if (webView?.canGoForward() == true) webView?.goForward()
            }
            Icon44(AgentIcons.Refresh, "Reload") { webView?.reload() }
            Icon44(AgentIcons.Search, "Find in page") { findOpen = true }
            Icon44(AgentIcons.Globe, "Request desktop site") {
                desktop = !desktop
                webView?.settings?.apply {
                    userAgentString = if (desktop) {
                        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
                    } else {
                        null
                    }
                    useWideViewPort = true
                    loadWithOverviewMode = desktop
                }
                webView?.reload()
            }
            Icon44(AgentIcons.ArrowUpRight, "Open in an external browser") {
                url?.let { target ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                }
            }
            Icon44(AgentIcons.Share, "Share the link") {
                url?.let { target ->
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, target)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(send, "Share the link"))
                    }
                }
            }
            Icon44(
                if (url in bookmarks) AgentIcons.Pin else AgentIcons.Plus,
                "Bookmark",
            ) {
                url?.let { scope.launch { preferences.toggleBookmark(it) } }
            }
        }

        SegmentedControl(
            options = viewports.map { it.label },
            selectedIndex = viewports.indexOf(viewport),
            onSelect = { viewport = viewports[it] },
        )

        if (bridging) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.c2)
                    .border(1.dp, palette.c3, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.c5)
                )
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 8.dp)
                ) {
                    Text(
                        "Agent is browsing",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.c5,
                    )
                    if (url != null && !isLocal(url.orEmpty())) {
                        Text(
                            "It shares this browser session, so it can see sites you are signed in to. " +
                                "Never type a password while the badge is showing.",
                            fontSize = 11.sp,
                            color = palette.c4,
                        )
                    }
                }
                SmallBar("Stop") { BrowserBridge.stop() }
            }
        }

        // The page
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(androidx.compose.ui.graphics.Color.White)
                .border(1.dp, palette.c3, RoundedCornerShape(16.dp)),
        ) {
            if (pageError != null) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("The page did not load", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.c0)
                    Text(pageError.orEmpty(), fontSize = 12.sp, color = palette.c0)
                    Text(
                        "Try again",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.c0,
                        modifier = Modifier
                            .clickable {
                                pageError = null
                                webView?.reload()
                            }
                            .padding(vertical = 8.dp),
                    )
                }
            }
            val scale = remember(viewport) { 1f }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
            ) {
                AndroidView(
                    modifier = Modifier
                        .requiredWidth(viewport.width.dp)
                        .fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.WHITE)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadsImagesAutomatically = true
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(true)
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.mediaPlaybackRequiresUserGesture = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode =
                                android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): Boolean {
                                    val target = request.url.toString()
                                    // Pop-ups and new windows stay inside this one page.
                                    return !(target.startsWith("http") || target.startsWith("about"))
                                }

                                override fun onPageStarted(view: WebView, target: String?, favicon: Bitmap?) {
                                    loading = true
                                    canGoBack = view.canGoBack()
                                    canGoForward = view.canGoForward()
                                }

                                override fun onPageFinished(view: WebView, target: String?) {
                                    loading = false
                                    url = target
                                    address = target.orEmpty()
                                    title = view.title.orEmpty().ifBlank { "Browser" }
                                    canGoBack = view.canGoBack()
                                    canGoForward = view.canGoForward()
                                    BrowserBridge.lastUrl = target
                                    BrowserBridge.lastTitle = view.title
                                    pageError = null
                                    if (target != null) scope.launch { preferences.visit(target) }
                                }

                                override fun onReceivedError(
                                    view: WebView,
                                    request: WebResourceRequest,
                                    error: WebResourceError,
                                ) {
                                    if (request.isForMainFrame) {
                                        pageError = "${error.description} (${request.url.host})"
                                        BrowserBridge.logNetwork(request.url.toString(), "GET", true)
                                    }
                                }

                                override fun onReceivedSslError(
                                    view: WebView,
                                    handler: SslErrorHandler,
                                    error: android.net.http.SslError,
                                ) {
                                    // Never continue silently: the user chooses for this site only.
                                    sslHost = error.url
                                    sslHandler = handler
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): android.webkit.WebResourceResponse? {
                                    if (request.isForMainFrame) {
                                        BrowserBridge.logNetwork(request.url.toString(), request.method, false)
                                    }
                                    return null
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                                    BrowserBridge.logConsole(
                                        message.messageLevel().name,
                                        message.message(),
                                        message.sourceId().orEmpty(),
                                    )
                                    return true
                                }

                                override fun onPermissionRequest(request: PermissionRequest) {
                                    permissionRequest = request
                                }

                                override fun onCreateWindow(
                                    view: WebView,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: android.os.Message,
                                ): Boolean = false
                            }
                            setDownloadListener { download, _, _, _, _ -> downloadUrl = download }
                            BrowserBridge.attach(this)
                            webView = this
                        }
                    },
                )
            }
            if (loading) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.TopCenter)
                        .background(palette.c4)
                )
            }
        }

        // Console, network and elements
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (showPanel) "Developer panel" else "Developer panel (hidden)",
                fontSize = 11.sp,
                color = palette.c4,
                modifier = Modifier.weight(1f),
            )
            SmallBar(if (showPanel) "Hide" else "Show") { showPanel = !showPanel }
        }
        if (showPanel) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.c2)
                    .border(1.dp, palette.c3, RoundedCornerShape(16.dp))
                    .padding(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Console ${console.size}", "Network ${network.size}", "Elements").forEachIndexed { index, label ->
                        val active = panel == index
                        Box(
                            Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) palette.c3 else palette.c1)
                                .clickable {
                                    panel = index
                                    if (index == 2) scope.launch {
                                        elements = BrowserBridge.outline().ifBlank { "Open a page first." }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, fontSize = 11.sp, color = if (active) palette.c5 else palette.c4)
                        }
                    }
                }
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .padding(top = 6.dp)
                        .horizontalScroll(rememberScrollState())
                ) {
                    when (panel) {
                        0 -> if (console.isEmpty()) {
                            Mono("No console messages")
                        } else {
                            console.takeLast(40).forEach { line ->
                                Mono("${line.level}: ${line.message.take(200)}")
                            }
                        }
                        1 -> if (network.isEmpty()) {
                            Mono("No requests yet")
                        } else {
                            network.takeLast(40).forEach { line ->
                                Mono("${line.method} ${if (line.failed) "failed " else ""}${line.url.take(140)}")
                            }
                        }
                        else -> Mono(elements.ifBlank { "Open a page first." })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallBar("Clear") {
                        BrowserBridge.clearLogs()
                        elements = ""
                    }
                    SmallBar("Editor") { onOpenEditor() }
                }
            }
        }
    }

    if (findOpen) {
        var query by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { findOpen = false },
            title = { Text("Find in page", color = palette.c5) },
            text = {
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = palette.c5),
                    cursorBrush = SolidColor(palette.c4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.c1)
                        .padding(12.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    webView?.findAllAsync(query)
                }) { Text("Find", color = palette.c5) }
            },
            dismissButton = {
                TextButton(onClick = {
                    webView?.findAllAsync("")
                    findOpen = false
                }) { Text("Close", color = palette.c4) }
            },
        )
    }

    if (sheets) {
        AlertDialog(
            onDismissRequest = { sheets = false },
            title = { Text("Tabs", color = palette.c5) },
            text = {
                Column(Modifier.heightIn(max = 380.dp)) {
                    tabs.forEachIndexed { index, label ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable {
                                    tabIndex = index
                                    sheets = false
                                    url?.let { tabs = tabs.toMutableList().also { list -> list[index] = it } }
                                    load(label)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (index == tabIndex) "$label (current)" else label,
                                fontSize = 13.sp,
                                color = palette.c5,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (tabs.size > 1) {
                                Text(
                                    "Close",
                                    fontSize = 12.sp,
                                    color = palette.c4,
                                    modifier = Modifier
                                        .clickable {
                                            tabs = tabs.filterIndexed { i, _ -> i != index }
                                            tabIndex = tabIndex.coerceAtMost(tabs.lastIndex)
                                        }
                                        .padding(8.dp),
                                )
                            }
                        }
                    }
                    Text(
                        "New tab",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.c5,
                        modifier = Modifier
                            .clickable {
                                val next = "New tab"
                                tabs = tabs + next
                                tabIndex = tabs.lastIndex
                                sheets = false
                                load(previewUrl ?: "about:blank")
                            }
                            .padding(vertical = 12.dp),
                    )
                    if (history.isNotEmpty()) {
                        Text("History", fontSize = 11.sp, color = palette.c4, modifier = Modifier.padding(top = 8.dp))
                        history.take(8).forEach { entry ->
                            Text(
                                entry,
                                fontSize = 11.sp,
                                color = palette.c4,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        sheets = false
                                        load(entry)
                                    }
                                    .padding(vertical = 6.dp),
                            )
                        }
                        Text(
                            "Clear history",
                            fontSize = 11.sp,
                            color = palette.c5,
                            modifier = Modifier
                                .clickable { scope.launch { preferences.clearHistory() } }
                                .padding(vertical = 6.dp),
                        )
                    }
                    if (bookmarks.isNotEmpty()) {
                        Text("Bookmarks", fontSize = 11.sp, color = palette.c4, modifier = Modifier.padding(top = 8.dp))
                        bookmarks.take(8).forEach { entry ->
                            Text(
                                entry,
                                fontSize = 11.sp,
                                color = palette.c4,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        sheets = false
                                        load(entry)
                                    }
                                    .padding(vertical = 6.dp),
                            )
                        }
                        Text(
                            "Clear bookmarks",
                            fontSize = 11.sp,
                            color = palette.c5,
                            modifier = Modifier
                                .clickable { scope.launch { preferences.clearBookmarks() } }
                                .padding(vertical = 6.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { sheets = false }) { Text("Close", color = palette.c5) }
            },
        )
    }

    sslHost?.let { host ->
        AlertDialog(
            onDismissRequest = { sslHost = null; sslHandler?.cancel(); sslHandler = null },
            title = { Text("The certificate is not valid", color = palette.c5) },
            text = {
                Text(
                    "$host presented a certificate this device does not trust. Continuing sends " +
                        "your data to that site without protection.",
                    fontSize = 13.sp,
                    color = palette.c4,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    sslHandler?.proceed()
                    sslHandler = null
                    sslHost = null
                }) { Text("Continue anyway", color = palette.c5) }
            },
            dismissButton = {
                TextButton(onClick = {
                    sslHandler?.cancel()
                    sslHandler = null
                    sslHost = null
                    webView?.stopLoading()
                }) { Text("Go back", color = palette.c4) }
            },
        )
    }

    downloadUrl?.let { target ->
        AlertDialog(
            onDismissRequest = { downloadUrl = null },
            title = { Text("Download", color = palette.c5) },
            text = { Text(target, fontSize = 12.sp, color = palette.c4) },
            confirmButton = {
                TextButton(onClick = {
                    downloadUrl = null
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                }) { Text("Open in another app", color = palette.c5) }
            },
            dismissButton = {
                TextButton(onClick = { downloadUrl = null }) { Text("Cancel", color = palette.c4) }
            },
        )
    }

    permissionRequest?.let { request ->
        val what = request.resources.joinToString { resource ->
            when (resource) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> "camera"
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> "microphone"
                else -> "this data"
            }
        }
        AlertDialog(
            onDismissRequest = { request.deny(); permissionRequest = null },
            title = { Text("The page asks for access", color = palette.c5) },
            text = {
                Text(
                    "${url?.let { Uri.parse(it).host } ?: "This page"} wants $what.",
                    fontSize = 13.sp,
                    color = palette.c4,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    request.grant(request.resources)
                    permissionRequest = null
                }) { Text("Allow once", color = palette.c5) }
            },
            dismissButton = {
                TextButton(onClick = {
                    request.deny()
                    permissionRequest = null
                }) { Text("Block", color = palette.c4) }
            },
        )
    }
}

@Composable
private fun Icon44(icon: List<String>, label: String, onClick: () -> Unit) {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.c1)
            .border(1.dp, palette.c3, RoundedCornerShape(12.dp))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(icon, size = 18.dp, tint = palette.c5)
    }
}

@Composable
private fun Icon48(icon: List<String>, label: String, onClick: () -> Unit) {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.c2)
            .border(1.dp, palette.c3, RoundedCornerShape(14.dp))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(icon, size = 20.dp, tint = palette.c5)
    }
}

@Composable
private fun SmallBar(text: String, onClick: () -> Unit) {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, palette.c4, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.c5)
    }
}

@Composable
private fun Mono(text: String) {
    Text(
        text,
        style = MonoStyle.copy(fontSize = 11.sp, lineHeight = 15.sp),
        color = AgentTheme.palette.c5,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
    )
}
