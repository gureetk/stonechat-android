/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.persist

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File

private const val TAG = "StonechatBridges"

/** Files larger than this are not read: they are not ours, or are broken. */
internal const val DEFAULT_MAX_FILE_BYTES = 4L * 1024L * 1024L

/**
 * A small JSON file in app-private storage, read whole and written whole.
 *
 * Reading never throws: a missing, unreadable, oversized or malformed file reads as null.
 * Writes run one at a time, are not stopped half way by cancellation, and go through a temporary file that is
 * renamed over the old one, so the old file stays whole when a write fails. Contents are never logged.
 */
internal class SmallJsonFile<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val ioDispatcher: CoroutineDispatcher,
    /** Larger files read as null. Set it above the largest file the caller can write. */
    private val maxBytes: Long = DEFAULT_MAX_FILE_BYTES,
) {
    private val writeMutex = Mutex()

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    suspend fun read(): T? = withContext(ioDispatcher) {
        try {
            if (!file.exists() || file.length() > maxBytes) return@withContext null
            json.decodeFromString(serializer, file.readText())
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            Timber.tag(TAG).w("${file.name} could not be read: ${e.javaClass.simpleName}")
            null
        }
    }

    /** True when the file is there, whether or not it can be read. */
    suspend fun exists(): Boolean = withContext(ioDispatcher) { file.exists() }

    /**
     * Renames the file to `<name>.bak`, over an older one, so that the next [write] does not replace data that could
     * not be read (a newer app's file, or a broken one). True when it was moved.
     */
    suspend fun moveAside(): Boolean = withContext(ioDispatcher + NonCancellable) {
        writeMutex.withLock {
            try {
                val aside = File(file.parentFile, "${file.name}.bak")
                file.exists() && file.renameTo(aside)
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Timber.tag(TAG).w("${file.name} could not be moved aside: ${e.javaClass.simpleName}")
                false
            }
        }
    }

    /** Takes the value only once it is this write's turn, so that writes queued out of order still leave the newest value. */
    suspend fun write(value: suspend () -> T): Unit = withContext(ioDispatcher + NonCancellable) {
        writeMutex.withLock {
            try {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(json.encodeToString(serializer, value()))
                if (!tmp.renameTo(file)) {
                    tmp.delete()
                    Timber.tag(TAG).w("${file.name} could not be saved: rename failed")
                }
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Timber.tag(TAG).w("${file.name} could not be saved: ${e.javaClass.simpleName}")
            }
        }
    }
}
