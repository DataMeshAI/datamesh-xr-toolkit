// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.pumpalarm"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.example.pumpalarm"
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
    // The pump model is already compressed (JPEG textures); storing it uncompressed lets SceneCore read it directly.
    androidResources { noCompress += "glb" }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { test ->
            // The screenshot test writes PNGs here (or to -Pscreenshots=<dir>).
            test.systemProperty("screenshots.dir", project.findProperty("screenshots")?.toString()
                ?: layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
            // HotSpot's escape analysis hides allocations that ART makes; PumpArrowTest measures without it.
            test.jvmArgs("-XX:-DoEscapeAnalysis")
        }
    }
}

// One version for every toolkit module: xrToolkitVersion in gradle.properties.
val xrToolkit = providers.gradleProperty("xrToolkitVersion").get()

dependencies {
    implementation("com.datamesh.xr:toolkit-render:$xrToolkit")  // UI descriptions; brings spec, ui and below
    implementation("com.datamesh.xr:toolkit-voice:$xrToolkit")   // speech to commands
    implementation("com.datamesh.xr:toolkit-kit-industrial:$xrToolkit")   // the industrial kit: trend, cutaway, fields
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)

    testImplementation("com.datamesh.xr:toolkit-sim:$xrToolkit")   // simulated hands for the full check: tests only
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)   // the test activity for the Robolectric tests
}
