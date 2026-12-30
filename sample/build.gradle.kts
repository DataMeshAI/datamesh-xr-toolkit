// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// Sample app: the component gallery, the hand-menu, placement and far-pinch demos (simulated hand and room, or the
// device's hands, head pose and anchors in Device mode on Android XR), and a voice-command demo.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.datamesh.xr.toolkit.sample"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.datamesh.xr.toolkit.sample"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { test ->
            // The test classes share one JVM: each screenshot test tears its activities down (ShotActivities), so no
            // Compose effect or simulator ticker is left to stall or shift the next one.
            // Gallery screenshots (Robolectric, native graphics) are written to build/screenshots, or to -Pscreenshots=<dir>.
            test.systemProperty("screenshots.dir", project.findProperty("screenshots")?.toString()
                ?: layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
            // BlockFramesTest records the docs' building-block previews only when given -Pblocks=<dir>
            // (scripts/record-blocks.sh); otherwise it is skipped.
            project.findProperty("blocks")?.let { test.systemProperty("blocks.dir", it.toString()) }
            // Recording reruns whenever asked, even with unchanged inputs.
            if (project.hasProperty("blocks")) test.outputs.upToDateWhen { false }
        }
    }
}

dependencies {
    implementation(project(":toolkit-ui"))
    // The pump views of the UI description format in Device mode (the uiView extra).
    implementation(project(":toolkit-render"))
    implementation(project(":toolkit-voice"))
    // A sample may use the simulator in every build; in your app, prefer debugImplementation.
    implementation(project(":toolkit-sim"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.activity.compose)
    implementation(libs.coroutines.android)
    // Device mode: the Jetpack XR session, SceneCore panels, ARCore hands, planes and anchors.
    implementation(libs.xr.scenecore)
    implementation(libs.xr.arcore)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
}
