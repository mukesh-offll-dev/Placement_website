import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Firebase is switched on only when app/google-services.json is present (see mobile/README.md).
val hasFirebaseConfig = file("google-services.json").exists()
if (hasFirebaseConfig) {
    apply(plugin = "com.google.gms.google-services")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
// API base URLs (must end in /api). Override in local.properties: api.debug=..., api.release=...
val debugApi = localProps.getProperty("api.debug") ?: "http://10.0.2.2:8080/api"
// CI can override the release values with APP_API_URL / APP_WEB_HOST (the production build points at the college server).
val releaseApi = System.getenv("APP_API_URL") ?: localProps.getProperty("api.release") ?: "https://placement-cell-api-bj9i.onrender.com/api"
// Release signing: CI passes RELEASE_* environment variables; locally they come from local.properties
// (release.storeFile, release.storePassword, release.keyAlias, release.keyPassword).
fun releaseSetting(key: String): String? =
    System.getenv("RELEASE_" + key.uppercase().replace(".", "_")) ?: localProps.getProperty("release.$key")
val releaseStoreFile = releaseSetting("storeFile")
// CI numbers every build (APP_VERSION_CODE / APP_VERSION_NAME) so the in-app updater sees each one as newer.
val appVersionCode = System.getenv("APP_VERSION_CODE")?.toIntOrNull() ?: 2007
val appVersionName = System.getenv("APP_VERSION_NAME") ?: "2.0.7"
// The web app host, used for "share job" links and the password-reset link.
val webHost = System.getenv("APP_WEB_HOST") ?: localProps.getProperty("web.host") ?: "placement-cell-sandbox.vercel.app"
// Release tag family the in-app updater follows: mobile-b (sandbox) or mobile-prod-b (production).
val updateTagPrefix = System.getenv("APP_UPDATE_TAG_PREFIX") ?: "mobile-b"

android {
    namespace = "com.gces.placement.student"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.gces.placement.student"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "WEB_HOST", "\"$webHost\"")
        buildConfigField("String", "UPDATE_TAG_PREFIX", "\"$updateTagPrefix\"")
        buildConfigField("boolean", "FIREBASE_CONFIGURED", hasFirebaseConfig.toString())
        manifestPlaceholders["webHost"] = webHost
    }

    signingConfigs {
        create("release") {
            if (releaseStoreFile != null) {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = releaseSetting("storePassword")
                keyAlias = releaseSetting("keyAlias")
                keyPassword = releaseSetting("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "API_BASE_URL", "\"$debugApi\"")
            buildConfigField("boolean", "SELF_UPDATE", "false")
        }
        release {
            buildConfigField("String", "API_BASE_URL", "\"$releaseApi\"")
            // Sideloaded builds update themselves from GitHub Releases (see update/AppUpdater.kt).
            buildConfigField("boolean", "SELF_UPDATE", "true")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (releaseStoreFile != null) {
                signingConfigs.getByName("release")
            } else {
                // No release key configured yet: sign with the debug key so the APK still installs for testing.
                signingConfigs.getByName("debug")
            }
        }
        // Google Play build (./gradlew bundlePlay): same as release, but Play delivers the updates, so the
        // GitHub self-updater is off and src/play/AndroidManifest.xml removes REQUEST_INSTALL_PACKAGES.
        create("play") {
            initWith(getByName("release"))
            buildConfigField("boolean", "SELF_UPDATE", "false")
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-sse:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
