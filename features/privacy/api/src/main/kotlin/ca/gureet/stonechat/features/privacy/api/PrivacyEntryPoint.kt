/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.api

import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import io.element.android.libraries.architecture.FeatureEntryPoint
import io.element.android.libraries.architecture.NodeInputs

/** M13b: opens the Privacy and security screen from Settings. */
interface PrivacyEntryPoint : FeatureEntryPoint {
    fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        params: Params,
        callback: Callback,
    ): Node

    /**
     * What the Settings root already knows. [showSecureBackup] is Element's rule for its Encryption row (hidden while the
     * session still needs verifying); [accountManagementUrl] is null when the server has no account page.
     */
    data class Params(
        val showSecureBackup: Boolean,
        val showSecureBackupBadge: Boolean,
        val accountManagementUrl: String?,
    ) : NodeInputs

    /** The screens the rows open, all of them Element's, reached through the Settings flow. */
    interface Callback : Plugin {
        fun navigateToSecureBackup()
        fun navigateToAppLock()
        fun navigateToBlockedUsers()
    }
}
