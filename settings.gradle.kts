// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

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

rootProject.name = "datamesh-xr-toolkit"

include(":toolkit-spec")
include(":toolkit-core")
include(":toolkit-solvers")
include(":toolkit-commands")
include(":toolkit-ui")
include(":toolkit-render")
include(":toolkit-kit-industrial")
include(":toolkit-kit-game")
include(":toolkit-sim")
include(":toolkit-voice")
include(":toolkit-voice-vosk")
include(":sample")
// Microbenchmarks on a device or emulator (docs/performance.md): only with -Pbenchmark=true, never in CI.
if (providers.gradleProperty("benchmark").orNull == "true") include(":benchmark")
