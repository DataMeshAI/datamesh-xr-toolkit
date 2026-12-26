// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

import com.android.build.gradle.LibraryExtension
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.maven.publish) apply false
    alias(libs.plugins.dokka) apply false
    alias(libs.plugins.binary.compatibility.validator)
}

// Public API dumps live in each library module's api/ directory: ./gradlew apiDump after an intended change,
// ./gradlew apiCheck (part of `check`) fails on any other change.
apiValidation {
    ignoredProjects += listOf("sample")
}

// Settings shared by every library module (toolkit-*).
subprojects {
    pluginManager.withPlugin("com.android.library") {
        extensions.configure<LibraryExtension> {
            compileSdk = 36
            defaultConfig {
                minSdk = 30
                consumerProguardFiles("consumer-rules.pro")
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            lint {
                warningsAsErrors = false
                abortOnError = true
            }
        }
    }
    pluginManager.withPlugin("org.jetbrains.kotlin.android") {
        extensions.configure<KotlinAndroidProjectExtension> {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
            if (pluginManager.hasPlugin("com.android.library")) explicitApi()
        }
    }
    pluginManager.withPlugin("com.vanniktech.maven.publish") {
        extensions.configure<MavenPublishBaseExtension> {
            // Coordinates and POM come from gradle.properties (GROUP, VERSION_NAME, POM_*) and each module's
            // gradle.properties (POM_ARTIFACT_ID, POM_NAME). Sources and javadoc (Dokka) jars are added automatically.
            // JitPack (JITPACK=true) serves modules as com.github.DataMeshAI.datamesh-xr-toolkit:<artifactId>:<tag>.
            // Publish under exactly those coordinates so the dependencies between modules in each POM resolve there too.
            if (System.getenv("JITPACK") == "true") {
                coordinates(
                    groupId = "com.github.DataMeshAI.datamesh-xr-toolkit",
                    artifactId = project.property("POM_ARTIFACT_ID").toString(),
                    version = System.getenv("VERSION") ?: project.property("VERSION_NAME").toString(),
                )
            }
            publishToMavenCentral()
            // Sign only when a key is supplied (CI secrets ORG_GRADLE_PROJECT_signingInMemoryKey*), so local and
            // JitPack builds (publishToMavenLocal) work without one. Maven Central rejects unsigned uploads.
            if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
        }
    }
}
