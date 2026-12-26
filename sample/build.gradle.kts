// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

// Sample app: the component gallery, a hand-menu demo driven by the simulated hand, and a voice-command demo.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.datamesh.xr.toolkit.sample"
    compileSdk = 36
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
            // Gallery screenshots (Robolectric, native graphics) are written to build/screenshots, or to -Pscreenshots=<dir>.
            test.systemProperty("screenshots.dir", project.findProperty("screenshots")?.toString()
                ?: layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
        }
    }
}

dependencies {
    implementation(project(":toolkit-ui"))
    implementation(project(":toolkit-voice"))
    // A sample may use the simulator in every build; in your app, prefer debugImplementation.
    implementation(project(":toolkit-sim"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.activity.compose)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
