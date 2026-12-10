/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import timber.log.Timber
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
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
 * - Syntax RE2 does not have (back-references, look-arounds, atomic groups, possessive quantifiers) is refused: Go
 *   would refuse it too, and it is what makes Java's matcher slow.
 * - Java's engine backtracks and can run for an exponential time on a hostile pattern, where RE2 cannot. So (M15
 *   audit, Neon 1): a pattern with nested repetition (a repeated group that itself repeats or has alternatives, such as
 *   `(a+)+` or `(a|aa)*`) is refused at [compile] ([hasNestedRepetition]); and every match runs on a background thread
 *   and is abandoned after [MATCH_TIMEOUT_MS] ([runWithTimeout]): giving up counts as "no match". A match that was
 *   running when the wait ended ([Match.GAVE_UP]) is blamed on its pattern, which is not run again. One that had not
 *   started yet ([Match.LATE], M15 audit S7: a busy phone) is not: nothing ran, nothing is counted, and the pattern is
 *   tried again at the next read. A thread that cannot be stopped keeps running, but only [MAX_STUCK_MATCHES] such
 *   threads exist at once; beyond that a match is not started at all ([Match.LATE]). On the desktop JVM the text is
 *   also read through a [DeadlineCharSequence], which stops the match itself; Android's matcher (ICU) copies the text
 *   first, so there only the thread timeout holds.
 * - Patterns longer than [MAX_PATTERN_LENGTH] are refused, and texts longer than [MAX_TEXT_LENGTH] never match.
 * - Matching is a search anywhere in the text, as Go's `MatchString` is.
 */
internal class GoRegex private constructor(private val pattern: Pattern) {
    /**
     * [GAVE_UP]: the match was running when the wait ended (or threw): no match, and this pattern is not run again.
     * [LATE]: it was not started in time (the phone is busy, or too many abandoned matches are still running): no
     * match, nothing is counted and the pattern is not blamed.
     */
    enum class Match { YES, NO, GAVE_UP, LATE }

    fun matches(text: String): Boolean = match(text) == Match.YES

    /** True once a match of this pattern was abandoned while it ran: it is not run again. */
    @Volatile
    private var gaveUp = false

    fun match(text: String, timeoutMs: Long = MATCH_TIMEOUT_MS): Match {
        if (text.length > MAX_TEXT_LENGTH) return Match.NO
        if (gaveUp) return Match.GAVE_UP
        val result = runWithTimeout(timeoutMs) {
            val deadline = System.nanoTime() + timeoutMs * NANOS_PER_MILLI
            pattern.matcher(DeadlineCharSequence(text, deadline)).find()
        }
        when (result) {
            Match.GAVE_UP -> {
                gaveUp = true
                // M15 audit S7: logged (no pattern, no text).
                Timber.tag(TAG).w("regex match gave up; its pattern (${pattern.pattern().length} chars) is not run again")
            }
            Match.LATE -> Timber.tag(TAG).d("regex match was late; it is tried again at the next read")
            Match.YES, Match.NO -> Unit
        }
        return result
    }

    override fun toString() = "GoRegex(${pattern.pattern().length} chars)"

    companion object {
        const val MAX_PATTERN_LENGTH = 1_000
        const val MAX_TEXT_LENGTH = 2_048
        const val MATCH_TIMEOUT_MS = 50L
        private const val NANOS_PER_MILLI = 1_000_000L

        /** Abandoned matches that may still be running; beyond this many, every match gives up at once. */
        const val MAX_STUCK_MATCHES = 2

        private const val TAG = "StonechatWebLogin"

        private val stuck = AtomicInteger(0)

        // The states of one run: queued, running, finished in time, abandoned while running (counted in `stuck` until it
        // ends), cancelled before it ran (counts nothing).
        private const val QUEUED = 0
        private const val RUNNING = 1
        private const val FINISHED = 2
        private const val ABANDONED = 3
        private const val CANCELLED = 4

        /**
         * The threads matches run on. Normal priority (M15 audit S7): at the lowest priority a match could be late on a
         * busy phone without being slow. Replaced by tests only.
         */
        @Volatile
        internal var executor: ExecutorService = Executors.newCachedThreadPool { work ->
            Thread(work, "stonechat-regex").apply { isDaemon = true }
        }

        private val QUANTIFIER_BODY = Regex("""\d+(,\d*)?""")

        /** How many abandoned matches are still running. For tests. */
        internal fun stuckMatches(): Int = stuck.get()

        /**
         * Runs [work] on the regex thread and waits [timeoutMs] for it.
         * - [Match.YES] or [Match.NO]: it finished in time.
         * - [Match.GAVE_UP]: it was running when the wait ended (it is interrupted, and counted in [stuckMatches] until
         *   it ends), or it threw (the JVM's deadline, a stack overflow).
         * - [Match.LATE]: it had not started when the wait ended: cancelled, nothing is counted. Also when
         *   [MAX_STUCK_MATCHES] abandoned matches are still running: nothing is started.
         */
        internal fun runWithTimeout(timeoutMs: Long, work: () -> Boolean): Match {
            if (stuck.get() >= MAX_STUCK_MATCHES) return Match.LATE
            val state = AtomicInteger(QUEUED)
            val future = try {
                executor.submit(
                    Callable {
                        // The wait ended while this was queued: it is never run, and it counted nothing.
                        if (!state.compareAndSet(QUEUED, RUNNING)) return@Callable false
                        try {
                            work()
                        } finally {
                            // Abandoned while it ran: it was counted, so its slot is given back now.
                            if (!state.compareAndSet(RUNNING, FINISHED)) stuck.decrementAndGet()
                        }
                    }
                )
            } catch (e: RejectedExecutionException) {
                return Match.LATE
            }
            return try {
                if (future.get(timeoutMs, TimeUnit.MILLISECONDS)) Match.YES else Match.NO
            } catch (e: TimeoutException) {
                endWait(state, future)
            } catch (e: ExecutionException) {
                // The JVM's deadline, or a stack overflow in Java's recursive matcher.
                Match.GAVE_UP
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                Match.LATE
            }
        }

        /** The wait for [future] ended: cancel a run that never started, abandon one that is running. */
        private fun endWait(state: AtomicInteger, future: Future<Boolean>): Match {
            if (state.compareAndSet(QUEUED, CANCELLED)) {
                future.cancel(false)
                return Match.LATE
            }
            // Counted first, so the count never dips below zero if the run ends in between.
            stuck.incrementAndGet()
            if (state.compareAndSet(RUNNING, ABANDONED)) {
                future.cancel(true)
                return Match.GAVE_UP
            }
            // It finished just after the wait, so its answer is there at once.
            stuck.decrementAndGet()
            return try {
                if (future.get()) Match.YES else Match.NO
            } catch (e: ExecutionException) {
                Match.GAVE_UP
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                Match.LATE
            }
        }

        /**
         * True when a repeated group itself repeats something or has alternatives (`(a+)+`, `(a*)*b`, `(a|aa)*`,
         * `(x+x+)+y`, `(a?)+`): the shapes that make a backtracking matcher take exponential time. A group repeated at
         * most once (`?`, `{0,1}`, `{1}`) does not count. Escapes, `\Q…\E` and classes are skipped. Read on the Go text.
         */
        @Suppress("CyclomaticComplexMethod", "LongMethod", "NestedBlockDepth", "LoopWithTooManyJumpStatements")
        fun hasNestedRepetition(goPattern: String): Boolean {
            class Frame(var repeats: Boolean = false, var alternates: Boolean = false)

            val p = goPattern
            val stack = ArrayDeque<Frame>().apply { addLast(Frame()) }
            // The group that just closed, while the next character could be its quantifier.
            var closedGroup: Frame? = null
            var i = 0
            while (i < p.length) {
                val c = p[i]
                // A quantifier: `*`, `+`, `?`, or `{n}`, `{n,}`, `{n,m}`. Null: not a quantifier.
                var repeatsMoreThanOnce: Boolean? = null
                var quantifierEnd = i + 1
                when (c) {
                    '*', '+' -> repeatsMoreThanOnce = true
                    '?' -> repeatsMoreThanOnce = false
                    '{' -> {
                        val close = p.indexOf('}', i)
                        val body = if (close > i) p.substring(i + 1, close) else null
                        if (body != null && QUANTIFIER_BODY.matches(body)) {
                            val parts = body.split(',')
                            val max = if (parts.size == 1) parts[0].toIntOrNull() else parts[1].takeIf { it.isNotEmpty() }?.toIntOrNull()
                            repeatsMoreThanOnce = max == null || max > 1
                            quantifierEnd = close + 1
                        }
                    }
                }
                if (repeatsMoreThanOnce != null) {
                    val group = closedGroup
                    if (repeatsMoreThanOnce && group != null && (group.repeats || group.alternates)) return true
                    // Even `?` inside a repeated group is trouble (`(a?)+`), so any quantifier marks its group.
                    stack.last().repeats = true
                    closedGroup = null
                    i = quantifierEnd
                    // A lazy `?` after the quantifier belongs to it.
                    if (i < p.length && p[i] == '?') i++
                    continue
                }
                closedGroup = null
                when (c) {
                    '\\' -> {
                        if (i + 1 < p.length && p[i + 1] == 'Q') {
                            val end = p.indexOf("\\E", i + 2)
                            i = if (end < 0) p.length else end + 2
                        } else {
                            i += 2
                        }
                    }
                    '[' -> {
                        // Skip the class: a `]` first (after an optional `^`) is literal; escapes and `[:name:]` inside.
                        var j = i + 1
                        if (j < p.length && p[j] == '^') j++
                        if (j < p.length && p[j] == ']') j++
                        while (j < p.length && p[j] != ']') {
                            j += when {
                                p[j] == '\\' -> 2
                                p.startsWith("[:", j) -> p.indexOf(":]", j + 2).let { if (it < 0) 1 else it + 2 - j }
                                else -> 1
                            }
                        }
                        i = j + 1
                    }
                    '(' -> {
                        val named = p.startsWith("(?P<", i) || p.startsWith("(?<", i)
                        if (p.startsWith("(?", i) && !named) {
                            // `(?flags)` only sets flags and opens no group; `(?flags:` and `(?:` open one.
                            val close = p.indexOf(')', i)
                            val colon = p.indexOf(':', i)
                            if (close > 0 && (colon < 0 || close < colon)) {
                                i = close + 1
                                continue
                            }
                            stack.addLast(Frame())
                            i = colon + 1
                        } else if (named) {
                            stack.addLast(Frame())
                            i = p.indexOf('>', i).let { if (it < 0) p.length else it + 1 }
                        } else {
                            stack.addLast(Frame())
                            i++
                        }
                    }
                    ')' -> {
                        if (stack.size > 1) {
                            val group = stack.removeLast()
                            if (group.repeats) stack.last().repeats = true
                            closedGroup = group
                        }
                        i++
                    }
                    '|' -> {
                        stack.last().alternates = true
                        i++
                    }
                    else -> i++
                }
            }
            return false
        }

        /**
         * Null when [goPattern] is null, empty, too long, cannot be translated, or does not compile: the pattern is then
         * ignored. A refused pattern is logged with its reason and length, never its text (M15 audit, D4).
         */
        fun compile(goPattern: String?): GoRegex? {
            if (goPattern.isNullOrEmpty()) return null
            if (goPattern.length > MAX_PATTERN_LENGTH) return refused("too long", goPattern)
            val java = translate(goPattern) ?: return refused("unsupported syntax", goPattern)
            if (hasNestedRepetition(goPattern)) return refused("nested repetition", goPattern)
            return try {
                GoRegex(Pattern.compile(java, Pattern.UNIX_LINES or Pattern.UNICODE_CASE))
            } catch (e: PatternSyntaxException) {
                refused("does not compile", goPattern)
            } catch (e: IllegalArgumentException) {
                refused("does not compile", goPattern)
            } catch (e: StackOverflowError) {
                refused("does not compile", goPattern)
            }
        }

        private fun refused(reason: String, goPattern: String): GoRegex? {
            Timber.tag(TAG).w("regex pattern refused and ignored ($reason, ${goPattern.length} chars)")
            return null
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

        private val LOOK_AROUNDS = listOf("(?=", "(?!", "(?<=", "(?<!", "(?>")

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
                        // `\C` (any byte in Go), back-references and `\k<name>`: Go refuses the last two.
                        'C', 'k', in '1'..'9' -> return null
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
                    // Look-arounds and atomic groups: not RE2.
                    c == '(' && LOOK_AROUNDS.any { p.startsWith(it, i) } -> return null
                    // A possessive quantifier (`a*+`, `a{2}+`): not RE2. (Escapes were consumed above.)
                    c == '+' && i > 0 && p[i - 1] in "*+?}" && (i < 2 || p[i - 2] != '\\') -> return null
                    c == '(' && (p.startsWith("(?P<", i) || p.startsWith("(?<", i)) -> {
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
