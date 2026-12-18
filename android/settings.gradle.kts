pluginManagement {                                                           // Author: ryan. Locate plugins before the app module is configured.
    repositories {                                                           // Use these repositories for Gradle plugins.
        google {                                                             // Get the Android build tools from Google.
            content {                                                        // Limit this repository to the Android and Google plugin groups.
                includeGroupByRegex("com\\.android.*")                       // Resolve Android tooling.
                includeGroupByRegex("com\\.google.*")                        // Resolve Google plugins.
                includeGroupByRegex("androidx.*")                            // Resolve AndroidX plugins.
            }                                                                // End repository filters.
        }                                                                    // End Google plugin repository.
        mavenCentral()                                                       // Look up JVM plugin dependencies on Maven Central.
        gradlePluginPortal()                                                 // Find additional Gradle plugins on the plugin portal.
    }                                                                        // End plugin repositories.
}                                                                            // End plugin management.
plugins {                                                                    // Configure toolchain discovery for the Gradle build.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"   // Resolve a compatible JDK when Gradle needs one.
}                                                                            // End toolchain settings.
dependencyResolutionManagement {                                             // Keep dependency repositories in this file.
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)             // Reject module-specific repositories so every build uses the same sources.
    repositories {                                                           // Search these locations for app libraries.
        google()                                                             // Resolve AndroidX and Material libraries.
        mavenCentral()                                                       // Resolve Retrofit, Gson and JUnit.
    }                                                                        // End library repositories.
}                                                                            // End dependency resolution.
rootProject.name = "WellnessCA"                                              // Name the project in Android Studio.
include(":app")                                                              // Build the app module inside android/app.
