import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

// Shared signing key for both debug and release builds so every update keeps the same
// certificate (and therefore preserves installed app data). Environment variables take
// precedence over the local, untracked signing/keystore.properties file (used in CI).
val signingProperties = Properties().apply {
    val propsFile = rootProject.file("signing/keystore.properties")
    if (propsFile.exists()) propsFile.inputStream().use { load(it) }
}
fun signingValue(propertyKey: String, envKey: String): String? =
    System.getenv(envKey)?.takeIf { it.isNotBlank() }
        ?: signingProperties.getProperty(propertyKey)?.takeIf { it.isNotBlank() }

val signingStoreFile = signingValue("storeFile", "OPENFY_KEYSTORE_FILE")
val signingStorePassword = signingValue("storePassword", "OPENFY_KEYSTORE_PASSWORD")
val signingKeyAlias = signingValue("keyAlias", "OPENFY_KEY_ALIAS")
val signingKeyPassword = signingValue("keyPassword", "OPENFY_KEY_PASSWORD")
val hasSharedSigning = listOf(
    signingStoreFile,
    signingStorePassword,
    signingKeyAlias,
    signingKeyPassword
).all { !it.isNullOrBlank() }

android {
    namespace = "com.openfy.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.openfy.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "1.0.4"

        buildConfigField("String", "GITHUB_OWNER", "\"pi-cco\"")
        buildConfigField("String", "GITHUB_REPO", "\"Openfy\"")
    }

    signingConfigs {
        if (hasSharedSigning) {
            create("openfy") {
                storeFile = rootProject.file(signingStoreFile!!)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        debug {
            if (hasSharedSigning) {
                signingConfig = signingConfigs.getByName("openfy")
            }
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasSharedSigning) {
                signingConfig = signingConfigs.getByName("openfy")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.15"
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.8.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.6.0")

    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    implementation("com.arthenica:ffmpeg-kit-audio:6.0-2.LTS")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
