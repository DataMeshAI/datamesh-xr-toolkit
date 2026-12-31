// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// Hand input (sources, recognizers, poke) and the small vector maths everything else builds on.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.datamesh.xr.toolkit.core"
    testOptions.unitTests.all { test ->
        // ConformanceTest verifies the fixtures in conformance/ (and the sample's bundled recording it replays), so they
        // are inputs: editing them re-runs the tests. -Pconformance.write=true makes it rewrite them instead.
        test.inputs.dir(rootProject.file("conformance")).withPropertyName("conformanceFixtures")
        test.inputs.file(rootProject.file("sample/src/main/assets/recordings/hand-menu-poke.jsonl")).withPropertyName("handMenuRecording")
        test.systemProperty("conformance.write", project.findProperty("conformance.write")?.toString() ?: "false")
    }
}

dependencies {
    // The UI description format (docs/spec/ui.md): plain Kotlin/JVM, so apps get it with core.
    api(project(":toolkit-spec"))
    // ArCoreHandSource takes a Jetpack XR Session.
    api(libs.xr.arcore)
    implementation(libs.xr.scenecore)
    api(libs.coroutines.core)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    // Tests that lay out real hand-menu buttons (test scope only; the library itself depends on no other module).
    testImplementation(project(":toolkit-commands"))
    // The flight-sticks conformance cases (test scope only).
    testImplementation(project(":toolkit-kit-game"))
}
