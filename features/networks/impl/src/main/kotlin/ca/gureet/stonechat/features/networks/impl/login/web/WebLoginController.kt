/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import timber.log.Timber
import java.io.ByteArrayInputStream

private const val TAG = "StonechatWebLogin"

/**
 * M15b: the isolated web view of one sign-in step (brief, Parts 5 and 6), and what it has collected so far.
 *
 * The values leave the page only through fixed paths (decision 2): cookies read with the profile's `CookieManager`,
 * local storage and the `extract_js` result posted to a message listener that exists only in main frames of the login
 * page's own origin, request headers read (never changed) in `shouldInterceptRequest`, and the addresses of main-frame
 * navigations. There is no `addJavascriptInterface`.
 *
 * Every main-frame address is checked against [UrlPolicy] three times: before a navigation (`shouldOverrideUrlLoading`,
 * which also sees `intent:` and app schemes), when its request is made (`shouldInterceptRequest`, which also sees form
 * posts, which the first does not), and when the page starts (`onPageStarted`, which also sees server redirects). A
 * blocked one is not loaded, or is stopped and the page goes back, and the screen shows a notice.
 *
 * Main thread only, except `shouldInterceptRequest`, which posts to it. Nothing here logs a value, a cookie, a script,
 * a script's result or an address beyond its host.
 */
internal class WebLoginController(
    private val page: WebLoginPage,
    private val collector: CookieLoginCollector,
    private val storeFactory: (Context) -> WebSessionStore = ::AndroidWebSessionStore,
) {
    /** The host of the page shown, for the host bar (decision 9). */
    var host by mutableStateOf(page.host)
        private set

    /** The page tried to open an address the policy blocks. Cleared by the next allowed navigation. */
    var blockedNotice by mutableStateOf(false)
        private set

    /** The main page could not be loaded. */
    var loadFailed by mutableStateOf(false)
        private set

    /** What the collector has, published after every change. */
    var collected by mutableStateOf(collector.state)
        private set

    /** The collector's change counter, for the settle before an automatic submit. */
    var version by mutableIntStateOf(collector.version)
        private set

    private val step = page.step
    private val handler = Handler(Looper.getMainLooper())
    private val origin: String? = WebScripts.originOf(step.url)
    private val localStorageKeys: Set<String> = step.fields.flatMap { it.sources }
        .filter { it.type == CookieSourceType.LOCAL_STORAGE && it.isCollectable(page.features) }
        .map { it.name }
        .toSet()
    private val canExtract = step.canRunExtractJs(page.features)

    /** The address each cookie source's domain is read from: `https://<domain>/`, or `http` for the rig in debug. */
    private val cookieDomainUrls: List<String> = step.fields.flatMap { it.sources }
        .filter { it.type == CookieSourceType.COOKIE && it.isCollectable(page.features) }
        .mapNotNull { it.cookieDomain?.trim()?.trimStart('.')?.lowercase()?.takeIf(String::isNotEmpty) }
        .distinct()
        .map { domain -> "${if (page.isDebug && domain in UrlPolicy.DEBUG_RIG_HOSTS) "http" else "https"}://$domain/" }
        .filter { UrlPolicy.check(it, page.isDebug) is UrlPolicy.Decision.Allowed }

    private var webView: WebView? = null
    private var session: WebSessionScope? = null
    private var cookieManager: CookieManager? = null
    private var listenerAdded = false
    private var extractAsEval = false
    private var released = false

    private val poll = object : Runnable {
        override fun run() {
            if (released) return
            collectNow()
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    /**
     * The web view, made on the first call. It is set up and loads the page once the session's data is ready: a new
     * profile at once, or the default profile after its wipe has finished.
     */
    fun view(context: Context): View {
        webView?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        if (released) return View(context)
        val created = try {
            WebView(context)
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            // No web view package, or one that fails to load.
            Timber.tag(TAG).w("web view could not be made: ${e.javaClass.simpleName}")
            loadFailed = true
            return View(context)
        }
        webView = created
        val scope = WebSessionScope(storeFactory(context.applicationContext), useProfile = page.features.multiProfile)
        session = scope
        try {
            scope.open { profileName -> if (!released) prepareAndLoad(created, profileName) }
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            Timber.tag(TAG).w("web session could not be opened: ${e.javaClass.simpleName}")
            loadFailed = true
        }
        return created
    }

    /** Back inside the page: true when it went back one page, false when it has no history. */
    fun goBack(): Boolean {
        val view = webView ?: return false
        if (!view.canGoBack()) return false
        view.goBack()
        return true
    }

    /** Reads every source once more now: cookies at once, local storage through its message. */
    fun collectNow() {
        val view = webView ?: return
        val manager = cookieManager ?: return
        val pageUrl = view.url
        val pageAllowed = pageUrl != null && UrlPolicy.check(pageUrl, page.isDebug) is UrlPolicy.Decision.Allowed
        collect {
            var changed = false
            for (url in cookieDomainUrls) changed = collector.onCookies(url, manager.getCookie(url)) || changed
            if (pageAllowed && pageUrl != null) changed = collector.onCookies(pageUrl, manager.getCookie(pageUrl)) || changed
            changed
        }
        if (pageAllowed && listenerAdded && localStorageKeys.isNotEmpty()) {
            view.evaluateJavascript(WebScripts.localStorage(localStorageKeys), null)
        }
    }

    /**
     * Ends the page: stops it, clears what the view holds, destroys it, then closes the session (the profile is deleted,
     * or the default profile wiped again). Safe to call more than once. `CookieManager.flush` is never called.
     */
    fun release() {
        if (released) return
        released = true
        handler.removeCallbacksAndMessages(null)
        webView?.let { view ->
            view.stopLoading()
            view.clearCache(true)
            view.clearHistory()
            view.clearFormData()
            (view.parent as? ViewGroup)?.removeView(view)
            view.removeAllViews()
            view.destroy()
        }
        webView = null
        cookieManager = null
        session?.close()
        session = null
    }

    private fun prepareAndLoad(view: WebView, profileName: String?) {
        // A profile must be set before the web view is used for anything else.
        val manager = if (profileName != null) {
            WebViewCompat.setProfile(view, profileName)
            ProfileStore.getInstance().getOrCreateProfile(profileName).cookieManager
        } else {
            // Wipe mode: the disk cache is shared with every other web view of the app.
            view.clearCache(true)
            view.clearHistory()
            CookieManager.getInstance()
        }
        cookieManager = manager
        configure(view, manager)
        Timber.tag(TAG).d("web sign-in opening ${page.host}: profile=${profileName != null}, listener=$listenerAdded, extract=$canExtract")
        setInitialCookies(manager) {
            if (released) return@setInitialCookies
            view.loadUrl(step.url)
            handler.postDelayed(poll, POLL_INTERVAL_MS)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(view: WebView, manager: CookieManager) {
        WebView.setWebContentsDebuggingEnabled(page.isDebug)
        val settings = view.settings
        settings.setJavaScriptEnabled(true)
        settings.setDomStorageEnabled(true)
        settings.setAllowFileAccess(false)
        settings.setAllowContentAccess(false)
        @Suppress("DEPRECATION")
        settings.setAllowFileAccessFromFileURLs(false)
        @Suppress("DEPRECATION")
        settings.setAllowUniversalAccessFromFileURLs(false)
        settings.setGeolocationEnabled(false)
        settings.setMediaPlaybackRequiresUserGesture(true)
        // `window.open` and `target="_blank"` load in this same view, through the same checks.
        settings.setSupportMultipleWindows(false)
        settings.setJavaScriptCanOpenWindowsAutomatically(false)
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW)
        settings.setSupportZoom(false)
        settings.setBuiltInZoomControls(false)
        settings.setDisplayZoomControls(false)
        @Suppress("DEPRECATION")
        settings.setSaveFormData(false)
        val (choice, agent) = UserAgents.choose(step.userAgentHints, step.userAgent, settings.getUserAgentString().orEmpty())
        settings.setUserAgentString(agent)
        Timber.tag(TAG).d("web sign-in user agent: $choice")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }

        manager.setAcceptCookie(true)
        // Decision 7: some sign-ins need them; the view is isolated and wiped, and the capability is announced.
        manager.setAcceptThirdPartyCookies(view, true)

        val pageOrigin = origin
        if (pageOrigin != null && page.features.webMessageListener && (localStorageKeys.isNotEmpty() || canExtract)) {
            WebViewCompat.addWebMessageListener(
                view,
                WebScripts.LISTENER_NAME,
                setOf(pageOrigin),
                WebViewCompat.WebMessageListener { _, message, _, isMainFrame, _ -> onMessage(message.data, isMainFrame) },
            )
            listenerAdded = true
        }
        val initJs = step.initJs
        if (pageOrigin != null && initJs != null && step.canRunInitJs(page.features)) {
            WebViewCompat.addDocumentStartJavaScript(view, initJs, setOf(pageOrigin))
        }

        view.setDownloadListener { _, _, _, _, _ -> }
        view.webViewClient = Client()
        view.webChromeClient = ChromeClient()
    }

    /** Sets the step's initial cookies (Part 5), then [then]. Values are never logged. */
    private fun setInitialCookies(manager: CookieManager, then: () -> Unit) {
        val cookies = step.initialCookies.mapNotNull { WebScripts.initialCookie(it, page.isDebug) }
        if (step.initialCookies.size != cookies.size) {
            Timber.tag(TAG).w("web sign-in skipped ${step.initialCookies.size - cookies.size} initial cookies")
        }
        if (cookies.isEmpty()) {
            then()
            return
        }
        var left = cookies.size
        for ((url, text) in cookies) {
            manager.setCookie(url, text) {
                left--
                if (left == 0) then()
            }
        }
    }

    private fun onMessage(data: String?, isMainFrame: Boolean) {
        if (released || !isMainFrame) return
        val message = WebScripts.parseMessage(data) ?: return
        val pageOrigin = origin ?: return
        when (message.kind) {
            WebScripts.Kind.LOCAL_STORAGE -> collect {
                var changed = false
                for ((key, value) in message.values) {
                    if (key in localStorageKeys) changed = collector.onLocalStorage(pageOrigin, key, value) || changed
                }
                changed
            }
            WebScripts.Kind.EXTRACT -> collect { collector.onExtractResult(message.values) }
            WebScripts.Kind.EXTRACT_FAILED -> Timber.tag(TAG).d("extract_js rejected")
        }
    }

    private fun runExtract(view: WebView) {
        val snippet = step.extractJs ?: return
        if (!canExtract || !listenerAdded) return
        val asEval = extractAsEval
        view.evaluateJavascript(WebScripts.extract(snippet, asEval)) { result ->
            if (released) return@evaluateJavascript
            val ran = WebScripts.ran(result)
            if (!ran && !asEval) {
                // Not an expression (statements, say): pass it to eval as a string from now on.
                extractAsEval = true
                Timber.tag(TAG).d("extract_js did not parse as an expression; trying eval")
                runExtract(view)
            } else {
                Timber.tag(TAG).d("extract_js ran=$ran as ${if (asEval) "eval" else "expression"}")
            }
        }
    }

    private fun collect(block: () -> Boolean) {
        if (released) return
        if (block()) {
            collected = collector.state
            version = collector.version
        }
    }

    private fun isAllowed(url: String) = UrlPolicy.check(url, page.isDebug) is UrlPolicy.Decision.Allowed

    /** Shown host for an allowed address, or null. */
    private fun hostOf(url: String) = (UrlPolicy.check(url, page.isDebug) as? UrlPolicy.Decision.Allowed)?.host

    private fun onMainFrameAddress(url: String) {
        collect {
            var changed = false
            if (RedirectCapture.counts(url, isForMainFrame = true)) changed = collector.onRedirect(url)
            if (isAllowed(url)) changed = collector.onPageUrl(url) || changed
            changed
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (released) return true
            if (!request.isForMainFrame) return false
            val url = request.url.toString()
            // Recorded even when blocked: a sign-in may end by handing over an app address, which is what the bridge wants.
            onMainFrameAddress(url)
            val blocked = !isAllowed(url)
            if (blocked) {
                Timber.tag(TAG).d("web sign-in blocked a navigation")
                blockedNotice = true
            } else {
                blockedNotice = false
            }
            return blocked
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            // A background thread: nothing here touches the collector or the screen directly.
            val url = request.url.toString()
            if (request.isForMainFrame && !isAllowed(url)) {
                handler.post { if (!released) blockedNotice = true }
                return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            val names = collector.headerNames
            if (names.isNotEmpty()) {
                val wanted = request.requestHeaders.orEmpty().filterKeys { it.lowercase() in names }
                if (wanted.isNotEmpty()) {
                    handler.post {
                        collect {
                            var changed = false
                            for ((name, value) in wanted) changed = collector.onRequestHeader(url, name, value) || changed
                            changed
                        }
                    }
                }
            }
            // Read only: the request goes ahead untouched.
            return null
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (released) return
            onMainFrameAddress(url)
            val shown = hostOf(url)
            if (shown == null) {
                // A server redirect, or a form post, that reached a blocked address: stop it and stay where we were.
                Timber.tag(TAG).d("web sign-in stopped a page it does not allow")
                blockedNotice = true
                view.stopLoading()
                if (view.canGoBack()) view.goBack()
                return
            }
            host = shown
            loadFailed = false
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (released) return
            hostOf(url)?.let { host = it }
            // A single-page app changes its address with `history.pushState`: that can match `wait_for_url_pattern`.
            onMainFrameAddress(url)
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (released || !isAllowed(url)) return
            collectNow()
            runExtract(view)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (released || !request.isForMainFrame) return
            if (!isAllowed(request.url.toString())) return
            Timber.tag(TAG).d("web sign-in page failed to load: ${error.errorCode}")
            loadFailed = true
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            // Never bypassed (decision 3).
            Timber.tag(TAG).d("web sign-in TLS error ${error.primaryError}")
            handler.cancel()
        }
    }

    private class ChromeClient : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) = request.deny()

        override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
            callback?.invoke(origin, false, false)
        }

        // False: the default, which opens no file chooser.
        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?,
        ): Boolean = false

        // The page's console can hold anything, values included: not logged.
        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
    }

    companion object {
        /** How often cookies and local storage are read while the page is up (brief, Part 5). */
        const val POLL_INTERVAL_MS = 2_000L
    }
}

/** M15b: [WebSessionStore] on Android: `ProfileStore` for profiles, the app-wide singletons for the wipe. */
internal class AndroidWebSessionStore(private val context: Context) : WebSessionStore {
    private val handler = Handler(Looper.getMainLooper())

    override fun leftoverProfiles(): List<String> = try {
        ProfileStore.getInstance().getAllProfileNames()
    } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
        Timber.tag(TAG).w("web profiles could not be listed: ${e.javaClass.simpleName}")
        emptyList()
    }

    override fun createProfile(name: String) {
        ProfileStore.getInstance().getOrCreateProfile(name)
    }

    override fun deleteProfile(name: String) = deleteProfile(name, attemptsLeft = PROFILE_DELETE_RETRIES)

    private fun deleteProfile(name: String, attemptsLeft: Int) {
        try {
            val store = ProfileStore.getInstance()
            store.getProfile(name)?.let { profile ->
                profile.cookieManager.removeAllCookies(null)
                profile.webStorage.deleteAllData()
            }
            store.deleteProfile(name)
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            // Still in use: a destroyed web view lets go of its profile a moment later. The next sign-in deletes leftovers.
            if (attemptsLeft > 0) {
                handler.postDelayed({ deleteProfile(name, attemptsLeft - 1) }, PROFILE_DELETE_DELAY_MS)
            } else {
                Timber.tag(TAG).w("web profile left for the next sign-in to delete: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun wipeDefault(done: () -> Unit) {
        WebStorage.getInstance().deleteAllData()
        val database = WebViewDatabase.getInstance(context)
        database.clearHttpAuthUsernamePassword()
        @Suppress("DEPRECATION")
        database.clearFormData()
        CookieManager.getInstance().removeAllCookies { handler.post { done() } }
    }

    private companion object {
        const val PROFILE_DELETE_RETRIES = 5
        const val PROFILE_DELETE_DELAY_MS = 1_000L
    }
}
