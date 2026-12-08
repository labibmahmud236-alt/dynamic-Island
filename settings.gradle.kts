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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "AndroidDynamicIsland"
include(":app", ":ytdlp-common", ":ytdlp-library", ":ytdlp-ffmpeg")
project(":ytdlp-common").projectDir = file("third_party/ytdlp-common")
project(":ytdlp-library").projectDir = file("third_party/ytdlp-library")
project(":ytdlp-ffmpeg").projectDir = file("third_party/ytdlp-ffmpeg")
