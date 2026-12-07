// 폰 · 워치가 함께 쓰는 순수 Kotlin 모듈: 출퇴근 · 시듦 · 알림 계산, 동기화 병합, 로그인(PKCE) · Supabase 호출.
// 안드로이드 없이 JUnit 으로 시험한다(./gradlew :core:test). 규칙은 widget/index.html 과 같아야 한다.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
}
