plugins {
    alias(libs.plugins.android.application) apply false
    // Select the Kotlin compiler for AGP's built-in Kotlin without applying a second Android plugin.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
    alias(libs.plugins.firebase.performance) apply false
    alias(libs.plugins.navigation.safe.args) apply false
}

tasks.register<Delete>("clean") {
    delete(layout.buildDirectory)
}
