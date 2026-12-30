// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// The renderer of the UI description format (docs/render.md): shows a parsed description with toolkit-ui's
// components, runs only registered actions and reads data only from the app's data source.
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
    namespace = "com.datamesh.xr.toolkit.render"
    buildFeatures { compose = true }
    testOptions.unitTests {
        // Semantics and screenshot tests run Compose on the JVM (Robolectric).
        isIncludeAndroidResources = true
        all { test ->
            // The pump views' screenshots go to build/screenshots, or to -PrenderScreenshots=<dir>.
            test.systemProperty("screenshots.dir", project.findProperty("renderScreenshots")?.toString()
                ?: layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
            // The screenshot tests render the pump views of conformance/ui.
            test.inputs.dir(rootProject.file("conformance/ui")).withPropertyName("uiFixtures")
            // -Pconformance.write=true makes UiPlaceConformanceTest rewrite the ui-place cases instead of verifying them.
            test.systemProperty("conformance.write", project.findProperty("conformance.write")?.toString() ?: "false")
        }
    }
}

dependencies {
    api(project(":toolkit-spec"))
    api(project(":toolkit-ui"))
    // Glyphs for the format's icon names; the few it lacks are drawn in code (XrUiGlyphs).
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material.icons.core)
    // XrUiSpatialPanels: one SceneCore panel per card, at its slot's pose.
    implementation(libs.xr.scenecore)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.compose.ui.test.manifest)
    // The host's commands feed VoiceCommands (test scope only: the renderer does not depend on voice).
    testImplementation(project(":toolkit-voice"))
    // The full check drives simulated hands (test scope only: simulated hands never ship in a release build).
    testImplementation(project(":toolkit-sim"))
}
