// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

// Compose components (pressable button, hand menu, near menu, dialog, slate, dock, controls) and the theme presets.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.datamesh.xr.toolkit.ui"
    buildFeatures { compose = true }
    // Robolectric semantics tests (TalkBack roles, states, ranges) need the merged test manifest and resources.
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    api(project(":toolkit-commands"))
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.material3)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.compose.ui.test.manifest)
}
