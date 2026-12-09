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

private val galleryNameField = Paparazzi::class.java.getDeclaredField("testName").apply { isAccessible = true }

private const val GALLERY_TREE = "ca.gureet.stonechat.features.themegallery"

// Paparazzi's default density is xxhdpi (480 dpi) for the Nexus 5; Compose previews count in dp at 160 dpi.
private const val DEFAULT_DENSITY = 160f

private val galleryPreviews: List<ComposablePreview<AndroidPreviewInfo>> by lazy {
    AndroidComposablePreviewScanner()
        .scanPackageTrees(GALLERY_TREE)
        .getPreviews()
}

object ThemeGalleryPreviewProvider : TestParameterValuesProvider() {
    override fun provideValues(context: Context): List<ComposablePreview<AndroidPreviewInfo>> = galleryPreviews
}

/**
 * M6: renders the theme gallery (palette sheet, component sheets, chat sample). Night only in M6; M13a added Day.
 * Like NetworksPreviewsTest, but a preview's heightDp sets the image height, so tall sheets are not cut off.
 * Images are named `stonechat_<Preview>_<Night|Day>_0.png`.
 */
@RunWith(TestParameterInjector::class)
class ThemeGalleryPreviewsTest(
    @TestParameter(valuesProvider = ThemeGalleryPreviewProvider::class)
    val preview: ComposablePreview<AndroidPreviewInfo>,
) {
    private val deviceConfig = DeviceConfig.NEXUS_5.copy(
        nightMode = if (preview.previewInfo.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) {
            NightMode.NIGHT
        } else {
            NightMode.NOTNIGHT
        },
        locale = "en",
        softButtons = false,
    )

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = deviceConfig.copy(
            screenHeight = preview.previewInfo.heightDp.takeIf { it >= 0 }
                ?.let { (it * deviceConfig.density.dpiValue / DEFAULT_DENSITY).toInt() }
                ?: deviceConfig.screenHeight,
        ),
        maxPercentDifference = 0.01,
    )

    @Test
    fun snapshot() {
        val id = buildList {
            if (preview.previewInfo.name.isNotEmpty()) add(preview.previewInfo.name)
            add((preview.previewIndex ?: 0).toString())
        }.joinToString("_")
        galleryNameField.set(paparazzi, TestName(packageName = "stonechat", className = preview.methodName.removeSuffix("Preview"), methodName = id))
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

/** Fails the run if the scanner found no gallery preview, so an empty image folder cannot pass as a result. */
class ThemeGalleryPreviewsFoundTest {
    @Test
    fun `gallery previews are found`() {
        assertThat(galleryPreviews).isNotEmpty()
    }
}
