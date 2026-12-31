// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

import com.android.build.api.dsl.LibraryExtension
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import com.android.build.api.variant.LibraryAndroidComponentsExtension
import com.android.build.api.variant.ScopedArtifacts
import com.android.build.api.artifact.ScopedArtifact
import kotlinx.validation.api.dump
import kotlinx.validation.api.filterOutNonPublic
import kotlinx.validation.api.loadApiFromJvmClasses

buildscript {
    // What the binary-compatibility-validator loads at run time to read compiled classes (see apiBuild below).
    dependencies {
        classpath(libs.kotlin.metadata.jvm)
        classpath(libs.asm.tree)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    // AGP 9 compiles Kotlin itself (built-in Kotlin); this only puts the Kotlin Gradle plugin of the catalog's Kotlin
    // version on the build classpath, so the compiler matches the Compose compiler plugin.
    alias(libs.plugins.kotlin.android) apply false
    // toolkit-spec is a plain Kotlin/JVM library (no Android), so the UI description tools run anywhere.
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.maven.publish) apply false
    alias(libs.plugins.dokka) apply false
    // Only its API dump library is used (see apiBuild below); the plugin itself is not applied.
    alias(libs.plugins.binary.compatibility.validator) apply false
}

// Settings shared by every library module (toolkit-*).
subprojects {
    pluginManager.withPlugin("com.android.library") {
        extensions.configure<LibraryExtension> {
            // Compose 1.12+ needs API 37.1 to compile against (consumers need the same compileSdk).
            compileSdk { version = release(37) { minorApiLevel = 1 } }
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
    // Allocation budget tests (docs/performance.md): a shared test-only helper, never published, and unit-test JVMs
    // without escape analysis, which would hide short-lived objects that ART still allocates.
    if (name in setOf("toolkit-core", "toolkit-solvers", "toolkit-commands", "toolkit-ui", "toolkit-render", "toolkit-kit-game")) {
        pluginManager.withPlugin("com.android.library") {
            extensions.configure<LibraryExtension> {
                sourceSets.getByName("test").kotlin.srcDir(rootProject.file("toolkit-core/src/sharedTest/kotlin"))
                testOptions.unitTests.all { test ->
                    test.jvmArgs("-XX:-DoEscapeAnalysis")
                    // The budget tests replay the conformance recordings.
                    test.inputs.dir(rootProject.file("conformance")).withPropertyName("allocationWorkload")
                }
            }
        }
    }
    // Built-in Kotlin (AGP 9): the `kotlin` extension comes with the Android plugin.
    pluginManager.withPlugin("com.android.base") {
        extensions.configure<KotlinAndroidProjectExtension> {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
            // Kotlin 2.2 compiles interface methods with a body as JVM default methods by default. Keep the earlier
            // DefaultImpls-only form, so the public API (and api/*.api) of existing interfaces stays as it was.
            compilerOptions.jvmDefault.set(JvmDefaultMode.DISABLE)
            if (pluginManager.hasPlugin("com.android.library")) explicitApi()
        }
    }
    // Public API dumps live in each library module's api/ directory: ./gradlew apiDump after an intended change,
    // ./gradlew apiCheck (part of `check`) fails on any other change. The binary-compatibility-validator plugin does not
    // see AGP 9's built-in Kotlin, so its dump library runs here on the release variant's classes (same format).
    pluginManager.withPlugin("com.android.library") {
        val built = layout.buildDirectory.file("api/${project.name}.api")
        val apiBuild = tasks.register<ApiBuildTask>("apiBuild") { output.set(built) }
        extensions.configure<LibraryAndroidComponentsExtension> {
            onVariants(selector().withBuildType("release")) { variant ->
                variant.artifacts.forScope(ScopedArtifacts.Scope.PROJECT)
                    .use(apiBuild).toGet(ScopedArtifact.CLASSES, ApiBuildTask::jars, ApiBuildTask::dirs)
            }
        }
        registerApiCheckAndDump(apiBuild)
    }
    // Plain Kotlin/JVM libraries (toolkit-spec): the same explicit API mode, JDK 17 target and API dump as the Android
    // libraries, and a testDebugUnitTest task, so the root's `testDebugUnitTest` (what CI runs) runs their tests too.
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        extensions.configure<KotlinJvmProjectExtension> {
            explicitApi()
            compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
            // Compile against the JDK 17 API even on a newer JDK, as CI's JDK 17 would.
            compilerOptions.freeCompilerArgs.add("-Xjdk-release=17")
        }
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        tasks.register("testDebugUnitTest") {
            group = "verification"
            description = "Runs the unit tests (the JVM `test` task), under the name the Android modules use."
            dependsOn("test")
        }
        val apiBuild = tasks.register<ApiBuildTask>("apiBuild") {
            output.set(layout.buildDirectory.file("api/${project.name}.api"))
            dependsOn("classes")
            dirs.add(layout.buildDirectory.dir("classes/kotlin/main"))
        }
        registerApiCheckAndDump(apiBuild)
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

/** Registers apiCheck (part of `check`) and apiDump for a library whose API [apiBuild] writes. */
fun Project.registerApiCheckAndDump(apiBuild: TaskProvider<ApiBuildTask>) {
    val dump = layout.projectDirectory.file("api/${project.name}.api")
    tasks.register<ApiCheckTask>("apiCheck") {
        group = "verification"
        description = "Checks the public API against the dump in api/."
        generated.set(apiBuild.flatMap { it.output })
        expected.set(dump)
    }
    tasks.register<Copy>("apiDump") {
        group = "other"
        description = "Writes the public API dump to api/."
        from(apiBuild.flatMap { it.output })
        into(layout.projectDirectory.dir("api"))
    }
    tasks.named("check") { dependsOn("apiCheck") }
}

/** Writes the public API of a library's compiled classes in the binary-compatibility-validator format. */
abstract class ApiBuildTask : DefaultTask() {
    @get:InputFiles abstract val jars: ListProperty<RegularFile>
    @get:InputFiles abstract val dirs: ListProperty<Directory>
    @get:OutputFile abstract val output: RegularFileProperty

    @TaskAction
    fun build() {
        val classFiles = dirs.get().flatMap { d -> d.asFile.walk().filter { it.isFile && it.name.endsWith(".class") }.toList() }
        val fromDirs = classFiles.map { it.readBytes() }
        val fromJars = jars.get().flatMap { j ->
            java.util.jar.JarFile(j.asFile).use { jar ->
                jar.entries().toList().filter { it.name.endsWith(".class") }.map { e -> jar.getInputStream(e).use { it.readBytes() } }
            }
        }
        val api = (fromDirs + fromJars).asSequence().map { java.io.ByteArrayInputStream(it) }
            .loadApiFromJvmClasses().filterOutNonPublic()
        output.get().asFile.apply { parentFile.mkdirs() }.bufferedWriter().use { api.dump(it) }
    }
}

/** Fails when the generated API differs from the committed dump. */
abstract class ApiCheckTask : DefaultTask() {
    @get:InputFile abstract val generated: RegularFileProperty
    @get:InputFile abstract val expected: RegularFileProperty

    @TaskAction
    fun check() {
        val want = expected.get().asFile.readText().replace("\r\n", "\n").trimEnd()
        val got = generated.get().asFile.readText().replace("\r\n", "\n").trimEnd()
        if (want != got) {
            val w = want.lines().toSet(); val g = got.lines().toSet()
            val diff = (w - g).map { "- $it" } + (g - w).map { "+ $it" }
            throw GradleException("API differs from ${expected.get().asFile} (run ./gradlew apiDump after an intended change):\n" +
                diff.take(80).joinToString("\n"))
        }
    }
}
