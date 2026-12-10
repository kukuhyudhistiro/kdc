plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.kukuh.kdc"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.kukuh.kdc"
        minSdk = 26
        targetSdk = 36
        // Konten berasal dari web, jadi versi app hanya perlu dinaikkan
        // bila kode Android (shell WebView) ini berubah.
        versionCode = 1
        versionName = "1.0"

        // Alamat KDC versi web. Semua update di Vercel langsung tampil di app.
        buildConfigField("String", "KDC_URL", "\"https://kdc-2026.vercel.app/\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Sementara pakai debug key supaya APK release bisa langsung dipasang.
            // Ganti dengan keystore sendiri sebelum upload ke Play Store.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.core.splashscreen)
}
