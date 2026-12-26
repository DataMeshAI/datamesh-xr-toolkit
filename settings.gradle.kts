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
include(":sample")
