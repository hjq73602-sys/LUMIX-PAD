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

rootProject.name = "LumixPad"

include(":app")
include(":core:model")
include(":core:storage")
include(":core:usb-transfer")
include(":core:wifi-tether")
include(":core:raw-decoder")
include(":core:ai-portrait")
include(":core:cloud-sync")
include(":core:gpu-engine")
include(":feature:import")
include(":feature:library")
include(":feature:editor")
