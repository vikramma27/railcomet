pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google(); mavenCentral()
        // Only the text reader for pictures of tickets comes from here; it is published nowhere else.
        exclusiveContent { forRepository { maven("https://jitpack.io") }; filter { includeGroup("cz.adaptech.tesseract4android") } }
    }
}
rootProject.name = "railcomet"
include(":core", ":app")
