// Kotlin のコンパイルは AGP 9 に組み込みなので、kotlin-android プラグインは使わない
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.compose.compiler) apply false
}
