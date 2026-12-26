// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

// Simulated hands for the emulator and tests. Add it as debugImplementation: it is not meant for release builds.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.datamesh.xr.toolkit.sim"
    buildFeatures { compose = true }
}

dependencies {
    api(project(":toolkit-core"))
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(project(":toolkit-commands"))
}
