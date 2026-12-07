/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.uitests

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.TestName
import com.android.resources.NightMode
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.google.testing.junit.testparameterinjector.TestParameterValuesProvider
import io.element.android.compound.theme.ElementTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview

private val testNameField = Paparazzi::class.java.getDeclaredField("testName").apply { isAccessible = true }

// M6: widened from ...features.networks to every Stonechat feature, as the M5 brief asks, so M5's inbox previews are picked up too.
// The theme gallery has its own harness (ThemeGalleryPreviewsTest: tall sheets), so it is left out here.
private const val PACKAGE_TREE = "ca.gureet.stonechat.features"
private const val GALLERY_PACKAGE = "ca.gureet.stonechat.features.themegallery"

private val previews: List<ComposablePreview<AndroidPreviewInfo>> by lazy {
    AndroidComposablePreviewScanner()
        .scanPackageTrees(PACKAGE_TREE)
        .getPreviews()
        .filterNot { it.declaringClass.startsWith(GALLERY_PACKAGE) }
}

object NetworksPreviewProvider : TestParameterValuesProvider() {
    override fun provideValues(context: Context): List<ComposablePreview<AndroidPreviewInfo>> = previews
}

/**
 * One image per preview and per preview state, named `stonechat_<Preview>_<Day|Night>_<index>.png`.
 * Adapted from Element's tests/uitests ScreenshotTest: English only, Nexus 5 size.
 */
@RunWith(TestParameterInjector::class)
class NetworksPreviewsTest(
    @TestParameter(valuesProvider = NetworksPreviewProvider::class)
    val preview: ComposablePreview<AndroidPreviewInfo>,
) {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_5.copy(
            nightMode = if (preview.previewInfo.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) {
                NightMode.NIGHT
            } else {
                NightMode.NOTNIGHT
            },
            locale = "en",
            softButtons = false,
        ),
        maxPercentDifference = 0.01,
    )

    @Test
    fun snapshot() {
        // Same trick as Element's ScreenshotTest: name the file after the preview, not after the parameterised test.
        val id = buildList {
            if (preview.previewInfo.name.isNotEmpty()) add(preview.previewInfo.name)
            add((preview.previewIndex ?: 0).toString())
        }.joinToString("_")
        testNameField.set(paparazzi, TestName(packageName = "stonechat", className = preview.methodName.removeSuffix("Preview"), methodName = id))
        paparazzi.snapshot {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                ElementTheme {
                    Box(modifier = Modifier.background(ElementTheme.colors.bgCanvasDefault)) {
                        preview()
                    }
                }
            }
        }
    }
}

/** Fails the run if the scanner found nothing, so an empty image folder cannot pass as a result. */
class NetworksPreviewsFoundTest {
    @Test
    fun `previews are found`() {
        assertThat(previews).isNotEmpty()
    }
}
