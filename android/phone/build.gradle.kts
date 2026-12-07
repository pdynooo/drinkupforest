// 갤럭시(안드로이드) 폰 앱. 설계: ../../docs/안드로이드.md
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
val appVersion = rootProject.file("../macos/VERSION").readText().trim()
android {
    namespace = "com.pdynooo.drinkupforest.phone"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.pdynooo.drinkupforest"
        minSdk = 26
        targetSdk = 35
        versionName = appVersion
        // 2.3.0 → 20300. 맥 앱과 같은 버전 번호를 쓴다
        versionCode = appVersion.split(".").map { it.toInt() }.let { (a, b, c) -> a * 10000 + b * 100 + c }
    }
    signingConfigs {
        // 릴리스 서명 키는 CI Secrets 에서만 들어온다(docs/안드로이드.md 「배포」). 없으면 디버그 키로 서명
        System.getenv("DUFA_KEYSTORE")?.let { ks ->
            create("release") {
                storeFile = file(ks); storePassword = System.getenv("DUFA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DUFA_KEY_ALIAS"); keyPassword = System.getenv("DUFA_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            // 서명 키가 없으면 서명하지 않은 APK 가 나온다(공개 디버그 키로 서명된 APK 가 배포되지 않게)
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(project(":common"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.browser)
    implementation(libs.glance.appwidget)
}
