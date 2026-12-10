// Query Maven Central before the Plugin Portal because the portal only proxies Kotlin artifacts
// and has previously failed CI builds that Maven Central served.
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}
