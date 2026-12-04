plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.il2patch"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.il2patch"
        minSdk = 26
        targetSdk = 34
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("VERSION_NAME") ?: "1.0.0"
    }

    buildTypes {
        release {
           isMinifyEnabled = false
           isShrinkResources = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*"
            )
        }
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    // Signs repacked APKs (v1 + v2 + v3)
    implementation("com.android.tools.build:apksig:8.5.2")
    // Copies APK entries without recompressing them
    implementation("org.apache.commons:commons-compress:1.26.2")

    // Unit tests (pure JVM: assembler, patcher, patch-list parser)
    testImplementation("junit:junit:4.13.2")
}
