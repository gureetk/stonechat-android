/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.test

import ca.gureet.stonechat.features.privacy.api.AutoLock
import ca.gureet.stonechat.features.privacy.api.AutoLockClock
import ca.gureet.stonechat.features.privacy.api.PrivacyEntryPoint
import ca.gureet.stonechat.features.privacy.api.PrivacySettings
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import io.element.android.tests.testutils.lambda.lambdaError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration

class FakePrivacySettings(
    hideInRecents: Boolean = true,
    autoLock: AutoLock = AutoLock.DEFAULT,
) : PrivacySettings {
    override val hideInRecents = MutableStateFlow(hideInRecents)
    override val autoLock = MutableStateFlow(autoLock)

    override suspend fun setHideInRecents(hide: Boolean) {
        hideInRecents.value = hide
    }

    override suspend fun setAutoLock(autoLock: AutoLock) {
        this.autoLock.value = autoLock
    }
}

/** A clock that moves only when told to, like `elapsedRealtime` across a deep sleep the test decides. */
class FakeAutoLockClock(var now: Duration = Duration.ZERO) : AutoLockClock {
    override fun elapsedRealtime(): Duration = now

    fun advanceBy(duration: Duration) {
        now += duration
    }
}

class FakePrivacyEntryPoint : PrivacyEntryPoint {
    override fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        params: PrivacyEntryPoint.Params,
        callback: PrivacyEntryPoint.Callback,
    ): Node = lambdaError()
}
