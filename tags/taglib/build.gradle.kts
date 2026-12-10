plugins { id("metadator.android.library") }

dependencies {
    api(project(":tags:api"))
    implementation(project(":library:api"))
    implementation(project(":core:common"))
    // Kept as an implementation dependency so no TagLib type leaks to other modules.
    implementation(libs.taglib)
    implementation(libs.kotlinx.coroutines.android)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
