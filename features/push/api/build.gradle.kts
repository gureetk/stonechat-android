/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

// M14: the push status (one model for the inbox banner, the Notifications screen's Delivery card and the Settings row),
// the recorder Element's LoggedInPresenter hands its registration result to, and the entry point of the setup screen.
plugins {
    id("io.element.android-compose-library")
}

android {
    namespace = "ca.gureet.stonechat.features.push.api"
}

dependencies {
    api(libs.coroutines.core)
    implementation(projects.libraries.architecture)
}
