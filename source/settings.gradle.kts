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

rootProject.name = "NyaPic"

include(":app")
include(":core:model")
include(":core:data")
include(":core:ui")
include(":feature:albums")
include(":feature:browse")
include(":feature:tags")
include(":feature:viewer")
include(":feature:settings")
