plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// CIでは GITHUB_RUN_NUMBER を versionCode にして、上書きインストールできるようにする
val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.example.gyrowallpaper"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.gyrowallpaper"
        minSdk = 26
        targetSdk = 35
        versionCode = runNumber
        versionName = "1.0.$runNumber"
    }

    signingConfigs {
        create("release") {
            // Secrets で鍵が渡されればそれを使い、無ければリポジトリ同梱の鍵を使う
            val ksPath = System.getenv("SIGNING_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            } else {
                storeFile = rootProject.file("ci/public-release.keystore")
                storePassword = "gyrowallpaper"
                keyAlias = "gyrowallpaper"
                keyPassword = "gyrowallpaper"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
