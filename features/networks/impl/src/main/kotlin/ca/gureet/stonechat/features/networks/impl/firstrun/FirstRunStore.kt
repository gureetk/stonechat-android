/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.firstrun

import ca.gureet.stonechat.features.networks.api.FirstRunPrompt
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.serialization.Serializable
import java.io.File

internal const val FIRST_RUN_FILE_NAME = "stonechat_first_run.json"

@Serializable
internal data class FirstRunFileDto(val shown: Boolean = false)

/** Remembers in one small file that "Choose your networks" was shown. A missing or broken file reads as "not shown yet". */
internal class FirstRunStore(private val file: SmallJsonFile<FirstRunFileDto>) {
    suspend fun hasShown(): Boolean = file.read()?.shown == true

    suspend fun markShown() = file.write { FirstRunFileDto(shown = true) }
}

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultFirstRunPrompt(
    matrixClient: MatrixClient,
    dispatchers: CoroutineDispatchers,
) : FirstRunPrompt {
    private val store = FirstRunStore(
        SmallJsonFile(
            File(matrixClient.sessionPaths.fileDirectory, FIRST_RUN_FILE_NAME),
            FirstRunFileDto.serializer(),
            dispatchers.io,
            maxBytes = 1024,
        )
    )

    override suspend fun shouldShow() = !store.hasShown()

    override suspend fun markShown() = store.markShown()
}
