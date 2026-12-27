// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// Jetpack Microbenchmark of the pure per-frame paths on ART (docs/performance.md). Not published and not part of the
// normal build: settings.gradle.kts includes it only with -Pbenchmark=true, so CI never builds it.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.datamesh.xr.toolkit.benchmark"
    defaultConfig {
        testInstrumentationRunner = "androidx.benchmark.junit4.AndroidBenchmarkRunner"
        // Emulator and debuggable-build numbers are only good for comparisons between runs; say so instead of failing.
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR,DEBUGGABLE"
    }
    // The workload: the conformance recordings and the sample's hand-menu recording.
    sourceSets.getByName("androidTest").assets.srcDir(rootProject.file("conformance"))
    sourceSets.getByName("androidTest").assets.srcDir(rootProject.file("sample/src/main/assets/recordings"))
}

dependencies {
    androidTestImplementation(project(":toolkit-core"))
    androidTestImplementation(project(":toolkit-solvers"))
    androidTestImplementation(project(":toolkit-commands"))
    androidTestImplementation("androidx.benchmark:benchmark-junit4:1.4.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
