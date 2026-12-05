import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
}

// Firma fija: todas las versiones se firman con la misma clave para poder instalarse encima
// de la anterior. En GitHub Actions la clave llega desde el secreto FIRMA_KEYSTORE_B64
// (ver firma/LEEME.md); si no está, se usa la clave debug local.
val firmaFija = System.getenv("MIVIVIENDA_FIRMA")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "ar.pariz.mivivienda"
    compileSdk = 37

    defaultConfig {
        applicationId = "ar.pariz.mivivienda"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        if (firmaFija != null) create("fija") {
            storeFile = firmaFija
            storePassword = System.getenv("MIVIVIENDA_FIRMA_CLAVE") ?: "android"
            keyAlias = System.getenv("MIVIVIENDA_FIRMA_ALIAS") ?: "mivivienda"
            keyPassword = System.getenv("MIVIVIENDA_FIRMA_CLAVE") ?: "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("fija") ?: signingConfigs.getByName("debug")
        }
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")
    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.documentfile:documentfile:1.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")
}
