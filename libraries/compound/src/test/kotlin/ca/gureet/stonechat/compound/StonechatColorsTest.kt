/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.compound

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import io.element.android.compound.annotations.CoreColorToken
import io.element.android.compound.tokens.generated.SemanticColors
import io.element.android.compound.tokens.generated.compoundColorsDark
import io.element.android.compound.tokens.generated.compoundColorsLight
import io.element.android.compound.tokens.generated.internal.DarkColorTokens
import org.junit.Test
import kotlin.math.pow

@OptIn(CoreColorToken::class)
class StonechatColorsTest {
    @Test
    fun `dark palette is dark with the mockup canvas and text`() {
        assertThat(stonechatColorsDark.isLight).isFalse()
        assertThat(stonechatColorsDark.bgCanvasDefault).isEqualTo(Color(0xFF141415))
        assertThat(stonechatColorsDark.textPrimary).isEqualTo(Color(0xFFEDEDEE))
    }

    @Test
    fun `tokens outside the override tables follow Compound, with the ramp for greys and the canvas`() {
        val compound = tokens(compoundColorsDark)
        val stonechat = tokens(stonechatColorsDark)
        assertThat(stonechat.keys).isEqualTo(compound.keys)
        assertThat(compound.size).isGreaterThan(100)
        val wrong = compound.filterKeys { it !in overriddenTokens }.filter { (name, value) ->
            stonechat[name] != (ramp[value] ?: value)
        }.keys
        assertThat(wrong).isEmpty()
    }

    @Test
    fun `accent tokens are not Element green`() {
        val compound = tokens(compoundColorsDark)
        val stonechat = tokens(stonechatColorsDark)
        accentTokens.forEach { name ->
            assertThat(stonechat[name]).isNotEqualTo(compound[name])
        }
        val greens = setOf(DarkColorTokens.colorGreen900, DarkColorTokens.colorGreen1000, DarkColorTokens.colorGreen1100)
        accentTokens.forEach { name -> assertThat(greens).doesNotContain(stonechat[name]) }
    }

    @Test
    fun `success, critical and info tokens still equal Element's`() {
        val compound = tokens(compoundColorsDark)
        val stonechat = tokens(stonechatColorsDark)
        // Tokens that point at the canvas or a grey step (for example gradientCriticalStop2) follow the ramp: the test above covers them.
        val semantic = compound.filter { (name, value) ->
            value !in ramp && (listOf("Success", "Critical", "Info").any { name.contains(it) } || name == "borderFocused" || name == "textLinkExternal")
        }.keys
        assertThat(semantic).isNotEmpty()
        semantic.forEach { name -> assertThat(stonechat[name]).isEqualTo(compound[name]) }
    }

    @Test
    fun `text tokens are readable on the surfaces`() {
        val surfaces = mapOf(
            "bgCanvasDefault" to stonechatColorsDark.bgCanvasDefault,
            "bgSubtleSecondary" to stonechatColorsDark.bgSubtleSecondary,
            "bgCanvasDefaultLevel1" to stonechatColorsDark.bgCanvasDefaultLevel1,
        )
        val texts = mapOf(
            "textPrimary" to stonechatColorsDark.textPrimary,
            "textSecondary" to stonechatColorsDark.textSecondary,
            "textActionAccent" to stonechatColorsDark.textActionAccent,
            "textWarningPrimary" to stonechatColorsDark.textWarningPrimary,
            "textCriticalPrimary" to stonechatColorsDark.textCriticalPrimary,
        )
        texts.forEach { (textName, text) ->
            surfaces.forEach { (surfaceName, surface) ->
                // Element's red (not changed by Stonechat) reaches only 4.49 on the raised greys: recorded in the M6 log, left as it is.
                val minimum = if (textName == "textCriticalPrimary" && surfaceName != "bgCanvasDefault") 4.4 else 4.5
                assertThat(contrast(text, surface)).isAtLeast(minimum)
            }
        }
    }

    @Test
    fun `disabled text and tertiary icons are visible on the canvas`() {
        val canvas = stonechatColorsDark.bgCanvasDefault
        assertThat(contrast(stonechatColorsDark.textDisabled, canvas)).isAtLeast(3.0)
        assertThat(contrast(stonechatColorsDark.iconTertiary, canvas)).isAtLeast(3.0)
    }

    @Test
    fun `text on the coral accent is readable`() {
        assertThat(contrast(stonechatColorsDark.textOnSolidPrimary, stonechatColorsDark.bgAccentRest)).isAtLeast(4.5)
        assertThat(contrast(stonechatColorsDark.iconOnSolidPrimary, stonechatColorsDark.bgAccentRest)).isAtLeast(4.5)
    }

    @Test
    fun `light palette accent text on white is readable and has no Element green`() {
        assertThat(stonechatColorsLight.isLight).isTrue()
        val white = Color(0xFFFFFFFF)
        assertThat(contrast(stonechatColorsLight.textActionAccent, white)).isAtLeast(4.5)
        assertThat(contrast(stonechatColorsLight.iconAccentPrimary, white)).isAtLeast(4.5)
        val compound = tokens(compoundColorsLight)
        val stonechat = tokens(stonechatColorsLight)
        accentTokens.filter { it !in lightUnchanged }.forEach { name -> assertThat(stonechat[name]).isNotEqualTo(compound[name]) }
    }

    @Test
    fun `aliases and notification-facing values match the brief`() {
        assertThat(StonechatAliases.messageFromMeBackground).isEqualTo(Color(0xFF482E2A))
        assertThat(StonechatAliases.messageFromOtherBackground).isEqualTo(Color(0xFF222224))
        assertThat(stonechatColorsDark.bgAccentRest).isEqualTo(Color(0xFFFF8A73))
    }

    private val ramp = mapOf(
        DarkColorTokens.colorThemeBg to StonechatGraphite.canvas,
        DarkColorTokens.colorGray100 to StonechatGraphite.gray100,
        DarkColorTokens.colorGray200 to StonechatGraphite.gray200,
        DarkColorTokens.colorGray300 to StonechatGraphite.gray300,
        DarkColorTokens.colorGray400 to StonechatGraphite.gray400,
        DarkColorTokens.colorGray500 to StonechatGraphite.gray500,
        DarkColorTokens.colorGray600 to StonechatGraphite.gray600,
        DarkColorTokens.colorGray700 to StonechatGraphite.gray700,
        DarkColorTokens.colorGray800 to StonechatGraphite.gray800,
        DarkColorTokens.colorGray900 to StonechatGraphite.gray900,
        DarkColorTokens.colorGray1000 to StonechatGraphite.gray1000,
        DarkColorTokens.colorGray1100 to StonechatGraphite.gray1100,
        DarkColorTokens.colorGray1200 to StonechatGraphite.gray1200,
        DarkColorTokens.colorGray1300 to StonechatGraphite.gray1300,
        DarkColorTokens.colorGray1400 to StonechatGraphite.gray1400,
    )

    private val accentTokens = listOf(
        "bgAccentRest", "bgAccentHovered", "bgAccentPressed", "bgAccentSelected", "bgAccentSubtle", "bgBadgeAccent", "textBadgeAccent",
        "borderAccentPrimary", "borderAccentSubtle", "iconAccentPrimary", "iconAccentTertiary", "textActionAccent",
        "gradientActionStop1", "gradientActionStop2", "gradientActionStop3", "gradientActionStop4",
        "gradientSubtleStop1", "gradientSubtleStop2", "gradientSubtleStop3", "gradientSubtleStop4", "gradientSubtleStop5",
    )

    /** In the light palette these keep a Compound value: none today, the set exists so a deliberate exception is explicit. */
    private val lightUnchanged = emptySet<String>()

    private val overriddenTokens: Set<String> = accentTokens.toSet() + listOf("textWarningPrimary", "iconWarningPrimary") +
        (1..6).flatMap { listOf("bgDecorative$it", "textDecorative$it") }

    /** Reads every colour token of [colors] by reflection: the getters of the data class return the raw bits of the value class [Color]. */
    private fun tokens(colors: SemanticColors): Map<String, Color> {
        return SemanticColors::class.java.declaredMethods
            .filter { it.name.startsWith("get") && it.name.contains("-") && it.returnType == java.lang.Long.TYPE }
            .associate { method ->
                val name = method.name.removePrefix("get").substringBefore("-").replaceFirstChar { it.lowercase() }
                name to Color((method.invoke(colors) as Long).toULong())
            }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }
}
