plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ciciandlu.deskpet"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ciciandlu.deskpet"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.1.0"

        // Supabase 配置
        buildConfigField("String", "SUPABASE_URL", "\"https://hsqzmrktihfxvdihtfaf.supabase.co\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"sb_publishable_HPTZMCcT9jo2u2_uvyRbdQ_17YRyQ6Z\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")

    // OkHttp (Supabase REST + WebSocket)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // JSON 解析
    implementation("org.json:json:20231013")
}
