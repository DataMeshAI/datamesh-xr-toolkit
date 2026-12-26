// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

// Hand input (sources, recognizers, poke) and the small vector maths everything else builds on.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.datamesh.xr.toolkit.core"
}

dependencies {
    // ArCoreHandSource takes a Jetpack XR Session.
    api(libs.xr.arcore)
    implementation(libs.xr.scenecore)
    api(libs.coroutines.core)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    // Tests that lay out real hand-menu buttons (test scope only; the library itself depends on no other module).
    testImplementation(project(":toolkit-commands"))
}
