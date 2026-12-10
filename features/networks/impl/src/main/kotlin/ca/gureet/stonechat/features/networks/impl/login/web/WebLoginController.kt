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
import android.webkit.RenderProcessGoneDetail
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
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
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
 * blocked one is not loaded, or is stopped and the page goes back, and the screen shows a notice ([WebNavigation]).
 * Whether Chromium passes every hop of a server redirect chain through `shouldInterceptRequest` is not documented; the
 * `onPageStarted` check is what catches a redirect that ends on a blocked address.
 *
 * The decisions are in [WebLoginRules] and [WebNavigation], which are unit-tested; this class wires them to the view.
 * M15 audit S1: the page is set up inside a guard, because the web view calls it makes (`setProfile`, the user agent, the
 * origin rules) can throw, and the first time they ran on a real web view was a person's phone. A failure shows "The page
 * could not be loaded" and logs the exception's class, not the app's end.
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
    private val rules = WebLoginRules(step, collector, page.features, page.isDebug)
    private val navigation = WebNavigation(page.isDebug)
    private val origin: String? = rules.loginOrigin
    private val localStorageKeys: Set<String> = rules.localStorageKeys
    private val canExtract = step.canRunExtractJs(page.features)

    private var webView: WebView? = null
    private var session: WebSessionScope? = null
    private var cookieManager: CookieManager? = null
    private var listenerAdded = false
    private var extractAsBody = false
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
        val scope = WebSessionScope(
            storeFactory(context.applicationContext),
            useProfile = page.features.multiProfile,
            closing = ClosingWipes.shared,
        )
        session = scope
        try {
            scope.open(
                onReady = { profileName -> if (!released) prepareAndLoad(created, profileName) },
                onFailed = {
                    // The earlier sign-in's data may still be there: the page is not loaded.
                    Timber.tag(TAG).w("web session could not be wiped; the page is not loaded")
                    loadFailed = true
                },
            )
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

    /**
     * Reads every source once more now: cookies at once (from each source's domain and the login URL, never from the
     * page shown, M15 audit, Neon 7), local storage through its message.
     */
    fun collectNow() {
        val view = webView ?: return
        val manager = cookieManager ?: return
        // M15 audit S3: the local-storage reader runs only on the login page's own origin, like the listener.
        val scriptsAllowed = rules.runsScriptsOn(view.url)
        collect {
            var changed = false
            for (url in rules.cookieReadUrls) changed = collector.onCookies(url, manager.getCookie(url)) || changed
            changed
        }
        if (scriptsAllowed && listenerAdded && localStorageKeys.isNotEmpty()) {
            view.evaluateJavascript(WebScripts.localStorage(localStorageKeys), null)
        }
    }

    /**
     * Ends the page: stops it, clears what the view holds, destroys it, then closes the session (the profile, or the
     * default profile, is wiped again and the cookie store written to disk). Safe to call more than once.
     */
    fun release() {
        if (released) return
        released = true
        handler.removeCallbacksAndMessages(null)
        webView?.let { view ->
            try {
                view.stopLoading()
                view.clearCache(true)
                view.clearHistory()
                view.clearFormData()
                (view.parent as? ViewGroup)?.removeView(view)
                view.removeAllViews()
                view.destroy()
            } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
                // M15 audit S1: a view that fails to tear down must not stop the session's data from being wiped below.
                Timber.tag(TAG).w("web view could not be torn down: ${e.javaClass.simpleName}")
            }
        }
        webView = null
        cookieManager = null
        session?.close()
        session = null
    }

    private fun prepareAndLoad(view: WebView, profileName: String?) {
        // M15 audit S1: every web view call below can throw, and this runs from a callback with nothing above it.
        guardSetup("set-up") {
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
            Timber.tag(TAG).d(
                "web sign-in opening ${page.host}: profile=${profileName != null}, listener=$listenerAdded, extract=$canExtract, " +
                    "site=${collector.site?.registrableDomain != null}"
            )
            setInitialCookies(manager) {
                if (released) return@setInitialCookies
                guardSetup("load") {
                    view.loadUrl(step.url)
                    handler.postDelayed(poll, POLL_INTERVAL_MS)
                }
            }
        }
    }

    /**
     * M15 audit S1: runs one stage of the page's set-up; an exception ends the sign-in page the way a crashed renderer does
     * (the view is released, its data wiped, "The page could not be loaded"), with the exception's class in the log and
     * nothing else (its message could hold an address or a value).
     */
    private inline fun guardSetup(stage: String, block: () -> Unit) {
        try {
            block()
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            Timber.tag(TAG).w("web sign-in could not be set up ($stage): ${e.javaClass.simpleName}")
            loadFailed = true
            release()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(view: WebView, manager: CookieManager) {
        // A process-wide switch: only ever turned on (debug builds), never off, so other web views keep their setting.
        if (page.isDebug) WebView.setWebContentsDebuggingEnabled(true)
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
            // M15 audit D3: on, so a password manager can offer the person's saved sign-in, after it has checked the page's
            // address (the web domain the web view reports to the autofill service). It was off in the first version.
            view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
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
                WebViewCompat.WebMessageListener { _, message, sourceOrigin, isMainFrame, _ ->
                    onMessage(message.data, sourceOrigin.toString(), isMainFrame)
                },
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
        val cookies = step.initialCookies.mapNotNull { WebScripts.initialCookie(it, collector.site, page.isDebug) }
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

    private fun onMessage(data: String?, sourceOrigin: String, isMainFrame: Boolean) {
        if (released || !rules.acceptsMessage(sourceOrigin, isMainFrame)) return
        val message = WebScripts.parseMessage(data) ?: return
        // The origin the message came from (the login origin, checked above), not assumed.
        val pageOrigin = WebScripts.originOf(sourceOrigin) ?: return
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
        val asBody = extractAsBody
        view.evaluateJavascript(WebScripts.extract(snippet, asBody)) { result ->
            if (released) return@evaluateJavascript
            val ran = WebScripts.ran(result)
            if (!ran && !asBody) {
                // Not an expression (statements, a `return`): run it as a function body from now on.
                extractAsBody = true
                Timber.tag(TAG).d("extract_js did not parse as an expression; trying a function body")
                runExtract(view)
            } else {
                Timber.tag(TAG).d("extract_js ran=$ran as ${if (asBody) "function body" else "expression"}")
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

    private fun isAllowed(url: String) = rules.isAllowed(url)

    private fun onMainFrameAddress(url: String) {
        val allowed = isAllowed(url)
        collect {
            var changed = false
            // M15 audit S6: only while the main frame is on the login site; another site's page cannot supply this value.
            if (rules.readsRedirects && RedirectCapture.counts(url, isForMainFrame = true)) {
                changed = collector.onRedirect(url, allowedByPolicy = allowed)
            }
            if (allowed) changed = collector.onPageUrl(url) || changed
            changed
        }
    }

    private fun publishNotice() {
        blockedNotice = navigation.blockedNotice
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (released) return true
            if (!request.isForMainFrame) return false
            val url = request.url.toString()
            // Offered even when blocked: a source with its own regex may want an app address (RedirectCapture).
            onMainFrameAddress(url)
            val blocked = navigation.onNavigationRequest(url)
            if (blocked) Timber.tag(TAG).d("web sign-in blocked a navigation")
            publishNotice()
            return blocked
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            // A background thread: nothing here touches the collector or the screen directly.
            val url = request.url.toString()
            if (request.isForMainFrame && !isAllowed(url)) {
                handler.post {
                    if (released) return@post
                    navigation.onBlockedRequest()
                    publishNotice()
                }
                return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            // M15 audit (Neon 5): only requests to the login site; the collector checks again on the main thread.
            if (rules.readsHeadersOf(url)) {
                val names = collector.headerNames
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
            // Before the address is offered: a page that starts on the login site may supply values from now on.
            rules.onMainFrameAt(url)
            onMainFrameAddress(url)
            val start = navigation.onPageStarted(url)
            publishNotice()
            when (start) {
                WebNavigation.PageStart.StopAndGoBack -> {
                    // A server redirect, or a form post, that reached a blocked address: stop it and stay where we were.
                    Timber.tag(TAG).d("web sign-in stopped a page it does not allow")
                    view.stopLoading()
                    if (view.canGoBack()) view.goBack()
                }
                is WebNavigation.PageStart.Show -> {
                    host = start.host
                    loadFailed = false
                }
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (released) return
            navigation.hostOf(url)?.let { host = it }
            rules.onMainFrameAt(url)
            // A single-page app changes its address with `history.pushState`: that can match `wait_for_url_pattern`.
            onMainFrameAddress(url)
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (released || !isAllowed(url)) return
            collectNow()
            // M15 audit S3: the bridge's script runs only on the login page's own origin, never on a site the page led to.
            if (rules.runsScriptsOn(url)) runExtract(view)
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

        /**
         * M15 audit (Neon 10): the page's renderer crashed or was killed. Without this the whole app is killed. The view
         * cannot be used again: it is released (the session's data wiped) and the screen says the page failed.
         */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            Timber.tag(TAG).w("web sign-in renderer gone (crash=${detail.didCrash()})")
            if (!released) {
                loadFailed = true
                release()
            }
            return true
        }
    }

    private class ChromeClient : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) = request.deny()

        override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
            callback?.invoke(origin, false, false)
        }

        // No file chooser: the request is answered at once with nothing, so the page does not wait for an answer.
        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?,
        ): Boolean {
            filePathCallback?.onReceiveValue(null)
            return true
        }

        // The page's console can hold anything, values included: not logged.
        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
    }

    companion object {
        /** How often cookies and local storage are read while the page is up (brief, Part 5). */
        const val POLL_INTERVAL_MS = 2_000L
    }
}

/**
 * M15b: [WebSessionStore] on Android: `ProfileStore` for profiles, the app-wide singletons for the default profile.
 * M15 audit (Neon 2, 3): a profile is deleted without loading it first, the wipe uses `WebStorageCompat.deleteBrowsingData`
 * where the web view has it (it also removes service workers, Cache Storage and the network cache), and the cookie store
 * is written to disk once the cookies are gone.
 */
internal class AndroidWebSessionStore(private val context: Context) : WebSessionStore {
    private val handler = Handler(Looper.getMainLooper())

    override fun profileNames(): List<String> = try {
        ProfileStore.getInstance().getAllProfileNames()
    } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
        Timber.tag(TAG).w("web profiles could not be listed: ${e.javaClass.simpleName}")
        emptyList()
    }

    override fun createProfile(name: String) {
        ProfileStore.getInstance().getOrCreateProfile(name)
    }

    override fun deleteProfile(name: String): Boolean = try {
        // Not `getProfile` first: that loads the profile, and Chromium refuses to delete a loaded profile.
        ProfileStore.getInstance().deleteProfile(name)
        true
    } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
        Timber.tag(TAG).w("web profile not deleted: ${e.javaClass.simpleName}")
        false
    }

    override fun wipeProfile(profileName: String?, done: (Boolean) -> Unit) {
        // M15 audit S4: [done] is called once, whatever happens: a callback from the web view that never comes counts as a
        // failed wipe after [WIPE_TIMEOUT_MS], so the next sign-in's page does not wait for it for ever.
        val answer = WipeAnswer(handler, done)
        handler.postDelayed(answer, WIPE_TIMEOUT_MS)
        val finish = { ok: Boolean ->
            handler.post { answer.answer(ok) }
            Unit
        }
        try {
            val storage: WebStorage
            val cookies: CookieManager
            if (profileName == null) {
                storage = WebStorage.getInstance()
                cookies = CookieManager.getInstance()
                GeolocationPermissions.getInstance().clearAll()
                val database = WebViewDatabase.getInstance(context)
                database.clearHttpAuthUsernamePassword()
                @Suppress("DEPRECATION")
                database.clearFormData()
            } else {
                val profile = ProfileStore.getInstance().getProfile(profileName)
                if (profile == null) {
                    finish(true)
                    return
                }
                storage = profile.webStorage
                cookies = profile.cookieManager
                profile.geolocationPermissions.clearAll()
            }
            storage.deleteAllData()
            val removeCookies = {
                guarded(finish) {
                    cookies.removeAllCookies {
                        guarded(finish) {
                            cookies.flush()
                            finish(true)
                        }
                    }
                }
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
                WebStorageCompat.deleteBrowsingData(storage) { removeCookies() }
            } else {
                removeCookies()
            }
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            Timber.tag(TAG).w("web data could not be wiped: ${e.javaClass.simpleName}")
            finish(false)
        }
    }

    private fun guarded(finish: (Boolean) -> Unit, block: () -> Unit) {
        try {
            block()
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            Timber.tag(TAG).w("web data could not be wiped: ${e.javaClass.simpleName}")
            finish(false)
        }
    }

    /** Passes on the first answer of one wipe (or the timeout's) and ignores the rest. Main thread only. */
    private class WipeAnswer(private val handler: Handler, private val done: (Boolean) -> Unit) : Runnable {
        private var answered = false

        fun answer(ok: Boolean) {
            if (answered) return
            answered = true
            handler.removeCallbacks(this)
            done(ok)
        }

        override fun run() {
            Timber.tag(TAG).w("web data wipe did not finish in time; counted as failed")
            answer(false)
        }
    }

    private companion object {
        /** How long a wipe may take before it counts as failed. */
        const val WIPE_TIMEOUT_MS = 15_000L
    }
}
