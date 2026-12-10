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
        // Look-behinds are not named groups, and not RE2 either: refused (M15 audit).
        assertThat(GoRegex.translate("(?<=a)b(?<!c)")).isNull()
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
    fun `M15 audit catastrophic shapes are refused when the pattern comes in`() {
        for (pattern in listOf("(a+)+$", "(a*)*b", "(x+x+)+y", "(a|aa)*c", "(a?){20}a", "((ab)*c)+", "(?:[a-z]+\\.)+com", "(?P<x>a+)+")) {
            assertThat(GoRegex.hasNestedRepetition(pattern)).isTrue()
            assertThat(GoRegex.compile(pattern)).isNull()
        }
        // Repetition that is not nested, or a group repeated at most once, is fine.
        for (pattern in listOf("^[0-9]+:[A-Za-z0-9_-]+$", "^https://(www\\.)?example\\.org/", "(ab)+", "(a|b)?c", "a{2,5}b*", "[(a+)+]x", "\\(a+\\)+",
            "(?i)c_user", "(?:abc){3}", "\\Q(a+)+\\E")) {
            assertThat(GoRegex.hasNestedRepetition(pattern)).isFalse()
            assertThat(GoRegex.compile(pattern)).isNotNull()
        }
    }

    @Test
    fun `M15 audit syntax RE2 does not have is refused`() {
        for (pattern in listOf("(a)\\1", "(?<n>a)\\k<n>", "a(?=b)", "a(?!b)", "(?<=a)b", "(?<!a)b", "(?>a+)b", "a*+b", "a++", "a?+", "a{2}+")) {
            assertThat(GoRegex.compile(pattern)).isNull()
        }
        // An escaped quantifier followed by `+` is a literal repeated: fine.
        assertThat(GoRegex.compile("\\*+")!!.matches("**")).isTrue()
    }

    @Test
    fun `M15 audit a match that runs too long is abandoned on its thread, and its pattern is not run again`() {
        val release = java.util.concurrent.CountDownLatch(1)
        val started = System.nanoTime()
        val result = GoRegex.runWithTimeout(50) { release.awaitIgnoringInterrupts() }
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertThat(result).isEqualTo(GoRegex.Match.GAVE_UP)
        assertThat(tookMs).isLessThan(1_000)
        assertThat(GoRegex.stuckMatches()).isEqualTo(1)
        release.countDown()
        waitFor { GoRegex.stuckMatches() == 0 }
        // A quick match on the thread answers normally.
        assertThat(GoRegex.runWithTimeout(1_000) { true }).isEqualTo(GoRegex.Match.YES)
        assertThat(GoRegex.runWithTimeout(1_000) { false }).isEqualTo(GoRegex.Match.NO)
        assertThat(GoRegex.runWithTimeout(1_000) { throw StackOverflowError() }).isEqualTo(GoRegex.Match.GAVE_UP)
    }

    @Test
    fun `M15 audit no more than two abandoned matches run at once`() {
        val release = java.util.concurrent.CountDownLatch(1)
        repeat(GoRegex.MAX_STUCK_MATCHES) {
            assertThat(GoRegex.runWithTimeout(20) { release.awaitIgnoringInterrupts() }).isEqualTo(GoRegex.Match.GAVE_UP)
        }
        // Not started at all, and not blamed on any pattern (S7): LATE, so a pattern is not given up for good by it.
        var ran = false
        assertThat(GoRegex.runWithTimeout(1_000) { ran = true; true }).isEqualTo(GoRegex.Match.LATE)
        assertThat(ran).isFalse()
        release.countDown()
        waitFor { GoRegex.stuckMatches() == 0 }
        assertThat(GoRegex.runWithTimeout(1_000) { true }).isEqualTo(GoRegex.Match.YES)
    }

    @Test
    fun `M15 audit S7 a match that never started is cancelled and counts nothing, however short the wait`() {
        repeat(20) { GoRegex.runWithTimeout(0) { true } }
        waitFor { GoRegex.stuckMatches() == 0 }
        // Nothing is left over: matches still run, and a simple pattern still works.
        assertThat(GoRegex.runWithTimeout(1_000) { true }).isEqualTo(GoRegex.Match.YES)
        assertThat(GoRegex.compile("abc")!!.matches("xabcx")).isTrue()
    }

    @Test
    fun `M15 audit S7 a run still queued when the wait ends is late, never runs, and counts nothing`() {
        var ran = false
        withBlockedRegexExecutor {
            assertThat(GoRegex.runWithTimeout(20) { ran = true; true }).isEqualTo(GoRegex.Match.LATE)
            assertThat(GoRegex.stuckMatches()).isEqualTo(0)
        }
        assertThat(ran).isFalse()
        assertThat(GoRegex.stuckMatches()).isEqualTo(0)
    }

    @Test
    fun `M15 audit S7 a pattern that was only late runs again`() {
        val regex = GoRegex.compile("^[0-9]+$")!!
        withBlockedRegexExecutor {
            assertThat(regex.match("12345", timeoutMs = 20)).isEqualTo(GoRegex.Match.LATE)
        }
        assertThat(regex.match("12345")).isEqualTo(GoRegex.Match.YES)
        assertThat(regex.match("12x45")).isEqualTo(GoRegex.Match.NO)
    }

    @Test
    fun `M15 audit S7 a pattern whose match was running when the wait ended is given up for good`() {
        // Passes the screen for nested repetition (N1) but takes far too long on a long text.
        val regex = GoRegex.compile("a*a*a*a*a*a*a*a*a*a*a*a*b")!!
        assertThat(regex.match("a".repeat(2_000))).isEqualTo(GoRegex.Match.GAVE_UP)
        // Not run again, even on a text it would answer at once.
        assertThat(regex.match("b")).isEqualTo(GoRegex.Match.GAVE_UP)
        waitFor { GoRegex.stuckMatches() == 0 }
    }

    /** Like a native matcher (ICU on Android), which an interrupt does not stop. */
    private fun java.util.concurrent.CountDownLatch.awaitIgnoringInterrupts(): Boolean {
        while (true) {
            try {
                await()
                return true
            } catch (e: InterruptedException) {
                // Keep running, as a stuck match would.
            }
        }
    }

    private fun waitFor(condition: () -> Boolean) {
        val until = System.nanoTime() + 5_000_000_000L
        while (!condition() && System.nanoTime() < until) Thread.sleep(10)
        assertThat(condition()).isTrue()
    }

    @Test
    fun `Go's case-insensitive flag works`() {
        assertThat(GoRegex.compile("(?i)^c_USER$")!!.matches("C_user")).isTrue()
    }
}

/**
 * Runs [block] with the regex thread pool replaced by one whose only thread is busy, so every match is queued and cannot
 * start: what a phone too busy to start a thread in time looks like. Puts the pool back afterwards.
 */
internal fun <T> withBlockedRegexExecutor(block: () -> T): T {
    val single = java.util.concurrent.Executors.newSingleThreadExecutor { work -> Thread(work, "test-regex").apply { isDaemon = true } }
    val release = java.util.concurrent.CountDownLatch(1)
    val started = java.util.concurrent.CountDownLatch(1)
    single.submit {
        started.countDown()
        while (true) {
            try {
                release.await()
                break
            } catch (e: InterruptedException) {
                // Keep it busy.
            }
        }
    }
    started.await()
    val previous = GoRegex.executor
    GoRegex.executor = single
    try {
        return block()
    } finally {
        GoRegex.executor = previous
        release.countDown()
        single.shutdown()
        single.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)
    }
}
