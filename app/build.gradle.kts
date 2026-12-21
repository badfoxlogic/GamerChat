plugins {
    id("com.android.application")
}

android {
    namespace = "com.rokkystudio.okgamerchat"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.rokkystudio.okgamerchat"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(files("libs/lame-1.0.0-patched.aar"))
}
