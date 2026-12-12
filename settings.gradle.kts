pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Mirror Google untuk Maven Central (Mengatasi HTTP 429)
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        // Mirror Aliyun (Cadangan jika Google lambat)
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "StretchPlay"
include(":app")
