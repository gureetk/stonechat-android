/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * M15: a regular expression from the bridge, written for Go's RE2, run with Java's engine (brief, decision 10).
 *
 * - [translate] turns the Go-only syntax into Java's: named groups (`(?P<name>…)` and `(?<name>…)`) become plain groups
 *   (RE2 has no back-references, so the names are never needed, and Java refuses names with `_`); POSIX classes
 *   (`[[:alpha:]]`) become `\p{Alpha}`; inside a class, `[` and `&` are escaped (Java nests classes and reads `&&` as
 *   intersection, RE2 reads both literally); `$` outside multi-line mode becomes `\z` (in RE2 it matches only at the
 *   very end, in Java also before a final newline). A pattern that uses `(?U)` (ungreedy in Go, Unicode classes in
 *   Java) or `\C` is refused rather than translated.
 * - It compiles with [Pattern.UNIX_LINES] (only `\n` ends a line, as in Go) and [Pattern.UNICODE_CASE] (Go's `(?i)` is
 *   Unicode-aware).
 * - Java's engine backtracks and can run for an exponential time on a hostile pattern, where RE2 cannot. Every match
 *   reads its text through a [DeadlineCharSequence] that gives up after [MATCH_TIMEOUT_MS]; giving up counts as "no
 *   match" ([Match.GAVE_UP]). Patterns longer than [MAX_PATTERN_LENGTH] are refused, and texts longer than
 *   [MAX_TEXT_LENGTH] never match.
 * - Matching is a search anywhere in the text, as Go's `MatchString` is.
 */
internal class GoRegex private constructor(private val pattern: Pattern) {
    enum class Match { YES, NO, GAVE_UP }

    fun matches(text: String): Boolean = match(text) == Match.YES

    fun match(text: String, timeoutMs: Long = MATCH_TIMEOUT_MS): Match {
        if (text.length > MAX_TEXT_LENGTH) return Match.NO
        val deadline = System.nanoTime() + timeoutMs * NANOS_PER_MILLI
        return try {
            if (pattern.matcher(DeadlineCharSequence(text, deadline)).find()) Match.YES else Match.NO
        } catch (e: DeadlineExceeded) {
            Match.GAVE_UP
        } catch (e: StackOverflowError) {
            // Java's matcher recurses; a long text and a nested group can exhaust the stack. Same as giving up.
            Match.GAVE_UP
        }
    }

    override fun toString() = "GoRegex(${pattern.pattern().length} chars)"

    companion object {
        const val MAX_PATTERN_LENGTH = 1_000
        const val MAX_TEXT_LENGTH = 2_048
        const val MATCH_TIMEOUT_MS = 50L
        private const val NANOS_PER_MILLI = 1_000_000L

        /** Null when [goPattern] is null, empty, too long, cannot be translated, or does not compile: the pattern is then ignored. */
        fun compile(goPattern: String?): GoRegex? {
            if (goPattern.isNullOrEmpty() || goPattern.length > MAX_PATTERN_LENGTH) return null
            val java = translate(goPattern) ?: return null
            return try {
                GoRegex(Pattern.compile(java, Pattern.UNIX_LINES or Pattern.UNICODE_CASE))
            } catch (e: PatternSyntaxException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            } catch (e: StackOverflowError) {
                null
            }
        }

        private val POSIX_CLASSES = mapOf(
            "alnum" to "Alnum",
            "alpha" to "Alpha",
            "ascii" to "ASCII",
            "blank" to "Blank",
            "cntrl" to "Cntrl",
            "digit" to "Digit",
            "graph" to "Graph",
            "lower" to "Lower",
            "print" to "Print",
            "punct" to "Punct",
            "space" to "Space",
            "upper" to "Upper",
            "xdigit" to "XDigit",
        )

        /** A flag group such as `(?i)`, `(?sm:` or `(?-U)`. */
        private val FLAG_GROUP = Regex("""\(\?([a-zA-Z-]+)[:)]""")

        /** Go's syntax in Java's, or null when the pattern cannot be carried over safely. See the class comment. */
        @Suppress("CyclomaticComplexMethod", "LongMethod", "NestedBlockDepth", "ReturnCount")
        fun translate(goPattern: String): String? {
            val flagGroups = FLAG_GROUP.findAll(goPattern).map { it.groupValues[1] }.toList()
            if (flagGroups.any { 'U' in it }) return null
            // Multi-line mode switched on anywhere: keep `$` as it is (an approximation for a group-local `(?m:…)`).
            val multiLine = flagGroups.any { 'm' in it.substringBefore('-') }
            val p = goPattern
            val out = StringBuilder(p.length + 16)
            var i = 0
            var inClass = false
            var classContentStart = -1
            while (i < p.length) {
                val c = p[i]
                if (c == '\\') {
                    if (i + 1 >= p.length) return null
                    val n = p[i + 1]
                    when (n) {
                        'C' -> return null
                        'Q' -> {
                            // A literal run, the same in both engines.
                            val end = p.indexOf("\\E", i + 2)
                            val stop = if (end < 0) p.length else end + 2
                            out.append(p, i, stop)
                            i = stop
                            continue
                        }
                        else -> {
                            out.append(c).append(n)
                            i += 2
                            continue
                        }
                    }
                }
                if (inClass) {
                    when {
                        c == '[' && p.startsWith("[:", i) -> {
                            val end = p.indexOf(":]", i + 2)
                            if (end < 0) return null
                            var name = p.substring(i + 2, end)
                            val negated = name.startsWith("^")
                            if (negated) name = name.substring(1)
                            val java = when (name) {
                                "word" -> if (negated) "\\W" else "\\w"
                                else -> POSIX_CLASSES[name]?.let { (if (negated) "\\P{" else "\\p{") + it + "}" } ?: return null
                            }
                            out.append(java)
                            i = end + 2
                        }
                        c == '[' -> {
                            out.append("\\[")
                            i++
                        }
                        c == '&' -> {
                            out.append("\\&")
                            i++
                        }
                        c == ']' && i > classContentStart -> {
                            inClass = false
                            out.append(']')
                            i++
                        }
                        c == ']' -> {
                            // A `]` first in a class is a literal in RE2.
                            out.append("\\]")
                            i++
                        }
                        else -> {
                            out.append(c)
                            i++
                        }
                    }
                    continue
                }
                when {
                    c == '[' -> {
                        inClass = true
                        out.append('[')
                        i++
                        if (i < p.length && p[i] == '^') {
                            out.append('^')
                            i++
                        }
                        classContentStart = i
                    }
                    c == '(' && (p.startsWith("(?P<", i) || (p.startsWith("(?<", i) && !p.startsWith("(?<=", i) && !p.startsWith("(?<!", i))) -> {
                        val close = p.indexOf('>', i)
                        if (close < 0) return null
                        out.append('(')
                        i = close + 1
                    }
                    c == '$' && !multiLine -> {
                        out.append("\\z")
                        i++
                    }
                    else -> {
                        out.append(c)
                        i++
                    }
                }
            }
            if (inClass) return null
            return out.toString()
        }
    }
}

/** Thrown by [DeadlineCharSequence] when a match has run too long. No stack trace: it is control flow. */
private class DeadlineExceeded : RuntimeException() {
    override fun fillInStackTrace(): Throwable = this
}

/**
 * The text a [Pattern] reads, which throws [DeadlineExceeded] once [deadlineNanos] has passed. The clock is read every
 * [CHECK_EVERY] reads: cheap, and a backtracking matcher reads characters all the time.
 */
private class DeadlineCharSequence(private val text: CharSequence, private val deadlineNanos: Long) : CharSequence {
    private var reads = 0

    override val length: Int get() = text.length

    override fun get(index: Int): Char {
        if (++reads >= CHECK_EVERY) {
            reads = 0
            if (System.nanoTime() - deadlineNanos > 0) throw DeadlineExceeded()
        }
        return text[index]
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = DeadlineCharSequence(text.subSequence(startIndex, endIndex), deadlineNanos)

    override fun toString(): String = text.toString()

    private companion object {
        const val CHECK_EVERY = 64
    }
}
