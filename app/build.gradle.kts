import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
    alias(libs.plugins.firebase.performance)
    alias(libs.plugins.navigation.safe.args)
}

val logglyToken = providers.gradleProperty("MYLENSES_LOGGLY_TOKEN")
    .orElse(providers.environmentVariable("MYLENSES_LOGGLY_TOKEN"))
    .getOrElse("").trim()
require(logglyToken.matches(Regex("[A-Za-z0-9-]*"))) { "Invalid MYLENSES_LOGGLY_TOKEN format" }

android {
    namespace = "sr.app.mylenses"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.raffinato.contactlensreminder"
        minSdk = 28
        targetSdk = 37
        versionCode = 107
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val signingFile = file("signing/signing.properties")
    if (signingFile.isFile) {
        val properties = Properties().apply {
            signingFile.inputStream().use { load(it) }
        }
        fun required(name: String) = requireNotNull(properties.getProperty(name)?.takeIf { it.isNotBlank() }) {
            "Missing $name in app/signing/signing.properties"
        }

        signingConfigs.create("release") {
            storeFile = file(required("keystorePath"))
            storePassword = required("keystorePsw")
            keyAlias = required("keyAlias")
            keyPassword = required("keyPsw")
        }
    }

    buildTypes {
        release {
            buildConfigField("String", "LOGGLY_TOKEN", "\"$logglyToken\"")
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            ndk.debugSymbolLevel = "FULL"
        }
        debug {
            buildConfigField("String", "LOGGLY_TOKEN", "\"\"")
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        viewBinding = true
        buildConfig = true
    }

    sourceSets {
        getByName("androidTest").assets.directories.add("schemas")
    }

    testOptions {
        animationsDisabled = true
    }

    lint {
        baseline = file("lint-baseline.xml")
        warningsAsErrors = true
        // Dependabot checks remote releases independently of source changes.
        disable += "NewerVersionAvailable"
    }

    packaging {
        resources.excludes += setOf(
            "META-INF/DEPENDENCIES", "META-INF/LICENSE", "META-INF/LICENSE.txt",
            "META-INF/license.txt", "META-INF/NOTICE", "META-INF/NOTICE.txt",
            "META-INF/notice.txt", "META-INF/ASL2.0"
        )
    }
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(17))
}

ksp {
    arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.path)
    arg("room.incremental", "true")
    arg("room.expandProjection", "true")
}

dependencies {
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.savedstate)
    implementation(libs.androidx.navigation.fragment)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.activity)
    implementation(libs.androidx.compose.lifecycle.runtime)
    implementation(libs.androidx.compose.viewmodel)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.navigation3)
    implementation(libs.kotlinx.serialization.core)
    debugImplementation(libs.androidx.compose.preview)
    debugImplementation(libs.androidx.compose.tooling)
    debugImplementation(libs.androidx.compose.test.manifest)

    implementation(libs.material)
    implementation(libs.play.services.base)
    implementation(libs.play.app.update)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.performance)

    implementation(libs.gson)
    implementation(libs.gsonJoda)
    implementation(libs.joda.time)
    implementation(libs.okhttp.client)
    implementation(libs.okhttp.logging)
    implementation(libs.retrofit.client)
    implementation(libs.retrofit.gson)
    implementation(libs.timber)

    implementation(libs.android.top.sheet)
    implementation(libs.datepicker.timeline)
    implementation(libs.lottie)
    implementation(libs.waveview) {
        exclude(group = "com.android.support")
    }
    implementation(libs.williamchart)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.test.junit4)
}
