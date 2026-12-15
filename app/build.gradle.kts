plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.juya.dmhelper"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.juya.dmhelper"
        minSdk = 26
        targetSdk = 36
        // 빌드할 때마다 번호가 자동으로 올라감
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = "1.0"
    }

    // 테스트 APK가 매번 같은 서명을 갖도록 고정 키 사용 (그래야 위에 덮어서 업데이트됨)
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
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

dependencies {
    // 화면 파일을 https 주소로 열기 (글꼴 등이 막히지 않게)
    implementation("androidx.webkit:webkit:1.12.1")
}
