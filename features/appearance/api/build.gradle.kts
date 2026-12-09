/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

// M13a: the Appearance screen's entry point (theme and launcher icon), opened from Settings.
plugins {
    id("io.element.android-library")
}

android {
    namespace = "ca.gureet.stonechat.features.appearance.api"
}

dependencies {
    implementation(projects.libraries.architecture)
}
