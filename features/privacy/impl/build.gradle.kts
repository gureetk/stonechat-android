/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

import extension.setupDependencyInjection
import extension.testCommonDependencies

// M13b: the Privacy and security screen, its settings store, the auto-lock rule bound for Element's lock service, and the
// "Hide content in recent apps" holder that MainActivity installs.
plugins {
    id("io.element.android-compose-library")
    id("kotlin-parcelize")
}

android {
    namespace = "ca.gureet.stonechat.features.privacy.impl"
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

setupDependencyInjection()

dependencies {
    api(projects.features.privacy.api)
    implementation(projects.features.lockscreen.api)
    implementation(projects.libraries.androidutils)
    implementation(projects.libraries.architecture)
    implementation(projects.libraries.core)
    implementation(projects.libraries.designsystem)
    implementation(projects.libraries.preferences.api)
    implementation(projects.libraries.stonechatui)
    implementation(projects.libraries.uiStrings)
    implementation(libs.androidx.datastore.preferences)

    testCommonDependencies(libs, true)
    testImplementation(projects.features.privacy.test)
    testImplementation(projects.features.lockscreen.test)
    testImplementation(projects.libraries.preferences.test)
}
