plugins {
    id("metadator.android.library")
    id("metadator.android.compose")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:model"))
    api(project(":analytics:api"))
    api(libs.bundles.navigation3)
    api(libs.androidx.navigationevent.compose)
    api(libs.kotlinx.serialization.json)
    implementation(project(":core:designsystem"))
}
