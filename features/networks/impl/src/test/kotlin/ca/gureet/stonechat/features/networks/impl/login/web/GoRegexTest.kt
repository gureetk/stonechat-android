/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GoRegexTest {
    @Test
    fun `Go's named groups become plain groups`() {
        assertThat(GoRegex.translate("(?P<user_id>[0-9]+)/(?<name>x)")).isEqualTo("([0-9]+)/(x)")
        // Java refuses an underscore in a group name; the plain group compiles.
        assertThat(GoRegex.compile("(?P<user_id>[0-9]+)")!!.matches("id 123")).isTrue()
        // Look-behinds are not named groups.
        assertThat(GoRegex.translate("(?<=a)b(?<!c)")).isEqualTo("(?<=a)b(?<!c)")
    }

    @Test
    fun `POSIX classes become Java property classes`() {
        assertThat(GoRegex.translate("[[:alpha:]][[:^digit:]][[:word:]][[:xdigit:]]")).isEqualTo("""[\p{Alpha}][\P{Digit}][\w][\p{XDigit}]""")
        val regex = GoRegex.compile("^[[:alpha:]]+[[:digit:]]$")!!
        assertThat(regex.matches("abc1")).isTrue()
        assertThat(regex.matches("abc")).isFalse()
        // An unknown class cannot be carried over: the pattern is ignored.
        assertThat(GoRegex.compile("[[:emoji:]]")).isNull()
    }

    @Test
    fun `brackets and ampersands inside a class are literal, as in RE2`() {
        assertThat(GoRegex.compile("[a&&b]")!!.matches("&")).isTrue()
        assertThat(GoRegex.compile("[a[b]")!!.matches("[")).isTrue()
        assertThat(GoRegex.compile("[]a]")!!.matches("]")).isTrue()
        assertThat(GoRegex.compile("[^]a]")!!.matches("]")).isFalse()
    }

    @Test
    fun `a dollar sign means the very end, as in Go, unless multi-line`() {
        // Java's $ also matches before a final newline; Go's does not.
        assertThat(GoRegex.compile("^abc$")!!.matches("abc\n")).isFalse()
        assertThat(GoRegex.compile("^abc$")!!.matches("abc")).isTrue()
        assertThat(GoRegex.compile("(?m)^abc$")!!.matches("x\nabc\ny")).isTrue()
        // Escaped and quoted dollars stay literal.
        assertThat(GoRegex.compile("""a\$""")!!.matches("a$")).isTrue()
        assertThat(GoRegex.compile("""\Q$[\E""")!!.matches("$[")).isTrue()
    }

    @Test
    fun `patterns that mean something else in Java are ignored`() {
        // (?U) is "ungreedy" in Go and "Unicode classes" in Java; \C is any byte in Go.
        assertThat(GoRegex.compile("(?U)a+")).isNull()
        assertThat(GoRegex.compile("""a\Cb""")).isNull()
    }

    @Test
    fun `an uncompilable, empty or too long pattern is ignored`() {
        assertThat(GoRegex.compile("(unclosed")).isNull()
        assertThat(GoRegex.compile("[abc")).isNull()
        assertThat(GoRegex.compile("")).isNull()
        assertThat(GoRegex.compile(null)).isNull()
        assertThat(GoRegex.compile("a".repeat(GoRegex.MAX_PATTERN_LENGTH))).isNotNull()
        assertThat(GoRegex.compile("a".repeat(GoRegex.MAX_PATTERN_LENGTH + 1))).isNull()
    }

    @Test
    fun `matching searches anywhere, like Go's MatchString`() {
        assertThat(GoRegex.compile("example\\.org/done")!!.matches("https://example.org/done?x=1")).isTrue()
        assertThat(GoRegex.compile("^done")!!.matches("https://example.org/done")).isFalse()
    }

    @Test
    fun `a text longer than the cap never matches`() {
        val regex = GoRegex.compile("a")!!
        assertThat(regex.match("a".repeat(GoRegex.MAX_TEXT_LENGTH))).isEqualTo(GoRegex.Match.YES)
        assertThat(regex.match("a".repeat(GoRegex.MAX_TEXT_LENGTH + 1))).isEqualTo(GoRegex.Match.NO)
    }

    @Test
    fun `a catastrophic pattern gives up instead of hanging`() {
        for (pattern in listOf("(a+)+$", "(a*)*b", "(x+x+)+y")) {
            val regex = GoRegex.compile(pattern)!!
            val text = if (pattern.startsWith("(x")) "x".repeat(2_000) else "a".repeat(2_000) + "!"
            val started = System.nanoTime()
            val result = regex.match(text)
            val tookMs = (System.nanoTime() - started) / 1_000_000
            assertThat(result).isNotEqualTo(GoRegex.Match.YES)
            // 50 ms deadline; a generous margin for a slow CI runner.
            assertThat(tookMs).isLessThan(2_000)
        }
        assertThat(GoRegex.compile("(x+x+)+y")!!.match("x".repeat(2_000))).isEqualTo(GoRegex.Match.GAVE_UP)
    }

    @Test
    fun `Go's case-insensitive flag works`() {
        assertThat(GoRegex.compile("(?i)^c_USER$")!!.matches("C_user")).isTrue()
    }
}
