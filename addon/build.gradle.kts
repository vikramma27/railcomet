// A small separate app that reads booking SMS and the GMSRailway notifications.
// It is apart from Railcomet because Android blocks sideloaded apps that ask for these permissions.
plugins { alias(libs.plugins.android.application) }

val build = providers.environmentVariable("GITHUB_RUN_NUMBER").orElse("1")
val storePath = providers.environmentVariable("SIGNING_STORE")

android {
    namespace = "io.github.vikramma27.railcomet.addon"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "io.github.vikramma27.railcomet.addon"
        minSdk = 26
        targetSdk = 36
        versionCode = build.get().toInt()
        versionName = "1.0.${build.get()}"
    }
    signingConfigs {
        if (storePath.isPresent) create("release") {
            storeFile = file(storePath.get())
            storePassword = System.getenv("SIGNING_PASSWORD")
            keyAlias = "railcomet"
            keyPassword = System.getenv("SIGNING_PASSWORD")
        }
    }
    buildTypes { release { isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")); signingConfig = signingConfigs.findByName("release") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies { testImplementation(libs.junit) }
