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
        // Python's packages: yt-dlp and nothing else.
        exclusiveContent {
            forRepository {
                ivy("https://files.pythonhosted.org/packages/py3/y/") {
                    name = "PyPI"
                    patternLayout { artifact("[module]/[classifier]-[revision]-py3-none-any.[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeGroup("pypi") }
        }
    }
}

rootProject.name = "loopivy"

include(":core", ":media", ":phonelink", ":companion", ":shares", ":provider", ":app", ":phone")
// Optional: Loopivy builds and works without it.
include(":source-youtube")

// Third-party source, vendored unchanged. scripts/quality_gates.sh checks its hashes.
include(":projectivy-api")
project(":projectivy-api").projectDir = file("vendor/projectivy-api")
