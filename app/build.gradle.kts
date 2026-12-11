plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.papihaos.nano"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.papihaos.nano"
        minSdk = 10
        targetSdk = 23
        versionCode = 1
        versionName = "1.0-Nano"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

dependencies {
}
