// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// Optional: the game kit (docs/kit-game.md). For now the stick logic only: each axis's own travel, dead zone, cross
// cone and expo (AxisShape, StickShaping) and two-hand flight sticks on PinchDragStick. Plain logic, no Compose.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.datamesh.xr.toolkit.kit.game"
}

dependencies {
    api(project(":toolkit-core"))

    testImplementation(libs.junit)
}
