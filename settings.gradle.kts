pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Metadator"

include(":app")

include(":core:model")

include(":core:common")

include(":core:domain")

include(":core:data")

include(":core:database")

include(":core:network")

include(":core:designsystem")

include(":core:ui")

include(":core:navigation")

include(":tags:api")

include(":tags:taglib")

include(":library:api")

include(":library:mediastore")

include(":lookup:api")

include(":lookup:musicbrainz")

include(":lookup:deezer")

include(":lyrics:api")

include(":lyrics:lrclib")

include(":player:api")

include(":player:media3")

include(":analytics:api")

include(":analytics:firebase")

include(":feature:library")

include(":feature:editor")

include(":feature:lyrics")

include(":feature:batch")

include(":feature:player")

include(":feature:settings")
