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
        versionCode = 2
        versionName = "0.2.0-dev"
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
    implementation(files("libs/lorie-surface-x11-arm64.aar"))
    implementation("org.geogebra:giac-android:70523")
    implementation("com.github.luben:zstd-jni:1.5.6-9")
    implementation("org.apache.commons:commons-compress:1.27.1")

    // Runtime dependencies of the embedded Termux:X11 Lorie Android library.
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core:1.15.0")
    implementation("androidx.viewpager:viewpager:1.1.0")
    implementation("androidx.preference:preference:1.2.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0")
    implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.5.0")
}
