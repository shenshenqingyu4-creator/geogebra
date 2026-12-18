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

    // GIAC Android AAR supplies the ARM64 JNI shared libraries. The Java API
    // remains the published javagiac artifact used by desktop GeoGebra.
    implementation("org.geogebra:giac-android:70523")
    implementation("fr.ujf-grenoble:javagiac:70523")
}
