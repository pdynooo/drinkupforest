// 갤럭시 워치(Wear OS) 앱. 폰 없이도 돈다(standalone). 설계: ../../docs/안드로이드.md
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
val appVersion = rootProject.file("../macos/VERSION").readText().trim()
android {
    namespace = "com.pdynooo.drinkupforest.wear"
    compileSdk = 35
    defaultConfig {
        // 폰 앱과 같은 id(스토어에 올릴 때 짝으로 묶인다). 버전 코드는 폰 + 1 억 자리로 따로 둔다
        applicationId = "com.pdynooo.drinkupforest"
        minSdk = 30
        targetSdk = 34
        versionName = appVersion
        versionCode = 100_000_000 + appVersion.split(".").map { it.toInt() }.let { (a, b, c) -> a * 10000 + b * 100 + c }
    }
    signingConfigs {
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
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.wear.compose.material)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.expression)
    implementation(libs.futures.ktx)
}
