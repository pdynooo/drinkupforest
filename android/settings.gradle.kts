// Drink Up Forest 안드로이드: core(공통 계산 · 동기화) · phone(폰 앱) · wear(워치 앱). 설계: ../docs/안드로이드.md
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "drinkupforest"
include(":core", ":common", ":phone", ":wear")
