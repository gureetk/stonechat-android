/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

import extension.testCommonDependencies

// M9: the first-run pieces that more than one module draws: the coral pill button and the welcome screen.
plugins {
    id("io.element.android-compose-library")
}

android {
    namespace = "ca.gureet.stonechat.libraries.stonechatui"
}

dependencies {
    implementation(projects.libraries.designsystem)

    // M13b: SecureWindowFlag's tests moved here with it.
    testCommonDependencies(libs)
}
