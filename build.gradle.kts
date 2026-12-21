// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlinx.serialization) apply false
    alias(libs.plugins.playUpload) apply false
    alias(libs.plugins.kover)
    alias(libs.plugins.aboutlibraries) apply false
    alias(libs.plugins.koin.compiler) apply false
}
