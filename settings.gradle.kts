// Copyright 2026 The DataMesh XR Toolkit Authors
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

include(":toolkit-core")
include(":toolkit-solvers")
include(":toolkit-commands")
include(":toolkit-ui")
include(":toolkit-sim")
include(":toolkit-voice")
include(":toolkit-voice-vosk")
include(":sample")
