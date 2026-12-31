plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val build = providers.environmentVariable("GITHUB_RUN_NUMBER").orElse("1")
val storePath = providers.environmentVariable("SIGNING_STORE")

android {
    namespace = "io.github.vikramma27.railcomet"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "io.github.vikramma27.railcomet"
        minSdk = 26
        targetSdk = 36
        versionCode = build.get().toInt()
        versionName = "1.0.${build.get()}"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The app connects to this by itself. Test builds have no address, so no test reaches the real server.
        buildConfigField("String", "SERVER", "\"https://railcomet.wagtongue.workers.dev\"")
        // New versions of the app itself. Test builds look nowhere, except in the test of updating, which names a server of its own.
        buildConfigField("String", "UPDATES", "\"https://github.com/vikramma27/railcomet/releases\"")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    signingConfigs {
        if (storePath.isPresent) create("release") {
            storeFile = file(storePath.get())
            storePassword = System.getenv("SIGNING_PASSWORD")
            keyAlias = "railcomet"
            keyPassword = System.getenv("SIGNING_PASSWORD")
        }
    }
    buildTypes {
        debug { buildConfigField("String", "SERVER", "\"\""); buildConfigField("String", "UPDATES", "\"${providers.environmentVariable("UPDATES").orElse("").get()}\"") }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    // The tests of the core run on the phone too: Android has its own engine for text patterns, and it is stricter than the one on a computer.
    sourceSets { getByName("androidTest") { kotlin.srcDir("../core/src/test/kotlin"); resources.srcDir("../core/src/test/resources") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    // Kept as it is, because its length is compared with the copy the text reader works from.
    androidResources { noCompress += "traineddata" }
    packaging { resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES") }
    lint { abortOnError = true; warningsAsErrors = false; disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion") }
}


dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.service)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.sqlite)
    implementation(libs.sqlcipher)
    implementation(libs.work)
    implementation(libs.biometric)
    implementation(libs.glance)
    implementation(libs.messaging)
    implementation(libs.serialization)
    implementation(libs.coroutines)
    implementation(libs.pdfbox)
    implementation(libs.tesseract)
    implementation(libs.zxing)
    // Only pictures are read, so its camera part stays out of the app. The compiler still wants to see the names it uses.
    implementation(libs.zxingcpp) { exclude(group = "androidx.camera") }
    compileOnly(libs.camera.core)
    implementation(libs.play.auth)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext)
    androidTestImplementation(libs.uiautomator)
    debugImplementation(libs.compose.ui.test.manifest)
}
