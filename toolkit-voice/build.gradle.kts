// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

// Voice: a pluggable speech-engine interface, the platform SpeechRecognizer adapter, and matching phrases to commands.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.datamesh.xr.toolkit.voice"
}

dependencies {
    api(project(":toolkit-commands"))
    api(libs.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}
