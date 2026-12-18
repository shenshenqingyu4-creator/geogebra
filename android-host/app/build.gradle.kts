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

    sourceSets {
        getByName("main") {
            java.srcDir(rootProject.file("../source/shared/giac-jni/src/main/java"))
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    androidResources {
        noCompress += "zst"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Use the exact SWIG Java wrapper source shipped with this GeoGebra fork;
    // the Android AAR contributes only the arm64-v8a JNI shared libraries.
    implementation("org.geogebra:giac-android:70523")
    implementation("com.github.luben:zstd-jni:1.5.6-9")
    implementation("org.apache.commons:commons-compress:1.27.1")
}
