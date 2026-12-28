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
        // -PuseMavenLocal=true takes the toolkit (and only the toolkit) from the local Maven repository, for a build
        // of the toolkit published with `./gradlew publishToMavenLocal`. The toolkit's CI builds this template so.
        if (providers.gradleProperty("useMavenLocal").orNull == "true") {
            exclusiveContent {
                forRepository { mavenLocal() }
                filter { includeGroup("com.datamesh.xr") }
            }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "maintenance"
include(":app")
