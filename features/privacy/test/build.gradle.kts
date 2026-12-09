/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

// M13b: fakes of the privacy api for other modules' tests (Settings, Element's lock service).
plugins {
    id("io.element.android-library")
}

android {
    namespace = "ca.gureet.stonechat.features.privacy.test"
}

dependencies {
    api(projects.features.privacy.api)
    implementation(projects.libraries.architecture)
    implementation(projects.tests.testutils)
}
