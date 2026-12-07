/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

plugins {
    id("io.element.android-library")
}

android {
    namespace = "ca.gureet.stonechat.features.networks.test"
}

dependencies {
    api(projects.features.networks.api)
    implementation(libs.coroutines.core)
    implementation(projects.libraries.architecture)
    implementation(projects.tests.testutils)
}
