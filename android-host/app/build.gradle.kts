plugins {
    id("com.android.application")
}

android {
    namespace = "org.geogebra.androidhost"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.geogebra.androidhost"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-dev"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // GeoGebra publishes the Android ARM64 JNI binary separately from the
    // desktop Java wrapper. Keep both at the same release version.
    implementation("org.geogebra:giac-android:70523")
    implementation("fr.ujf-grenoble:javagiac:70523")
}
