// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// Optional: the industrial kit (industrial/1.0) for toolkit-render: a trend readable on glasses, a part highlighted,
// the app's cutaway model, a voice field and a manually read number (docs/kit-industrial.md). Not in the core.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
}

android {
    namespace = "com.datamesh.xr.toolkit.kit.industrial"
    buildFeatures { compose = true }
    testOptions.unitTests {
        // Semantics and screenshot tests run Compose on the JVM (Robolectric).
        isIncludeAndroidResources = true
        all { test ->
            // The kit's screenshots go to build/screenshots, or to -PkitScreenshots=<dir>.
            test.systemProperty("screenshots.dir", project.findProperty("kitScreenshots")?.toString()
                ?: layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
            // The tests use the pump views of conformance/ui.
            test.inputs.dir(rootProject.file("conformance/ui")).withPropertyName("uiFixtures")
        }
    }
}

dependencies {
    api(project(":toolkit-render"))
    api(project(":toolkit-solvers"))
    // Read-backs are spoken through toolkit-voice's SpokenFeedback; dictation comes as the host's unmatched speech.
    api(project(":toolkit-voice"))
    implementation(platform(libs.compose.bom))
    // IndustrialScene: one SceneCore panel per highlight.
    implementation(libs.xr.scenecore)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.compose.ui.test.manifest)
}
