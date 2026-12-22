plugins {
    id("com.android.application")
}

val releaseStoreFile = providers.gradleProperty("BADFOX_RELEASE_STORE_FILE")
    .orElse(providers.environmentVariable("BADFOX_RELEASE_STORE_FILE"))
    .orElse("D:/ANDROID/KEYSTORE/badfoxlogic.jks")
val releaseStorePassword = providers.gradleProperty("BADFOX_RELEASE_STORE_PASSWORD")
    .orElse(providers.environmentVariable("BADFOX_RELEASE_STORE_PASSWORD"))
val releaseKeyAlias = providers.gradleProperty("BADFOX_RELEASE_KEY_ALIAS")
    .orElse(providers.environmentVariable("BADFOX_RELEASE_KEY_ALIAS"))
    .orElse("badfoxlogic")
val releaseKeyPassword = providers.gradleProperty("BADFOX_RELEASE_KEY_PASSWORD")
    .orElse(providers.environmentVariable("BADFOX_RELEASE_KEY_PASSWORD"))
    .orElse(releaseStorePassword)

android {
    namespace = "badfox.logic.gamerchat"
    compileSdk = 37

    defaultConfig {
        applicationId = "badfox.logic.gamerchat"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            storeFile = file(releaseStoreFile.get())
            storePassword = releaseStorePassword.orNull
            keyAlias = releaseKeyAlias.get()
            keyPassword = releaseKeyPassword.orNull
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(files("libs/lame-1.0.0-patched.aar"))
}
