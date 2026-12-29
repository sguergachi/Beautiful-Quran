pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Kotlin/JS adds the nodejs.org / yarnpkg Ivy distribution repos during task
    // resolution; FAIL_ON_PROJECT_REPOS rejects them (KT-51379).
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "BeautifulQuran"
include(":app")
include(":baselineprofile")
include(":shared")
