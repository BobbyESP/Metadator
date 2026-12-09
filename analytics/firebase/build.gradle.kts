plugins { id("metadator.android.library") }

dependencies {
    api(project(":analytics:api"))
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
}
