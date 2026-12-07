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
    namespace = "ca.gureet.stonechat.features.inbox.api"
}

dependencies {
    // The inbox takes Element's home callback, so LoggedInFlowNode keeps its callback object unchanged.
    api(projects.features.home.api)
    implementation(projects.libraries.architecture)
    implementation(projects.libraries.matrix.api)
}
