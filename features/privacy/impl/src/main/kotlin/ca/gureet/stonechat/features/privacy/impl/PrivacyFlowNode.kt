/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import android.os.Parcelable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ca.gureet.stonechat.features.privacy.api.PrivacyEntryPoint
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.activeElement
import com.bumble.appyx.navmodel.backstack.operation.pop
import com.bumble.appyx.navmodel.backstack.operation.push
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.features.lockscreen.api.LockScreenEntryPoint
import io.element.android.libraries.architecture.BackstackView
import io.element.android.libraries.architecture.BaseFlowNode
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.di.SessionScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.parcelize.Parcelize

/**
 * M13b audit S3 (owner's decision): changing the auto-lock time needs the PIN. The Privacy and security screen asks
 * through [AutoLockPinGate]; this flow then shows Element's in-app PIN check (as Element's own lock settings open it) and,
 * once the PIN is entered, goes back to the screen, which opens the choice.
 */
@ContributesNode(SessionScope::class)
@AssistedInject
class PrivacyFlowNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val lockScreenEntryPoint: LockScreenEntryPoint,
) : BaseFlowNode<PrivacyFlowNode.NavTarget>(
    backstack = BackStack(
        initialElement = NavTarget.Root,
        savedStateMap = buildContext.savedStateMap,
    ),
    buildContext = buildContext,
    plugins = plugins,
) {
    sealed interface NavTarget : Parcelable {
        @Parcelize
        data object Root : NavTarget

        @Parcelize
        data object AutoLockPin : NavTarget
    }

    private val params: PrivacyEntryPoint.Params = inputs()
    private val callback: PrivacyEntryPoint.Callback = callback()

    private val pinGate = object : AutoLockPinGate {
        private val passed = MutableStateFlow(false)
        override val isPassed: StateFlow<Boolean> = passed.asStateFlow()

        override fun requestPin() {
            if (backstack.elements.value.activeElement != NavTarget.AutoLockPin) backstack.push(NavTarget.AutoLockPin)
        }

        override fun consume() {
            passed.value = false
        }

        fun onPinEntered() {
            if (backstack.elements.value.activeElement != NavTarget.AutoLockPin) return
            passed.value = true
            backstack.pop()
        }
    }

    override fun resolve(navTarget: NavTarget, buildContext: BuildContext): Node {
        return when (navTarget) {
            NavTarget.Root -> createNode<PrivacyNode>(buildContext, plugins = listOf(params, callback, pinGate))
            NavTarget.AutoLockPin -> lockScreenEntryPoint.createNode(
                parentNode = this,
                buildContext = buildContext,
                navTarget = LockScreenEntryPoint.Target.Unlock,
                callback = object : LockScreenEntryPoint.Callback {
                    override fun onSetupDone() = pinGate.onPinEntered()
                },
            )
        }
    }

    @Composable
    override fun View(modifier: Modifier) {
        BackstackView()
    }
}

/** M13b audit S3: how the Privacy and security screen asks for the PIN before the auto-lock choice opens. */
interface AutoLockPinGate : Plugin {
    /** Shows the PIN check. [isPassed] turns true once the PIN was entered. */
    fun requestPin()

    val isPassed: StateFlow<Boolean>

    /** The screen has used the pass: the next change asks again. */
    fun consume()
}
