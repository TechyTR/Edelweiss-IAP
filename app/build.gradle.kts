plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersionName = providers.environmentVariable("APP_VERSION_NAME").orElse("1.0.0").get()
val appVersionCode = providers.environmentVariable("APP_VERSION_CODE").orElse("418").get().toInt()

android {
    namespace = "com.nevruz.edelweiss.iap"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.nevruz.edelweiss.iap"
        minSdk = 29
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        // This prototype currently targets the user's arm64 Android device.
        // Avoid packaging unused x86/32-bit native libraries in every APK.
        // Ship native vision support for current 64-bit phones and older 32-bit Android devices.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86") }
        externalNativeBuild { cmake { cppFlags += listOf("-std=c++20", "-O3") } }
    }
    signingConfigs {
        create("productionRelease") {
            // The release key is supplied only by GitHub Actions secrets.
            // Never commit the keystore or its passwords to the repository.
            storeFile = file(System.getenv("ANDROID_KEYSTORE_PATH") ?: "release-signing.jks")
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: ""
            keyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: "irisprivacy-release"
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: ""
        }
    }
    buildTypes {
        debug {
            // Keep the CI preview app separate from the privately signed release app.
            applicationIdSuffix = ".preview"
        }
        release {
            // Production package: com.nevruz.edelweiss.iap
            // It can coexist with the older .preview/debug-signed installation.
            signingConfig = signingConfigs.getByName("productionRelease")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" }
    }
}


kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Android resource names cannot contain hyphens. Normalize the supplied font
// filenames before AGP merges resources so CI and local Android Studio builds
// resolve the existing R.font.plusjakartasans_* references.
val normalizeFontResourceNames = tasks.register("normalizeFontResourceNames") {
    doLast {
        val fontDir = file("src/main/res/font")
        val renames = mapOf(
            "plusjakartasans-regular.ttf" to "plusjakartasans_regular.ttf",
            "plusjakartasans-medium.ttf" to "plusjakartasans_medium.ttf",
            "plusjakartasans-bold.ttf" to "plusjakartasans_bold.ttf",
            "plusjakartasans-bolditalic.ttf" to "plusjakartasans_bolditalic.ttf"
        )
        renames.forEach { (oldName, newName) ->
            val oldFile = fontDir.resolve(oldName)
            val newFile = fontDir.resolve(newName)
            if (oldFile.exists() && !newFile.exists()) {
                check(oldFile.renameTo(newFile)) {
                    "Could not rename font resource $oldName to $newName"
                }
            }
        }
    }
}

tasks.configureEach {
    // Normalize font filenames before both resource merging and packaging.
    if (name != "normalizeFontResourceNames" &&
        ((name.startsWith("merge") || name.startsWith("package")) && name.endsWith("Resources"))) {
        dependsOn(normalizeFontResourceNames)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2026.05.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("com.google.mediapipe:tasks-vision:0.10.21")
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.3")

    testImplementation("junit:junit:4.13.2")
}
