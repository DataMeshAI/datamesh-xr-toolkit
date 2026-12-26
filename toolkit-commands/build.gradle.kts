// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

// Commands defined once and shown by a presenter (dock, hand menu, voice), the hand-menu engine and its layout.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.datamesh.xr.toolkit.commands"
}

dependencies {
    api(project(":toolkit-core"))
    api(project(":toolkit-solvers"))
    api(platform(libs.compose.bom))
    // XrCommand carries an ImageVector icon.
    api(libs.compose.ui)

    testImplementation(libs.junit)
    testImplementation(project(":toolkit-sim"))
}
