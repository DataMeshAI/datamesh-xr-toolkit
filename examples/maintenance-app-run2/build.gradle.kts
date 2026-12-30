// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

plugins {
    alias(libs.plugins.android.application) apply false
    // The Android Gradle Plugin 9 compiles Kotlin itself; this only puts the catalog's Kotlin version on the build
    // classpath, so the compiler matches the Compose compiler plugin.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
