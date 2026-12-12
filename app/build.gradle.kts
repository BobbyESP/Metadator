import com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension

plugins {
    id("metadator.android.application")
    id("metadator.android.compose")
}

// Apply Firebase only when its config file is present so FOSS builds and forks work without it.
val hasGoogleServices =
    file("google-services.json").exists() || file("src/playstore/google-services.json").exists()

if (hasGoogleServices) {
    apply(plugin = libs.plugins.google.gms.get().pluginId)
    apply(plugin = libs.plugins.firebase.crashlytics.get().pluginId)

    // Both plugins reach every variant, and the FOSS one has no Firebase to configure or report to.
    tasks
        .matching { it.name.startsWith("processFoss") && it.name.endsWith("GoogleServices") }
        .configureEach { enabled = false }
}

val signingStorePath: String? = System.getenv("SIGNING_KEY_STORE_PATH")

android {
    namespace = "com.bobbyesp.metadator"

    defaultConfig {
        applicationId = "com.bobbyesp.metadator"
        versionCode = rootProject.extra["versionCode"] as Int
        versionName = rootProject.extra["versionName"] as String
    }

    signingConfigs {
        if (signingStorePath != null) {
            create("release") {
                storeFile = file(signingStorePath)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (signingStorePath != null) signingConfig = signingConfigs.getByName("release")
            buildConfigField("boolean", "COLLECTS_USAGE_DATA", "true")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Keep debug builds out of analytics unless explicitly enabled with
            // ./gradlew :app:installPlaystoreDebug -Pmetadator.debugUsageData=true
            buildConfigField(
                "boolean",
                "COLLECTS_USAGE_DATA",
                providers.gradleProperty("metadator.debugUsageData").getOrElse("false"),
            )
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("playstore") { dimension = "distribution" }
        create("foss") {
            dimension = "distribution"
            if (hasGoogleServices) {
                configure<CrashlyticsExtension> { mappingFileUploadEnabled = false }
            }
        }
    }

    buildFeatures { buildConfig = true }

    // CI lints both flavors before a release, so its build does not do it again.
    lint { checkReleaseBuilds = false }

    androidResources { generateLocaleConfig = true }

    dependenciesInfo {
        // F-Droid cannot read the signed blob Google adds.
        includeInApk = false
        includeInBundle = false
    }

    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:ui"))
    implementation(project(":core:navigation"))

    // Engine implementations are wired only in :app.
    implementation(project(":tags:taglib"))
    implementation(project(":library:mediastore"))
    implementation(project(":lookup:musicbrainz"))
    implementation(project(":lookup:deezer"))
    implementation(project(":lyrics:lrclib"))
    implementation(project(":player:media3"))

    implementation(project(":feature:library"))
    implementation(project(":feature:editor"))
    implementation(project(":feature:batch"))
    implementation(project(":feature:player"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.bundles.lifecycle)
    implementation(libs.bundles.navigation3)
    implementation(libs.bundles.koin.android)
    implementation(libs.bundles.coroutines)
    implementation(libs.androidx.profileinstaller)

    "playstoreImplementation"(platform(libs.firebase.bom))
    "playstoreImplementation"(project(":analytics:firebase"))
    "playstoreImplementation"(libs.firebase.crashlytics)
    "playstoreImplementation"(libs.play.review)

    debugImplementation(libs.leakcanary)
}
