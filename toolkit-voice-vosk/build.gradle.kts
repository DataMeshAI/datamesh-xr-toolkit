// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

// Optional: Vosk offline speech recognition as a SpeechEngine. Brings Vosk's native libraries (about 9 MB per ABI);
// the app downloads a model, none is bundled.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.datamesh.xr.toolkit.voice.vosk"
}

dependencies {
    api(project(":toolkit-voice"))
    // Vosk (Apache-2.0). Its POM brings JNA 5.13.0 as an AAR (Apache-2.0 / LGPL-2.1 dual licence). See NOTICE.
    api(libs.vosk.android)

    testImplementation(libs.junit)
    // org.json is part of Android; the JVM unit tests need a real implementation.
    testImplementation(libs.json)
}
