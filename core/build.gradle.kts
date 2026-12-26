// Everything that can be decided without Android: reading notices, matching, alarm rules, search.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    api(libs.serialization)
    testImplementation(libs.junit)
}
tasks.test {
    // The real offline data, so the tests check what ships.
    systemProperty("rail.assets", rootProject.file("app/src/main/assets/rail").path)
    inputs.files(fileTree(rootProject.file("app/src/main/assets/rail")))
    testLogging { events("failed", "skipped"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
