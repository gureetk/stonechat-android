/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

import extension.setupDependencyInjection
import extension.testCommonDependencies

// M14: notifications through ntfy (UnifiedPush): the push status and its calculator, the "Set up notifications" screen, the
// Delivery card of Element's Notifications screen, and the "Never use the public gateway" setting the UnifiedPush receiver reads.
plugins {
    id("io.element.android-compose-library")
}

android {
    namespace = "ca.gureet.stonechat.features.push.impl"
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

setupDependencyInjection()

dependencies {
    api(projects.features.push.api)
    implementation(projects.libraries.androidutils)
    implementation(projects.libraries.architecture)
    implementation(projects.libraries.core)
    implementation(projects.libraries.designsystem)
    implementation(projects.libraries.matrix.api)
    implementation(projects.libraries.permissions.api)
    implementation(projects.libraries.preferences.api)
    implementation(projects.libraries.push.api)
    // The test button waits on Element's DiagnosticPushHandler, as Element's PushLoopbackTest does. It is public, but lives in
    // the push implementation module.
    implementation(projects.libraries.push.impl)
    implementation(projects.libraries.pushproviders.api)
    implementation(projects.libraries.pushstore.api)
    // The own-gateway switch, its failures and the default gateway's host.
    implementation(projects.libraries.pushproviders.unifiedpush)
    implementation(projects.libraries.stonechatui)
    implementation(projects.libraries.uiStrings)
    implementation(projects.services.appnavstate.api)
    implementation(projects.services.toolbox.api)
    implementation(libs.androidx.datastore.preferences)

    testCommonDependencies(libs)
    testImplementation(projects.features.push.test)
    testImplementation(projects.libraries.matrix.test)
    testImplementation(projects.libraries.permissions.test)
    testImplementation(projects.libraries.preferences.test)
    testImplementation(projects.libraries.push.test)
    testImplementation(projects.libraries.pushproviders.test)
    testImplementation(projects.services.appnavstate.test)
    testImplementation(projects.services.toolbox.test)
}
