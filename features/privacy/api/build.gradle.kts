/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

import extension.testCommonDependencies

// M13b: Privacy and security: the settings (auto-lock, hide in recent apps), the auto-lock rule that Element's lock
// service follows, and the screen's entry point.
plugins {
    id("io.element.android-library")
}

android {
    namespace = "ca.gureet.stonechat.features.privacy.api"
}

dependencies {
    api(libs.coroutines.core)
    implementation(projects.libraries.architecture)

    testCommonDependencies(libs)
}
