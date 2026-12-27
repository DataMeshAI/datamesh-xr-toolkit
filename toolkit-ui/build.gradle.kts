// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// Compose components (pressable button, hand menu, near menu, dialog, slate, dock, controls) and the theme presets.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

// List, PressVisual and XrCommand parameters compare by equals: a new but equal list skips (docs/performance.md).
composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
}

android {
    namespace = "com.datamesh.xr.toolkit.ui"
    buildFeatures { compose = true }
    // Semantics tests run Compose on the JVM (Robolectric).
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    api(project(":toolkit-commands"))
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.material3)
    // SpatialSoundPlayer: SceneCore spatial audio (a point source on an AudioTrack).
    implementation(libs.xr.scenecore)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.compose.ui.test.manifest)
}
