/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

/**
 * M15: the values a web sign-in collected, by field ID: session cookies, tokens. Its `toString` shows only the field
 * IDs and the length of each value, and that is what any log line or exception message uses. Equality is by content,
 * for tests.
 */
class CollectedValues internal constructor(private val values: Map<String, String>) {
    /** The map to submit to the bridge. Never log it. */
    internal fun asMap(): Map<String, String> = values

    val size: Int get() = values.size

    fun isEmpty() = values.isEmpty()

    override fun toString() = values.entries.joinToString(prefix = "CollectedValues(", postfix = ")") { (id, value) -> "$id=<${value.length} chars>" }

    override fun equals(other: Any?) = other is CollectedValues && other.values == values

    override fun hashCode() = values.hashCode()

    companion object {
        val EMPTY = CollectedValues(emptyMap())
    }
}
