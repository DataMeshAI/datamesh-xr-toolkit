// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

// Placement maths: hand constraint, head follow, panel-attached (orbiter) placement, panel coordinate frames.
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

    testImplementation(libs.junit)
    testImplementation(project(":toolkit-commands"))
}
