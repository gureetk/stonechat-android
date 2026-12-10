/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

import ca.gureet.stonechat.features.networks.impl.discovery.isUnsafePathSegment
import ca.gureet.stonechat.features.networks.impl.discovery.sanitizeBridgeUrl
import ca.gureet.stonechat.features.networks.impl.http.awaitAnswer
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "StonechatBridges"
private val JSON_MEDIA_TYPE = "application/json".toMediaType()

/** The calls the login screens and the Networks screen make. [ProvisioningClient] in the app, a fake in tests. */
internal interface BridgeLoginApi {
    /** Starts a login. [existingLoginId] logs in again as an existing login. */
    suspend fun startLogin(bridgeUrl: String, flowId: String, existingLoginId: String? = null): BridgeResult<LoginStep>

    /** Waits for the bridge to move past a display-and-wait step. [BridgeError.TimedOut] means "call again". */
    suspend fun waitForStep(bridgeUrl: String, step: LoginStep.DisplayAndWait): BridgeResult<LoginStep>

    /**
     * M12: submits a form step: a map from field ID to value. Blocks until the bridge has the next step, which can take
     * as long as the remote network takes. [BridgeError.TimedOut] means "the answer may still come": repeat with the
     * same step, whose `txn_id` makes that safe.
     */
    suspend fun submitUserInput(bridgeUrl: String, step: LoginStep.UserInput, values: Map<String, String>): BridgeResult<LoginStep>

    /**
     * M15: submits a web sign-in's collected values, by field ID. Blocks until the bridge has the next step.
     * [BridgeError.TimedOut] means "the answer may still come": repeat with the same step.
     */
    suspend fun submitCookies(bridgeUrl: String, step: LoginStep.Cookies, values: Map<String, String>): BridgeResult<LoginStep>

    /** M12: goes back one step, without ending the login. Answers with the step to show now. */
    suspend fun cancelStep(bridgeUrl: String, step: LoginStep): BridgeResult<LoginStep>

    /** Ends a login process. */
    suspend fun cancelLogin(bridgeUrl: String, loginProcessId: String): BridgeResult<Unit>

    /** Logs out of one login. */
    suspend fun logout(bridgeUrl: String, loginId: String): BridgeResult<Unit>
}

/** Gives the user's current Matrix access token. Read for every call, because the token can rotate. */
internal fun interface AccessTokenProvider {
    suspend fun accessToken(): String?
}

internal enum class ApiVersion(val path: String) { V4("v4"), V3("v3") }

/**
 * Talks to bridgev2 bridges through their provisioning API, `<bridge URL>/_matrix/provision/`.
 *
 * Every call carries the user's Matrix token as a bearer token and the query parameter `user_id`.
 * Calls that exist in v4 try v4 first and fall back to v3 when the bridge has no v4; the answer is
 * remembered per bridge for the life of this client. Nothing is logged except the call's name,
 * the bridge host, the HTTP status and the `errcode`.
 *
 * [bridgeUrl] arguments must come from [ca.gureet.stonechat.features.networks.impl.discovery.BridgeDiscovery].
 * The client checks them again before it reads the token: a URL that [isDiscovered] does not accept (in production,
 * one the homeserver has not listed in this run), an `http://` URL (unless [allowCleartext]), user info, a query or
 * a fragment, and IDs that are empty, `.` or `..`, are refused with [BridgeError.RefusedRequest] and nothing is sent.
 */
internal class ProvisioningClient(
    private val userId: UserId,
    private val tokens: AccessTokenProvider,
    private val httpClient: OkHttpClient,
    private val waitHttpClient: OkHttpClient,
    private val allowCleartext: Boolean,
    private val isDiscovered: (String) -> Boolean,
) : BridgeLoginApi {
    private val versions = ConcurrentHashMap<String, ApiVersion>()

    /** The API version this client settled on for a bridge, or null before the first answer. */
    fun knownVersion(bridgeUrl: String): ApiVersion? = versions[versionKey(bridgeUrl)]

    /** The same bridge written with or without a trailing slash shares one remembered version. */
    private fun versionKey(bridgeUrl: String) = sanitizeBridgeUrl(bridgeUrl, allowCleartext) ?: bridgeUrl

    suspend fun whoami(bridgeUrl: String): BridgeResult<Whoami> = versioned(bridgeUrl) { version ->
        // Validated inside, so that a malformed answer does not settle the API version.
        execute(bridgeUrl, "whoami", "GET", listOf(version.path, "whoami"), deserializer = WhoamiDto.serializer())
            .validate { it.isUsable() }
    }.map { it.toWhoami() }

    /**
     * `whoami` on an address the user typed in and confirmed, before it is allowed to receive the token like a listed
     * bridge. [ca.gureet.stonechat.features.networks.impl.manual.ManualBridges.add] uses it, so that an unchecked
     * address never enters the session's list of allowed bridges, even for the length of the check. https only,
     * whatever [allowCleartext] says; the other checks on the URL still apply.
     */
    suspend fun probeWhoami(bridgeUrl: String): BridgeResult<Whoami> = versioned(bridgeUrl) { version ->
        execute(bridgeUrl, "whoami", "GET", listOf(version.path, "whoami"), deserializer = WhoamiDto.serializer(), unlisted = true)
            .validate { it.isUsable() }
    }.map { it.toWhoami() }

    suspend fun loginFlows(bridgeUrl: String) = versioned(bridgeUrl) { version ->
        execute(bridgeUrl, "login/flows", "GET", listOf(version.path, "login", "flows"), deserializer = LoginFlowsDto.serializer())
            .validate { dto -> dto.flows.all { it.id.isNotBlank() } }
    }.map { dto -> dto.flows.map { it.toLoginFlow() } }

    /** The IDs of the user's logins on the bridge. Only in v3. */
    suspend fun logins(bridgeUrl: String): BridgeResult<List<String>> =
        execute(bridgeUrl, "logins", "GET", listOf(ApiVersion.V3.path, "logins"), deserializer = LoginIdsDto.serializer())
            .validate { dto -> dto.loginIds.all { it.isNotBlank() } }
            .map { it.loginIds }

    /**
     * Starts a login with a flow from [loginFlows]. [existingLoginId] logs in again as an existing login.
     * Announces [STONECHAT_CLIENT_CAPABILITIES] (M15: `webview_third_party_cookies`).
     */
    override suspend fun startLogin(bridgeUrl: String, flowId: String, existingLoginId: String?): BridgeResult<LoginStep> {
        val body = JsonObject(mapOf("client_capabilities" to JsonArray(STONECHAT_CLIENT_CAPABILITIES.map { JsonPrimitive(it) })))
        return versioned(bridgeUrl) { version ->
            execute(
                bridgeUrl = bridgeUrl,
                operation = "login/start",
                method = "POST",
                segments = listOf(version.path, "login", "start", flowId),
                query = listOfNotNull(existingLoginId?.let { "login_id" to it }),
                body = body.toString(),
                deserializer = LoginStepDto.serializer(),
            ).validate { it.isUsable() }
        }.map { it.toLoginStep() }
    }

    /**
     * Submits a [LoginStep.UserInput] step: a map from field ID to value. M12: on the wait client, because the bridge
     * answers only once the remote network has (a phone code for Telegram can be slow).
     */
    override suspend fun submitUserInput(bridgeUrl: String, step: LoginStep.UserInput, values: Map<String, String>): BridgeResult<LoginStep> =
        submitStep(bridgeUrl, step, "user_input", values.toJsonBody(), wait = true)

    /**
     * M15: submits a [LoginStep.Cookies] step: a map from field **ID** to value (mautrix-go's `SubmitCookies`). On the
     * wait client, like a form: the bridge signs in to the network before it answers.
     */
    override suspend fun submitCookies(bridgeUrl: String, step: LoginStep.Cookies, values: Map<String, String>): BridgeResult<LoginStep> =
        submitStep(bridgeUrl, step, "cookies", values.toJsonBody(), wait = true)

    /**
     * Waits for the bridge to move past a [LoginStep.DisplayAndWait] step. Blocks until the person has acted,
     * up to the wait client's read timeout. [BridgeError.TimedOut] means "call again with the same step":
     * the step's `txn_id` makes that safe. Cancel the coroutine to stop waiting.
     */
    override suspend fun waitForStep(bridgeUrl: String, step: LoginStep.DisplayAndWait): BridgeResult<LoginStep> =
        submitStep(bridgeUrl, step, "display_and_wait", body = null, wait = true)

    /** Goes back one step, without cancelling the login. Answers with the step to show now. M12: on the wait client too. */
    override suspend fun cancelStep(bridgeUrl: String, step: LoginStep): BridgeResult<LoginStep> =
        submitStep(bridgeUrl, step, "cancel", body = null, wait = true)

    /** Cancels a whole login process. Only in v3. */
    override suspend fun cancelLogin(bridgeUrl: String, loginProcessId: String): BridgeResult<Unit> = execute(
        bridgeUrl = bridgeUrl,
        operation = "login/cancel",
        method = "POST",
        segments = listOf(ApiVersion.V3.path, "login", "cancel", loginProcessId),
        body = "",
        deserializer = null,
    )

    /** Logs out of one login, or of all with `all`. Only in v3. */
    override suspend fun logout(bridgeUrl: String, loginId: String): BridgeResult<Unit> = execute(
        bridgeUrl = bridgeUrl,
        operation = "logout",
        method = "POST",
        segments = listOf(ApiVersion.V3.path, "logout", loginId),
        body = "",
        deserializer = null,
    )

    private suspend fun submitStep(
        bridgeUrl: String,
        step: LoginStep,
        type: String,
        body: String?,
        wait: Boolean = false,
    ): BridgeResult<LoginStep> = versioned(bridgeUrl) { version ->
        execute(
            bridgeUrl = bridgeUrl,
            operation = "login/step/$type",
            method = "POST",
            segments = listOf(version.path, "login", "step", step.loginId, step.stepId, type),
            query = listOfNotNull(step.txnId?.let { "txn_id" to it }),
            body = body ?: "",
            deserializer = LoginStepDto.serializer(),
            wait = wait,
        ).validate { it.isUsable() }
    }.map { it.toLoginStep() }

    private suspend fun <T> versioned(bridgeUrl: String, block: suspend (ApiVersion) -> BridgeResult<T>): BridgeResult<T> {
        val key = versionKey(bridgeUrl)
        versions[key]?.let { return block(it) }
        val v4 = block(ApiVersion.V4)
        if (v4 is BridgeResult.Success) {
            versions[key] = ApiVersion.V4
            return v4
        }
        if ((v4 as BridgeResult.Failure).error != BridgeError.NotSupported) {
            // The bridge's auth runs before its routing, so an error here does not tell which version it has.
            return v4
        }
        val v3 = block(ApiVersion.V3)
        if (v3 is BridgeResult.Success) versions[key] = ApiVersion.V3
        return v3
    }

    /** [deserializer] null means the answer's body is ignored. */
    private suspend fun <T> execute(
        bridgeUrl: String,
        operation: String,
        method: String,
        segments: List<String>,
        query: List<Pair<String, String>> = emptyList(),
        body: String? = null,
        deserializer: DeserializationStrategy<T>?,
        wait: Boolean = false,
        /** Only for [probeWhoami]: an https bridge the user confirmed but that is not allowed yet. */
        unlisted: Boolean = false,
    ): BridgeResult<T> {
        val url = buildUrl(bridgeUrl, segments, query, unlisted)
        if (url == null) {
            Timber.tag(TAG).w("$operation: refused: unsafe bridge URL or ID, or a bridge the homeserver does not list")
            return BridgeResult.Failure(BridgeError.RefusedRequest)
        }
        var retriedToken = false
        while (true) {
            val request = try {
                val token = tokens.accessToken()
                if (token.isNullOrBlank()) return BridgeResult.Failure(BridgeError.Unauthorised)
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .header("Accept", "application/json")
                    .method(method, body?.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // A token that cannot be read, or that is not a valid header value. Never log the token itself.
                Timber.tag(TAG).w("$operation: no usable token (${e.javaClass.simpleName})")
                return BridgeResult.Failure(BridgeError.Unauthorised)
            }
            val (status, text) = try {
                (if (wait) waitHttpClient else httpClient).newCall(request).awaitAnswer().let { it.code to it.body }
            } catch (e: CancellationException) {
                throw e
            } catch (e: InterruptedIOException) {
                Timber.tag(TAG).d("$operation ${url.host}: timed out")
                return BridgeResult.Failure(BridgeError.TimedOut)
            } catch (e: IOException) {
                Timber.tag(TAG).d("$operation ${url.host}: ${e.javaClass.simpleName}")
                return BridgeResult.Failure(BridgeError.Unreachable)
            }
            if (status in 200..299) {
                Timber.tag(TAG).d("$operation ${url.host}: HTTP $status")
                return decode(text, deserializer)
            }
            val error = parseError(text)
            Timber.tag(TAG).d("$operation ${url.host}: HTTP $status ${error?.errcode.orEmpty()}")
            if (error?.errcode == "M_UNKNOWN_TOKEN" && !retriedToken) {
                // The token may have rotated since it was read. Read it again and try once more.
                retriedToken = true
                continue
            }
            // A proxy in front of the bridge may give up on a long wait before the bridge does (nginx at 60 s,
            // Cloudflare at 100 s). For a wait, that is a timeout: call again with the same step.
            if (wait && error?.errcode == null && (status == 408 || status == 504)) return BridgeResult.Failure(BridgeError.TimedOut)
            return BridgeResult.Failure(mapBridgeError(status, error))
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> decode(text: String, deserializer: DeserializationStrategy<T>?): BridgeResult<T> {
        if (deserializer == null) return BridgeResult.Success(Unit as T)
        return try {
            BridgeResult.Success(BridgeJson.decodeFromString(deserializer, text))
        } catch (e: SerializationException) {
            BridgeResult.Failure(BridgeError.MalformedAnswer)
        } catch (e: IllegalArgumentException) {
            BridgeResult.Failure(BridgeError.MalformedAnswer)
        }
    }

    private fun parseError(text: String): ErrorDto? = try {
        BridgeJson.decodeFromString(ErrorDto.serializer(), text)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun buildUrl(bridgeUrl: String, segments: List<String>, query: List<Pair<String, String>>, unlisted: Boolean): HttpUrl? {
        val sanitized = sanitizeBridgeUrl(bridgeUrl, allowCleartext = allowCleartext && !unlisted) ?: return null
        if (!unlisted && !isDiscovered(sanitized)) return null
        if (segments.any { isUnsafePathSegment(it) }) return null
        val base = sanitized.toHttpUrlOrNull() ?: return null
        return base.newBuilder()
            .apply {
                // Drop the empty last segment of a base URL that ends at the host or with a slash.
                if (base.pathSegments.lastOrNull() == "") removePathSegment(base.pathSegments.size - 1)
                addPathSegment("_matrix")
                addPathSegment("provision")
                segments.forEach { addPathSegment(it) }
                query.forEach { (name, value) -> addQueryParameter(name, value) }
                addQueryParameter("user_id", userId.value)
            }
            .build()
    }
}

/** A success answer that lacks what the API requires is a malformed answer, so that callers keep what they knew. */
private inline fun <T> BridgeResult<T>.validate(isUsable: (T) -> Boolean): BridgeResult<T> =
    if (this is BridgeResult.Success && !isUsable(value)) BridgeResult.Failure(BridgeError.MalformedAnswer) else this

// bridgev2 always sends a valid bot user ID, and room IDs that are absent, empty or valid. Anything else is a broken
// answer, and must not replace what the registry knew.
private fun WhoamiDto.isUsable() = network != null &&
    MatrixPatterns.isUserId(bridgeBot) &&
    (managementRoom.isNullOrEmpty() || MatrixPatterns.isRoomId(managementRoom)) &&
    logins.all { it.id.isNotBlank() && (it.spaceRoom.isNullOrEmpty() || MatrixPatterns.isRoomId(it.spaceRoom)) }

private fun LoginStepDto.isUsable() = loginId.isNotBlank() && type.isNotBlank() && stepId.isNotBlank()

private fun Map<String, String>.toJsonBody(): String = JsonObject(mapValues { JsonPrimitive(it.value) }).toString()
