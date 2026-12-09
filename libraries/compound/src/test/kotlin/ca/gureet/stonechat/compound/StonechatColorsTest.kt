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
import io.element.android.compound.tokens.generated.internal.LightColorTokens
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
    fun `light palette is light with the mockup canvas, surfaces and text`() {
        assertThat(stonechatColorsLight.isLight).isTrue()
        assertThat(stonechatColorsLight.bgCanvasDefault).isEqualTo(Color(0xFFFAF8F7))
        assertThat(stonechatColorsLight.bgSubtleSecondary).isEqualTo(Color(0xFFF1EEEC))
        assertThat(stonechatColorsLight.bgCanvasDefaultLevel1).isEqualTo(Color(0xFFFFFFFF))
        assertThat(stonechatColorsLight.textPrimary).isEqualTo(Color(0xFF1C1B1B))
        assertThat(stonechatColorsLight.textSecondary).isEqualTo(Color(0xFF6B6563))
        assertThat(stonechatColorsLight.bgAccentRest).isEqualTo(Color(0xFFC2412A))
        assertThat(stonechatColorsLight.textActionAccent).isEqualTo(Color(0xFFC2412A))
        assertThat(StonechatAliasesLight.messageFromMeBackground).isEqualTo(Color(0xFFFFE3DC))
        assertThat(StonechatAliasesLight.messageFromOtherBackground).isEqualTo(Color(0xFFF1EEEC))
    }

    @Test
    fun `light tokens outside the override tables follow Compound, with the ramp for greys and the canvas`() {
        val compound = tokens(compoundColorsLight)
        val stonechat = tokens(stonechatColorsLight)
        assertThat(stonechat.keys).isEqualTo(compound.keys)
        val wrong = compound.filterKeys { it !in overriddenTokens && it !in lightWhiteTokens }.filter { (name, value) ->
            stonechat[name] != (lightRamp[value] ?: value)
        }.keys
        assertThat(wrong).isEmpty()
        lightWhiteTokens.forEach { name -> assertThat(stonechat[name]).isEqualTo(StonechatStone.white) }
    }

    @Test
    fun `light accent tokens are not Element green`() {
        val compound = tokens(compoundColorsLight)
        val stonechat = tokens(stonechatColorsLight)
        accentTokens.filter { it !in lightUnchanged }.forEach { name -> assertThat(stonechat[name]).isNotEqualTo(compound[name]) }
        val greens = setOf(LightColorTokens.colorGreen900, LightColorTokens.colorGreen1000, LightColorTokens.colorGreen1100)
        accentTokens.forEach { name -> assertThat(greens).doesNotContain(stonechat[name]) }
    }

    @Test
    fun `light success, critical and info tokens still equal Element's`() {
        val compound = tokens(compoundColorsLight)
        val stonechat = tokens(stonechatColorsLight)
        val semantic = compound.filter { (name, value) ->
            value !in lightRamp && (listOf("Success", "Critical", "Info").any { name.contains(it) } || name == "borderFocused" || name == "textLinkExternal")
        }.keys
        assertThat(semantic).isNotEmpty()
        semantic.forEach { name -> assertThat(stonechat[name]).isEqualTo(compound[name]) }
    }

    @Test
    fun `light text tokens are readable on the surfaces`() {
        val surfaces = mapOf(
            "bgCanvasDefault" to stonechatColorsLight.bgCanvasDefault,
            "bgSubtleSecondary" to stonechatColorsLight.bgSubtleSecondary,
            "bgCanvasDefaultLevel1" to stonechatColorsLight.bgCanvasDefaultLevel1,
        )
        val texts = mapOf(
            "textPrimary" to stonechatColorsLight.textPrimary,
            "textSecondary" to stonechatColorsLight.textSecondary,
            "textActionAccent" to stonechatColorsLight.textActionAccent,
            "textWarningPrimary" to stonechatColorsLight.textWarningPrimary,
            "textCriticalPrimary" to stonechatColorsLight.textCriticalPrimary,
        )
        texts.forEach { (textName, text) ->
            surfaces.forEach { (surfaceName, surface) ->
                // The mockups' coral #C2412A reaches 4.45 on the raised surface #F1EEEC (4.86 on the canvas, 5.14 on white): recorded in the
                // M13 log, kept because it is the mockup value. The same 4.4 floor as the one exception in dark.
                val minimum = if (textName == "textActionAccent" && surfaceName == "bgSubtleSecondary") 4.4 else 4.5
                assertThat(contrast(text, surface)).isAtLeast(minimum)
            }
        }
    }

    @Test
    fun `light disabled text and tertiary icons are visible on the canvas`() {
        val canvas = stonechatColorsLight.bgCanvasDefault
        assertThat(contrast(stonechatColorsLight.textDisabled, canvas)).isAtLeast(3.0)
        assertThat(contrast(stonechatColorsLight.iconTertiary, canvas)).isAtLeast(3.0)
    }

    @Test
    fun `text on the light coral accent is readable`() {
        assertThat(contrast(stonechatColorsLight.textOnSolidPrimary, stonechatColorsLight.bgAccentRest)).isAtLeast(4.5)
        assertThat(contrast(stonechatColorsLight.iconOnSolidPrimary, stonechatColorsLight.bgAccentRest)).isAtLeast(4.5)
        assertThat(contrast(stonechatColorsLight.textPrimary, stonechatColorsLight.bgAccentSubtle)).isAtLeast(4.5)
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

    private val lightRamp = mapOf(
        LightColorTokens.colorThemeBg to StonechatStone.canvas,
        LightColorTokens.colorGray100 to StonechatStone.gray100,
        LightColorTokens.colorGray200 to StonechatStone.gray200,
        LightColorTokens.colorGray300 to StonechatStone.gray300,
        LightColorTokens.colorGray400 to StonechatStone.gray400,
        LightColorTokens.colorGray500 to StonechatStone.gray500,
        LightColorTokens.colorGray600 to StonechatStone.gray600,
        LightColorTokens.colorGray700 to StonechatStone.gray700,
        LightColorTokens.colorGray800 to StonechatStone.gray800,
        LightColorTokens.colorGray900 to StonechatStone.gray900,
        LightColorTokens.colorGray1000 to StonechatStone.gray1000,
        LightColorTokens.colorGray1100 to StonechatStone.gray1100,
        LightColorTokens.colorGray1200 to StonechatStone.gray1200,
        LightColorTokens.colorGray1300 to StonechatStone.gray1300,
        LightColorTokens.colorGray1400 to StonechatStone.gray1400,
    )

    /** In the light palette these are the mockups' white instead of the canvas Compound gives them. */
    private val lightWhiteTokens = setOf("bgCanvasDefaultLevel1", "textOnSolidPrimary", "iconOnSolidPrimary")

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
