/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import ca.gureet.stonechat.features.networks.impl.client.InitialCookie
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * M15: the scripts the web sign-in runs in the page and the messages they post back (brief, decision 2 and Part 5).
 * Pure Kotlin, so the text and the parsing are unit-tested.
 *
 * Every script reports through one object, [LISTENER_NAME], which `WebViewCompat.addWebMessageListener` creates only in
 * frames of the login page's own origin. A script run anywhere else finds no such object and reports nothing.
 */
internal object WebScripts {
    /** The name of the message listener's object in the page. */
    const val LISTENER_NAME = "stonechatLogin"

    /** The largest message taken from the page (64 KiB); a bigger one is dropped whole. */
    const val MAX_MESSAGE_LENGTH = 64 * 1024

    /** What the wrappers below return when the page parsed and ran them. Anything else means the text did not parse. */
    const val RAN_MARKER = "stonechat-ran"

    enum class Kind { LOCAL_STORAGE, EXTRACT, EXTRACT_FAILED }

    /** A message from the page: its kind and its string values. */
    data class Message(val kind: Kind, val values: Map<String, String>) {
        override fun toString() = "Message(kind=$kind, keys=${values.keys})"
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** Reads the local-storage [keys] and posts the ones that are set. */
    fun localStorage(keys: Collection<String>): String {
        val list = keys.joinToString(",", prefix = "[", postfix = "]") { JsonPrimitive(it).toString() }
        return """
            (function () {
              try {
                var keys = $list, out = {};
                for (var i = 0; i < keys.length; i++) {
                  var v = window.localStorage.getItem(keys[i]);
                  if (typeof v === "string" && v.length > 0) out[keys[i]] = v;
                }
                $LISTENER_NAME.postMessage(JSON.stringify({ kind: "local_storage", values: out }));
              } catch (e) {}
              return "$RAN_MARKER";
            })();
        """.trimIndent()
    }

    /**
     * Runs the bridge's `extract_js` and posts what it gives: string values only. M15 audit (Neon 11): no `eval`, and the
     * snippet never runs inside this wrapper's own function, so it cannot see or replace `post`, `done` or `fail`.
     *
     * - [asBody] false: the snippet is an expression, returned from a function of its own (`function () { return (…) }`).
     * - [asBody] true, for a snippet that is not an expression (statements, a `return`): it becomes the body of
     *   `new Function(snippet)`. A page whose content security policy forbids `eval` also forbids this form.
     *
     * Either way, a result that is a function (an arrow function the bridge wrote) is called, and a promise is awaited.
     * The snippet's function is made outside the wrapper, in the page's global scope, and passed in as `run`.
     */
    fun extract(snippet: String, asBody: Boolean): String {
        val run = if (asBody) "new Function(${JsonPrimitive(snippet)})" else "function () {\nreturn (\n$snippet\n);\n}"
        val wrapper = """
            (function (run) {
              var post = function (kind, values) {
                try { $LISTENER_NAME.postMessage(JSON.stringify({ kind: kind, values: values })); } catch (e) {}
              };
              var done = function (r) {
                var out = {};
                if (r && typeof r === "object") {
                  for (var k in r) {
                    if (Object.prototype.hasOwnProperty.call(r, k) && typeof r[k] === "string") out[k] = r[k];
                  }
                }
                post("extract", out);
              };
              var fail = function () { post("extract_failed", {}); };
              try {
                var r = run();
                if (typeof r === "function") r = r();
                Promise.resolve(r).then(done, fail);
              } catch (e) { fail(); }
              return "$RAN_MARKER";
            })(
        """.trimIndent()
        // The snippet goes in after trimIndent, so its own lines neither change nor are changed by the indentation.
        return wrapper + run + ");"
    }

    /** True when `evaluateJavascript` answered with [RAN_MARKER], as a JSON string. */
    fun ran(evaluateResult: String?): Boolean = evaluateResult == "\"$RAN_MARKER\""

    /** A message posted by one of the scripts above, or null for anything else (wrong shape, too big, not strings). */
    fun parseMessage(data: String?): Message? {
        if (data == null || data.length > MAX_MESSAGE_LENGTH) return null
        val obj = try {
            json.parseToJsonElement(data).jsonObject
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            return null
        }
        val kind = when ((obj["kind"] as? JsonPrimitive)?.takeIf { it.isString }?.content) {
            "local_storage" -> Kind.LOCAL_STORAGE
            "extract" -> Kind.EXTRACT
            "extract_failed" -> Kind.EXTRACT_FAILED
            else -> return null
        }
        val values = (obj["values"] as? JsonObject) ?: return null
        val strings = values.mapNotNull { (key, value) ->
            val primitive = value as? JsonPrimitive ?: return@mapNotNull null
            if (!primitive.isString) return@mapNotNull null
            key to primitive.jsonPrimitive.content
        }.toMap()
        return Message(kind, strings)
    }

    /**
     * The origin rule for the message listener and `init_js`: `scheme://host` and the port when it is not the scheme's
     * default. Null for an address with no usable origin.
     */
    fun originOf(url: String): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (':' in parsed.host) return null
        val defaultPort = if (parsed.scheme == "https") 443 else 80
        val port = if (parsed.port == defaultPort) "" else ":${parsed.port}"
        return "${parsed.scheme}://${parsed.host}$port"
    }

    /**
     * Where and how to set an initial cookie with `CookieManager.setCookie(url, value)`: the URL of its domain and path,
     * and the `Set-Cookie` text. Null when the cookie cannot be set safely: a name or value that would add attributes, a
     * domain that is not a host name, or (M15 audit, Neon 4) a domain outside the login page's own site. The domain must
     * be the login host, or a parent of it inside its registrable domain ([LoginSite.allowsCookieDomain]): never an
     * unrelated site and never a public suffix. The rig's hosts get `http` and no `Domain` attribute in debug builds.
     */
    fun initialCookie(cookie: InitialCookie, site: LoginSite?, isDebug: Boolean): Pair<String, String>? {
        val domain = cookie.domain.trim().trimStart('.').trimEnd('.').lowercase()
        if (domain.isEmpty() || cookie.name.isEmpty()) return null
        if (site == null || !site.allowsCookieDomain(domain)) return null
        if (!cookie.name.isSafeCookieText(allowEquals = false) || !cookie.value.isSafeCookieText(allowEquals = true)) return null
        if (!cookie.path.startsWith("/") || !cookie.path.isSafeCookieText(allowEquals = false)) return null
        val isRigHost = isDebug && domain in UrlPolicy.DEBUG_RIG_HOSTS
        if (!isRigHost && UrlPolicy.isIpAddress(domain)) return null
        val url = "${if (isRigHost) "http" else "https"}://$domain${cookie.path}"
        if (UrlPolicy.check(url, isDebug) !is UrlPolicy.Decision.Allowed) return null
        val text = buildString {
            append(cookie.name).append('=').append(cookie.value)
            if (!isRigHost) append("; Domain=").append(domain)
            append("; Path=").append(cookie.path)
            if (cookie.secure) append("; Secure")
            if (cookie.httpOnly) append("; HttpOnly")
        }
        return url to text
    }

    private fun String.isSafeCookieText(allowEquals: Boolean) = none {
        it == ';' || it < ' ' || it == '\u007f' || (!allowEquals && it == '=')
    }
}

/**
 * M15: the user agent of the sign-in page (brief, Part 5). Pure, for tests.
 *
 * - `native` (which "takes precedence over other hints"), or no hint and no string: the web view's own ([Choice.NATIVE]).
 * - A `user_agent` string from the bridge, when there is no `native` hint, it has no control character and is shorter
 *   than [MAX_BRIDGE_USER_AGENT] characters: that string ([Choice.BRIDGE]).
 * - Otherwise `desktop`: the web view's own with its Android part and the "Mobile" token replaced by a desktop
 *   Chrome's, with the same Chrome version ([Choice.DESKTOP]); the web view's own if no Chrome version is in it.
 */
internal object UserAgents {
    const val MAX_BRIDGE_USER_AGENT = 512

    enum class Choice { NATIVE, BRIDGE, DESKTOP }

    private val CHROME_VERSION = Regex("""Chrome/([0-9][0-9.]*)""")

    fun choose(hints: List<String>, bridgeUserAgent: String?, webViewUserAgent: String): Pair<Choice, String> {
        if ("native" in hints) return Choice.NATIVE to webViewUserAgent
        if (bridgeUserAgent != null && bridgeUserAgent.isNotBlank() && bridgeUserAgent.length < MAX_BRIDGE_USER_AGENT &&
            bridgeUserAgent.none { it < ' ' || it == '\u007f' }
        ) {
            return Choice.BRIDGE to bridgeUserAgent
        }
        if ("desktop" in hints) {
            desktop(webViewUserAgent)?.let { return Choice.DESKTOP to it }
        }
        return Choice.NATIVE to webViewUserAgent
    }

    /** A desktop Chrome user agent of the same Chrome version, or null when [webViewUserAgent] names none. */
    fun desktop(webViewUserAgent: String): String? {
        val version = CHROME_VERSION.find(webViewUserAgent)?.groupValues?.get(1) ?: return null
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$version Safari/537.36"
    }
}
