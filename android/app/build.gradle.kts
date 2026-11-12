plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Use the workspace-local debug key when it is present so `adb install -r`
// updates the existing Aura debug install and preserves its private app data.
// The key stays local and is ignored by Git; clean checkouts fall back to the
// Android Gradle plugin's normal per-user debug key.
val auraLocalDebugKeystore = rootProject.file(".android-aura-userhome/debug.keystore")
val auraVersionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull() ?: 1
val auraVersionName = providers.gradleProperty("versionName").orNull ?: "1.0.0"
val codemagicKeystorePath = providers.environmentVariable("CM_KEYSTORE_PATH").orNull
val codemagicKeystorePassword = providers.environmentVariable("CM_KEYSTORE_PASSWORD").orNull
val codemagicKeyAlias = providers.environmentVariable("CM_KEY_ALIAS").orNull
val codemagicKeyPassword = providers.environmentVariable("CM_KEY_PASSWORD").orNull
val codemagicSigningAvailable = listOf(
    codemagicKeystorePath,
    codemagicKeystorePassword,
    codemagicKeyAlias,
    codemagicKeyPassword,
).all { !it.isNullOrBlank() }
val releaseTaskRequested = gradle.startParameter.taskNames.any {
    it.contains("assembleRelease", ignoreCase = true) || it.contains("bundleRelease", ignoreCase = true)
}
if (
    providers.environmentVariable("CI").orNull.equals("true", ignoreCase = true) &&
    releaseTaskRequested &&
    !codemagicSigningAvailable
) {
    throw GradleException("Release builds on CI require a configured Android keystore (CM_KEYSTORE_PATH and CM_KEY_* variables).")
}

android {
    namespace = "com.aura.ai"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.aura.ai"
        minSdk = 26
        targetSdk = 36
        versionCode = auraVersionCode
        versionName = auraVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    if (auraLocalDebugKeystore.isFile) {
        signingConfigs {
            create("auraLocalDebug") {
                storeFile = auraLocalDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }
    if (codemagicSigningAvailable) {
        signingConfigs {
            create("codemagicRelease") {
                storeFile = file(codemagicKeystorePath!!)
                storePassword = codemagicKeystorePassword!!
                keyAlias = codemagicKeyAlias!!
                keyPassword = codemagicKeyPassword!!
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (codemagicSigningAvailable) {
                signingConfig = signingConfigs.getByName("codemagicRelease")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
            if (auraLocalDebugKeystore.isFile) {
                signingConfig = signingConfigs.getByName("auraLocalDebug")
            }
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
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.splashscreen)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.ui.tooling)

    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.security.crypto)
    implementation(libs.play.services.auth)

    implementation("com.alphacephei:vosk-android:0.3.75@aar")
    implementation("net.java.dev.jna:jna:5.18.1@aar")

    // Testing dependencies
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.mockito:mockito-core:5.10.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.4.0")
    testImplementation("org.jetbrains.kotlin:kotlin-test")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("org.mockito:mockito-android:5.10.0")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
