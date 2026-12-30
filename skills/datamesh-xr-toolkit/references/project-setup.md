# Setting up a project

The smallest Gradle setup that builds an app on the toolkit, runs its unit tests and renders Robolectric screenshots.
The [starter template](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/templates/starter) is the full,
tested example of the same files; when in doubt, copy from it.

## Versions

The current toolkit version is the one in the Setup block of [SKILL.md](../SKILL.md). Every `com.datamesh.xr` module
is released together under one version: use the same version for all of them. To see which versions exist, read the
Maven Central metadata:
`https://repo1.maven.org/maven2/com/datamesh/xr/toolkit-core/maven-metadata.xml`.

Known-good versions of the rest, from the starter template's `gradle/libs.versions.toml`:

```toml
[versions]
agp = "9.5.3"
kotlin = "2.2.20"
composeBom = "2026.12.00"
activityCompose = "1.9.3"
junit = "4.13.2"
robolectric = "4.14.1"

[libraries]
compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
compose-material-icons-core = { module = "androidx.compose.material:material-icons-core" }
activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
junit = { module = "junit:junit", version.ref = "junit" }
robolectric = { module = "org.robolectric:robolectric", version.ref = "robolectric" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
```

The toolkit needs compileSdk 37.1, the Android Gradle Plugin 9.1 or later, Kotlin 2.2 or later and minSdk 30. Build
with JDK 17 or newer and Gradle 9.6.1: copy `gradlew` and `gradle/wrapper/` from the starter template, or run
`gradle wrapper --gradle-version 9.6.1` with an installed Gradle. Put the catalog above in `gradle/libs.versions.toml`.

The files below, the catalog, a wrapper and a `local.properties` pointing at the Android SDK (or the `ANDROID_HOME`
environment variable) are all a project needs to build the examples in [SKILL.md](../SKILL.md) and run the tests in
[verification.md](verification.md).

## gradle.properties

Gradle's default heap is too small to merge the release build's dex files (the build stops with "Java heap space"):

```properties
org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8
android.useAndroidX=true
```

## settings.gradle.kts

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "my-xr-app"
include(":app")
```

## build.gradle.kts (root)

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    // The Android Gradle Plugin 9 compiles Kotlin itself, so the app does not apply kotlin-android. This line only
    // puts the catalog's Kotlin version on the build classpath, so the compiler matches the Compose compiler plugin.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
```

## app/build.gradle.kts

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.myxrapp"
    compileSdk { version = release(37) { minorApiLevel = 1 } }   // compileSdk 37.1
    defaultConfig {
        applicationId = "com.example.myxrapp"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions.unitTests.isIncludeAndroidResources = true   // Robolectric needs the app's resources
}

dependencies {
    val xrToolkit = "0.10.1"   // the same version for every com.datamesh.xr module
    implementation("com.datamesh.xr:toolkit-ui:$xrToolkit")      // brings commands, solvers and core
    implementation("com.datamesh.xr:toolkit-voice:$xrToolkit")   // optional: speech to commands
    debugImplementation("com.datamesh.xr:toolkit-sim:$xrToolkit") // simulated hands: never in release builds
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material.icons.core)
    implementation(libs.activity.compose)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
```

## app/src/main/AndroidManifest.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="My XR app" />
</manifest>
```

Add an activity (see the starter's `MainActivity.kt` and manifest) to launch the app, and
`<uses-permission android:name="android.permission.RECORD_AUDIO" />` for voice commands. If the app resizes its main
panel (for example to fit its content in Full Space), declare the size changes on the activity, or each resize can
restart it:

```xml
<activity
    android:name=".MainActivity"
    android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize"
    android:exported="true">
```

On a device, the release hand source is an `ArCoreHandSource` on a Jetpack XR session. Declare
`<uses-permission android:name="android.permission.HAND_TRACKING" />` and request it at run time, and turn device
tracking on as soon as the session exists, or there is no head pose and the palm-up menu never appears:

```kotlin
// After Session.create(...) returned a SessionCreateSuccess with this session:
ArCoreHandSource.enableDeviceTracking(session)
// then ArCoreHandSource(session, hasPermission = { ... }) with your HAND_TRACKING permission check
```

Jetpack XR SceneCore and ARCore for Jetpack XR come with `toolkit-solvers` and `toolkit-core`; a glTF model needs no
extra dependency. See SKILL.md "On a real device" for where to place content (from `HandsFrame.head`), the main panel, reach, the
cursor and smoothing.

Code that uses `toolkit-sim` lives in `src/debug` (and its tests in `src/testDebug`), with a release counterpart in
`src/release`, for example one that returns `NoHandSource`. Run the tests with `./gradlew testDebugUnitTest`.

## Harmless build messages

A debug build may print `Unable to strip the following libraries, packaging them as they are:
libandroidx.xr.arcore.openxr.so`. It is harmless: the Jetpack XR native library is packaged as it is.
