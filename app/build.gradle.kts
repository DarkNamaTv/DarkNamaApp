import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/**
 * App version.
 *
 * The version can be injected from CI (GitHub Actions) so the installed APK
 * always reports the same version as the release tag used for the build:
 *
 *   ./gradlew assembleRelease -PappVersionName=v2.3.0
 *
 * When no property is provided (local builds) the fallback below is used.
 */
val fallbackVersionName = "2.1.0"

val resolvedVersionName: String = (project.findProperty("appVersionName") as String?)
    ?.trim()
    ?.removePrefix("v")
    ?.removePrefix("V")
    ?.takeIf { it.isNotBlank() }
    ?: fallbackVersionName

/**
 * Derive a monotonically increasing versionCode from the version name
 * (e.g. 2.3.1 -> 20301). Can also be overridden with -PappVersionCode=123.
 */
val resolvedVersionCode: Int = (project.findProperty("appVersionCode") as String?)
    ?.trim()
    ?.toIntOrNull()
    ?: run {
        val parts = resolvedVersionName
            .split(".", "-")
            .mapNotNull { it.filter { c -> c.isDigit() }.toIntOrNull() }
        val major = parts.getOrNull(0) ?: 1
        val minor = parts.getOrNull(1) ?: 0
        val patch = parts.getOrNull(2) ?: 0
        (major * 10000) + (minor * 100) + patch
    }

android {
    namespace = "com.magickamy.liquid"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.magickamy.liquid"
        // Supported Android versions: Android 8.0 (API 24) and higher
        // Android 7.0 (API 23) and earlier are not supported
        minSdk = 24
        targetSdk = 36
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        
        // Add memory management options
        multiDexEnabled = true

        // Google sign-in for the launcher profile (OAuth "TVs and Limited Input devices" client).
        // Supplied by the build environment (GitHub Actions secrets); empty disables sign-in.
        buildConfigField("String", "GOOGLE_CLIENT_ID",
            "\"${System.getenv("GOOGLE_CLIENT_ID") ?: ""}\"")
        buildConfigField("String", "GOOGLE_CLIENT_SECRET",
            "\"${System.getenv("GOOGLE_CLIENT_SECRET") ?: ""}\"")
    }
    
    buildFeatures {
        compose = true
        buildConfig = true // Add this line to enable BuildConfig generation
    }

    signingConfigs {
        create("release") {
            val keystorePropertiesFile = rootProject.file("key.properties")
            val keystoreProperties = Properties()
            if (keystorePropertiesFile.exists()) {
                keystoreProperties.load(FileInputStream(keystorePropertiesFile))
            }
            
            keyAlias = keystoreProperties.getProperty("keyAlias") ?: ""
            keyPassword = keystoreProperties.getProperty("keyPassword") ?: ""
            storeFile = file(keystoreProperties.getProperty("storeFile") ?: "keystore.jks")
            storePassword = keystoreProperties.getProperty("storePassword") ?: ""
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("full") {
            dimension = "distribution"
            buildConfigField("boolean", "IS_PLAY", "false")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "IS_PLAY", "true")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        
        debug {
            isDebuggable = true
        }
    }
    
    // Name the single release APK "app-universal-release.apk" so the
    // existing CI release workflow keeps working with one APK output
    applicationVariants.all {
        outputs.all {
            val output = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            if (buildType.name == "release" && flavorName == "full") {
                output.outputFileName = "app-universal-release.apk"
            } else if (buildType.name == "release" && flavorName == "play") {
                output.outputFileName = "app-play-release.apk"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    
    kotlinOptions {
        jvmTarget = "11"
    }
    
    buildFeatures {
        compose = true
    }
    
    // Add compatibility configurations for older Android versions
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    
    // Add support for different screen sizes including TV
    sourceSets {
        getByName("main") {
            res {
                srcDirs("src/main/res", "src/main/res/values-television")
            }
        }
    }
    
    // Lint configuration to handle missing default resource issue
    lint {
        // Use baseline to ignore existing lint errors
        baseline = file("lint-baseline.xml")
        // Continue build even if lint errors are found
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// Validate signing only when a release task is actually requested.
// Debug builds and unit tests must remain independent of release credentials.
gradle.taskGraph.whenReady {
    val appReleaseTasks = allTasks.filter {
        it.project == project && it.name.contains("Release", ignoreCase = true)
    }
    if (appReleaseTasks.isNotEmpty()) {
        val propertiesFile = rootProject.file("key.properties")
        val properties = Properties()
        if (propertiesFile.isFile) {
            properties.load(FileInputStream(propertiesFile))
        }
        val required = listOf("storeFile", "storePassword", "keyPassword", "keyAlias")
        val missing = required.filter { properties.getProperty(it).isNullOrBlank() }
        if (!propertiesFile.isFile || missing.isNotEmpty()) {
            throw GradleException(
                "Release signing is not configured. Missing key.properties values: " +
                    missing.joinToString().ifBlank { "key.properties file" }
            )
        }
        val keystore = project.file(properties.getProperty("storeFile")!!)
        if (!keystore.isFile) {
            throw GradleException("Release keystore not found: ${keystore.absolutePath}")
        }
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation("com.google.android.gms:play-services-auth:21.6.0")
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.accompanist.systemuicontroller)
    implementation(libs.coil.compose)
    // Applies the Compose baseline profiles at install so the UI is not interpreted/JIT-compiled cold.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // On-device subject cut-out for the Liquid Glass hero banner (via Google Play services).
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    // On-device OCR for glyph-shaped poster text extraction.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    
    // ExoPlayer for video playback
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    
    // Serialization
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.0")
    
    // Networking
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    
    // ViewModel
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    
    // Leanback for TV support
    implementation(libs.androidx.leanback)
    implementation(libs.androidx.leanback.preference)
    
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.json:json:20240303")
    testImplementation("net.sf.kxml:kxml2:2.3.0")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
