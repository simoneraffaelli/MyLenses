plugins {
    alias(libs.plugins.android.application) apply false
    // The Compose plugin also selects the Kotlin version for AGP's built-in Kotlin.
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
    alias(libs.plugins.firebase.performance) apply false
    alias(libs.plugins.navigation.safe.args) apply false
}

tasks.register<Delete>("clean") {
    delete(layout.buildDirectory)
}
