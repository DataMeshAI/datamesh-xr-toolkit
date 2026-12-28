// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.maintenance"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.example.maintenance"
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
            // The screenshot test writes PNGs here (or to -Pscreenshots=<dir>).
            test.systemProperty("screenshots.dir", project.findProperty("screenshots")?.toString()
                ?: layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
        }
    }
}

// One version for every toolkit module: xrToolkitVersion in gradle.properties.
val xrToolkit = providers.gradleProperty("xrToolkitVersion").get()

dependencies {
    implementation("com.datamesh.xr:toolkit-ui:$xrToolkit")      // components, themes; brings commands, solvers, core
    implementation("com.datamesh.xr:toolkit-voice:$xrToolkit")   // speech to commands
    debugImplementation("com.datamesh.xr:toolkit-sim:$xrToolkit") // simulated hands: debug builds only
    implementation(libs.xr.scenecore)                              // the glTF model (Full Space only)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material.icons.core)
    implementation(libs.activity.compose)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
