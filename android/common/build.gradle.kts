// 폰 · 워치 앱이 함께 쓰는 안드로이드 부분: 저장소, 알림 · 알람, 동기화 예약, 숲 그림
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}
android {
    namespace = "com.pdynooo.drinkupforest.common"
    compileSdk = 35
    defaultConfig { minSdk = 26 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    // 숲 그림은 위젯의 widget/frames 를 그대로 쓴다(복사본을 저장소에 두지 않는다)
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("forest"))
}
kotlin { jvmToolchain(17) }
val copyFrames by tasks.registering(Sync::class) {
    from(rootProject.file("../widget/frames")) { include("*.webp") }
    into(layout.buildDirectory.dir("forest/frames"))
}
tasks.named("preBuild") { dependsOn(copyFrames) }
dependencies {
    api(project(":core"))
    api(libs.serialization.json)
    api(libs.coroutines.android)
    implementation(libs.core.ktx)
    implementation(libs.work.runtime)
}
