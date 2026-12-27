// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// Placement maths: hand constraint, head follow, near-menu follow and pin, tap to place, world anchors, panel-attached
// (orbiter) placement, panel coordinate frames.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.datamesh.xr.toolkit.solvers"
}

dependencies {
    api(project(":toolkit-core"))
    // ArCoreWorldAnchors converts between perception space and ActivitySpace, and hands out SceneCore AnchorSpaces.
    api(libs.xr.scenecore)

    testImplementation(libs.junit)
    testImplementation(project(":toolkit-commands"))
}
