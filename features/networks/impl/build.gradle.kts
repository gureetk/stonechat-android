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
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "ca.gureet.stonechat.features.networks.impl"
}

setupDependencyInjection()

dependencies {
    api(projects.features.networks.api)
    implementation(projects.libraries.architecture)
    implementation(projects.libraries.core)
    implementation(projects.libraries.designsystem)
    implementation(projects.libraries.matrix.api)
    implementation(projects.libraries.qrcode)
    // M9: the coral pill button of the first-run screens.
    implementation(projects.libraries.stonechatui)
    implementation(projects.libraries.uiStrings)
    implementation(projects.libraries.network)
    implementation(projects.libraries.sessionStorage.api)
    implementation(libs.coroutines.core)
    implementation(platform(libs.network.okhttp.bom))
    implementation(libs.network.okhttp.okhttp)
    implementation(libs.serialization.json)
    // M15: the cookie login's web view (WebViewCompat, WebViewFeature, ProfileStore). Already in the catalog.
    implementation(libs.androidx.webkit)

    testCommonDependencies(libs)
    testImplementation(projects.features.networks.test)
    testImplementation(projects.libraries.androidutils)
    testImplementation(projects.libraries.matrix.test)
    testImplementation(projects.libraries.previewutils)
    testImplementation(projects.libraries.preferences.test)
    testImplementation(projects.libraries.sessionStorage.test)
    testImplementation(platform(libs.network.okhttp.bom))
    testImplementation(libs.network.mockwebserver)
    testImplementation(libs.network.okhttp.logging)
}

tasks.withType<Test>().configureEach {
    // The rig test (BridgeRigTest) reads these. Without them it skips itself.
    listOf("RIG_HOMESERVER", "RIG_USER_ID", "RIG_USER_TOKEN", "RIG_FRESH_USER_ID", "RIG_FRESH_USER_TOKEN", "RIG_OUTSIDER_ROOM_ID").forEach { name ->
        System.getenv(name)?.let { environment(name, it) }
    }
    // M7: the rooms of stonechat/testrig/scripts/make_fixtures.py (--mode rig). Room IDs and the bot's ID, no tokens.
    System.getenv().filterKeys { it.startsWith("RIG_FIX_") || it == "RIG_NETWORK_ID" || it == "RIG_BOT_USER_ID" }
        .forEach { (name, value) -> environment(name, value) }
}
