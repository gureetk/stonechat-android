/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

// Renders every Compose preview of Stonechat's networks screens with Paparazzi, the same tool Element's
// tests/uitests uses. Element's module only scans io.element.android packages, so Stonechat has its own.
// CI runs `recordPaparazziDebug` here and commits the images to stonechat/build-log/img/ (see stonechat-build.yml).
// The images are not kept under src/test/snapshots, which Git LFS would take.
plugins {
    id("io.element.android-compose-library")
    alias(libs.plugins.paparazzi)
}

android {
    namespace = "ca.gureet.stonechat.features.networks.uitests"
}

tasks.withType<Test>().configureEach {
    failOnNoDiscoveredTests = false
}

dependencies {
    // Same Guava workaround as tests/uitests (https://github.com/cashapp/paparazzi/issues/906).
    constraints.add("testImplementation", "com.google.guava:guava") {
        attributes {
            attribute(
                TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE,
                objects.named(TargetJvmEnvironment::class.java, TargetJvmEnvironment.STANDARD_JVM)
            )
        }
        because("LayoutLib and sdk-common depend on Guava's -jre published variant.")
    }

    implementation(projects.features.networks.impl)
    // M5: the scan covers every Stonechat feature package, so the inbox previews render here too.
    implementation(projects.features.inbox.impl)
    implementation(projects.libraries.designsystem)
    // M9: the welcome screen's previews.
    implementation(projects.libraries.stonechatui)
    // M10: the chat title, bubbles and composer previews live in the messages module (some of what they draw is internal to it).
    implementation(projects.features.messages.impl)
    // M13a: the Appearance screen's previews.
    implementation(projects.features.appearance.impl)
    // M13b: the Settings root (ca.gureet.stonechat.features.settings in the preferences module), Privacy and security, and
    // Element's app-lock screens wrapped in ca.gureet.stonechat.features.lockscreen.
    implementation(projects.features.preferences.impl)
    implementation(projects.features.privacy.impl)
    implementation(projects.features.lockscreen.impl)
    // M14: "Set up notifications" and the Delivery card.
    implementation(projects.features.push.impl)

    testImplementation(libs.test.junit)
    testImplementation(libs.test.parameter.injector)
    testImplementation(libs.test.truth)
    testImplementation(libs.test.composable.preview.scanner)
}
