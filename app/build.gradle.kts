/*
 * Android UI and storage dependencies live here so the domain module
 * can continue to run on the JVM without Android.
 */
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// This public OAuth audience belongs in the user's Gradle properties. Offline use needs no ID.
val webClient = providers.gradleProperty("DARTS_WEB_CLIENT_ID").orElse("").get()
require(webClient.matches(Regex("[a-zA-Z0-9._-]*")))

android {
    namespace = "com.evang2.dartsscorer"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        buildConfigField("String", "WEB_CLIENT_ID", "\"$webClient\"")
        applicationId = "com.evang2.dartsscorer"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "1.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                // Keep Kotlin classes in their original packages while verifying the
                // WorkManager startup crash seen with scoped R8 optimization in 1.0.
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

// Keep versioned schemas in Git so future migrations can be tested.
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    // Credential Manager chooses the identity. AuthorizationClient requests Drive access separately.
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.android.gms:play-services-auth:21.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("org.json:json:20240303")

    // KSP generates the database implementation and checks DAO queries during the build.
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.coroutines.android)
    androidTestImplementation(libs.androidx.test.core)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(project(":domain"))
}