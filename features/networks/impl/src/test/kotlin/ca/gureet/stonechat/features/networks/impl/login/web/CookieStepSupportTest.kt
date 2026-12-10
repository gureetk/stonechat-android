/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import ca.gureet.stonechat.features.networks.impl.login.WebRefusalReason
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CookieStepSupportTest {
    private val cookie = aSource(CookieSourceType.COOKIE, "c")
    private val body = aSource(CookieSourceType.REQUEST_BODY, "b")
    private val special = aSource(CookieSourceType.SPECIAL, "com.example.thing")
    private val storage = aSource(CookieSourceType.LOCAL_STORAGE, "s")

    @Test
    fun `a step with collectable sources runs`() {
        assertThat(checkCookieStep(aCookieStep(aField("a", cookie)), WebFeatures.ALL, isDebug = false)).isNull()
        assertThat(checkCookieStep(aCookieStep(aField("a", cookie)), WebFeatures.NONE, isDebug = false)).isNull()
    }

    @Test
    fun `a step with no fields is refused`() {
        assertThat(checkCookieStep(aCookieStep(), WebFeatures.ALL, isDebug = false)).isEqualTo(WebRefusalReason.NO_FIELDS)
    }

    @Test
    fun `a login URL the policy blocks is refused before the page loads`() {
        for (url in listOf("http://login.example.org/", "https://192.0.2.1/", "javascript:alert(1)", "file:///x", "")) {
            assertThat(checkCookieStep(aCookieStep(aField("a", cookie), url = url), WebFeatures.ALL, isDebug = false))
                .isEqualTo(WebRefusalReason.URL_BLOCKED)
        }
        val rigStep = aCookieStep(aField("a", cookie), url = "http://localhost:29330/pages/cookies.html")
        assertThat(checkCookieStep(rigStep, WebFeatures.ALL, isDebug = true)).isNull()
        assertThat(checkCookieStep(aCookieStep(aField("a", cookie), url = "http://localhost:29330/pages/cookies.html"), WebFeatures.ALL, isDebug = false))
            .isEqualTo(WebRefusalReason.URL_BLOCKED)
    }

    @Test
    fun `a required field with only request body or special sources is refused`() {
        assertThat(checkCookieStep(aCookieStep(aField("a", body)), WebFeatures.ALL, isDebug = false)).isEqualTo(WebRefusalReason.SOURCES_NOT_COLLECTABLE)
        assertThat(checkCookieStep(aCookieStep(aField("a", special, body)), WebFeatures.ALL, isDebug = false))
            .isEqualTo(WebRefusalReason.SOURCES_NOT_COLLECTABLE)
        assertThat(checkCookieStep(aCookieStep(aField("a", aSource(CookieSourceType.UNKNOWN, "x"))), WebFeatures.ALL, isDebug = false))
            .isEqualTo(WebRefusalReason.SOURCES_NOT_COLLECTABLE)
    }

    @Test
    fun `unsupported sources beside a supported one, or on an optional field, are ignored`() {
        assertThat(checkCookieStep(aCookieStep(aField("a", body, cookie)), WebFeatures.ALL, isDebug = false)).isNull()
        assertThat(checkCookieStep(aCookieStep(aField("a", cookie), aField("b", body, required = false)), WebFeatures.ALL, isDebug = false)).isNull()
    }

    @Test
    fun `local storage needs the message listener`() {
        assertThat(checkCookieStep(aCookieStep(aField("a", storage)), WebFeatures.ALL, isDebug = false)).isNull()
        assertThat(checkCookieStep(aCookieStep(aField("a", storage)), WebFeatures.NONE, isDebug = false)).isEqualTo(WebRefusalReason.SOURCES_NOT_COLLECTABLE)
    }

    @Test
    fun `an extract script that can run may fill a field no source can`() {
        val step = aCookieStep(aField("a", body), extractJs = "({a: 'x'})")
        assertThat(checkCookieStep(step, WebFeatures.ALL, isDebug = false)).isNull()
        assertThat(checkCookieStep(step, WebFeatures.NONE, isDebug = false)).isEqualTo(WebRefusalReason.SOURCES_NOT_COLLECTABLE)
    }

    @Test
    fun `js_required is refused when a script cannot run`() {
        val extract = aCookieStep(aField("a", cookie), extractJs = "1", jsRequired = true)
        assertThat(checkCookieStep(extract, WebFeatures.ALL, isDebug = false)).isNull()
        assertThat(checkCookieStep(extract, WebFeatures.ALL.copy(webMessageListener = false), isDebug = false))
            .isEqualTo(WebRefusalReason.JS_REQUIRED_UNSUPPORTED)
        val init = aCookieStep(aField("a", cookie), initJs = "1", jsRequired = true)
        assertThat(checkCookieStep(init, WebFeatures.ALL.copy(documentStartScript = false), isDebug = false))
            .isEqualTo(WebRefusalReason.JS_REQUIRED_UNSUPPORTED)
        // Without js_required, a script that cannot run is skipped.
        assertThat(checkCookieStep(aCookieStep(aField("a", cookie), initJs = "1"), WebFeatures.NONE, isDebug = false)).isNull()
    }
}
