plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Сборка «для команды»: gradlew assembleDebug -Pteam=true -PteamApi=... -PteamHost=... -PteamSecret=...
val teamBuild = project.hasProperty("team")
fun teamProp(name: String): String = (project.findProperty(name) as String?) ?: ""

android {
    namespace = "online.sanhehuey.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "online.sanhehuey.tv"
        minSdk = 24
        targetSdk = 36
        versionCode = 5
        versionName = "2.3-tv"
        val tvSecret = System.getenv("SANHEHUEY_TV_SECRET").orEmpty()
        require(tvSecret.all { it.code in 33..126 }) { "TV secret must be printable ASCII without spaces" }
        buildConfigField("String", "TV_SECRET", "\"" + tvSecret.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
        buildConfigField("boolean", "TEAM", teamBuild.toString())
        buildConfigField("String", "TEAM_API", "\"" + teamProp("teamApi") + "\"")
        buildConfigField("String", "TEAM_HOST", "\"" + teamProp("teamHost") + "\"")
        buildConfigField("String", "TEAM_SECRET", "\"" + teamProp("teamSecret") + "\"")
        manifestPlaceholders["appLabel"] = "SanHeHuey TV"
        // ядро Xray весит много, поэтому только современные телефоны
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module"
            )
        }
    }
}

dependencies {
    implementation("com.zaneschepke:amneziawg-android:2.3.7")
    // Ядро Xray (VLESS/WebSocket для CDN-ключей); файл скачивает сборка, см. .github/workflows/build.yml
    implementation(files("libs/libv2ray.aar"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.3")
}
