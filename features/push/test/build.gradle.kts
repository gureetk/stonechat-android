/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

// M14: fakes of the push status api for other modules' tests (inbox, Settings, Element's LoggedInPresenter).
plugins {
    id("io.element.android-compose-library")
}

android {
    namespace = "ca.gureet.stonechat.features.push.test"
}

dependencies {
    api(projects.features.push.api)
    implementation(libs.coroutines.core)
    implementation(projects.libraries.architecture)
    implementation(projects.tests.testutils)
}
