// Maven Central is named by its repo1 host because the cloud session's allowlist has that one.
pluginManagement {
    repositories {
        google()
        maven("https://repo1.maven.org/maven2/") { name = "MavenCentral" }
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        maven("https://repo1.maven.org/maven2/") { name = "MavenCentral" }
    }
}

rootProject.name = "loopivy"

include(":core", ":media", ":companion", ":provider", ":app")

// Third-party source, vendored unchanged. scripts/quality_gates.sh checks its hashes.
include(":projectivy-api")
project(":projectivy-api").projectDir = file("vendor/projectivy-api")
