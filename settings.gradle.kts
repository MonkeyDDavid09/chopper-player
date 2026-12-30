// Dependencies are pre-fetched into a local file Maven repo (tools/fetch_deps.py)
// because Java/Gradle cannot reach the network from this build VM (direct TCP blocked).
// On a normal machine (no local repo) google()/mavenCentral() are used as usual.
pluginManagement {
    repositories {
        val localRepo = java.io.File(System.getenv("HOME") ?: System.getProperty("user.home"), "workspace/toolchains/maven-local")
        if (localRepo.exists()) {
            maven {
                name = "LocalDeps"
                url = localRepo.toURI()
            }
        } else {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        val localRepo = java.io.File(System.getenv("HOME") ?: System.getProperty("user.home"), "workspace/toolchains/maven-local")
        if (localRepo.exists()) {
            maven {
                name = "LocalDeps"
                url = localRepo.toURI()
            }
        } else {
            google()
            mavenCentral()
        }
    }
}
rootProject.name = "ChopperPlayer"
include(":app")
