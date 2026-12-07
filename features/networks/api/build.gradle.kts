/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

import extension.testCommonDependencies

plugins {
    id("io.element.android-library")
}

android {
    namespace = "ca.gureet.stonechat.features.networks.api"
}

dependencies {
    api(projects.libraries.matrix.api)
    api(libs.coroutines.core)
    implementation(projects.libraries.architecture)

    testCommonDependencies(libs)
}
