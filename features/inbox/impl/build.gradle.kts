/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

import extension.setupDependencyInjection
import extension.testCommonDependencies

plugins {
    id("io.element.android-compose-library")
    id("kotlin-parcelize")
}

android {
    namespace = "ca.gureet.stonechat.features.inbox.impl"
}

setupDependencyInjection()

dependencies {
    api(projects.features.inbox.api)
    // M7: badges, chips and hidden bridge rooms come from the networks module's RoomOrigins and BridgeRegistry.
    implementation(projects.features.networks.api)
    implementation(projects.features.home.api)
    implementation(projects.features.invite.api)
    implementation(projects.libraries.androidutils)
    implementation(projects.libraries.architecture)
    implementation(projects.libraries.core)
    implementation(projects.libraries.dateformatter.api)
    implementation(projects.libraries.designsystem)
    implementation(projects.libraries.eventformatter.api)
    // M8a: the banners read Element's full-screen-intent and battery presenters.
    implementation(projects.libraries.fullscreenintent.api)
    implementation(projects.libraries.push.api)
    implementation(projects.libraries.indicator.api)
    implementation(projects.libraries.matrix.api)
    implementation(projects.libraries.matrixui)
    implementation(projects.libraries.testtags)
    implementation(projects.libraries.uiStrings)
    implementation(libs.coroutines.core)
    // M7: the network badge loads the bridge's icon like Element's avatars do, with its own letter fallback.
    implementation(libs.coil.compose)

    testCommonDependencies(libs)
    testImplementation(projects.features.invite.test)
    testImplementation(projects.features.networks.test)
    testImplementation(projects.libraries.dateformatter.test)
    testImplementation(projects.libraries.eventformatter.test)
    testImplementation(projects.libraries.indicator.test)
    testImplementation(projects.libraries.matrix.test)
}
