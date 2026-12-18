plugins {                                                                       // Author: ryan. Build the installable Android application.
    alias(libs.plugins.android.application)                                     // Use the Android plugin version in gradle/libs.versions.toml.
}                                                                               // Finish plugin setup.
android {                                                                       // Configure the single app module.
    namespace = "sg.edu.nus.iss.wellness"                                       // Generated binding and resource classes live under this package.
    compileSdk {                                                                // Select the APIs available when compiling the app.
        version = release(37)                                                   // Build against API 37. Older devices are supported through runtime checks.
    }                                                                           // End compile SDK settings.
    defaultConfig {                                                             // Apply these defaults to the debug and release variants.
        applicationId = "sg.edu.nus.iss.wellness"                               // Android uses this unique ID to install and update the app.
        minSdk = 24                                                             // API 24 permits Android 7 and later. Screen time separately checks for API 28.
        targetSdk = 36                                                          // Use Android 16 behaviour on recent phones.
        versionCode = 1                                                         // Android compares this number when installing an update.
        versionName = "1.0"                                                     // Show this release name in app information.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"   // Run device tests using AndroidX.
    }                                                                           // End shared app settings.
    buildTypes {                                                                // Configure how Android packages each build.
        release {                                                               // Settings below apply to release builds.
            optimization {                                                      // Configure Android code optimisation.
                enable = false                                                  // Keep the course build easy to debug.
            }                                                                   // End optimisation settings.
        }                                                                       // End release settings.
    }                                                                           // End build variants.
    buildFeatures {                                                             // Choose generated Android features.
        viewBinding = true                                                      // Generate a binding class for each XML layout at build time.
    }                                                                           // End generated features.
    compileOptions {                                                            // Set Java language and bytecode compatibility.
        sourceCompatibility = JavaVersion.VERSION_11                            // Allow Java 11 syntax in this module.
        targetCompatibility = JavaVersion.VERSION_11                            // Use Java 11 bytecode independently of the JDK running Gradle.
    }                                                                           // End Java options.
}                                                                               // End app configuration.
dependencies {                                                                  // Libraries are named in the version catalogue.
    implementation(libs.androidx.activity.ktx)                                  // Kotlin helpers for Android activities.
    implementation(libs.androidx.appcompat)                                     // Android compatibility classes for older devices.
    implementation(libs.androidx.constraintlayout)                              // Support constraints in XML layouts.
    implementation(libs.androidx.core.ktx)                                      // Use ViewCompat for keyboard, display cutout and system bar insets.
    implementation(libs.androidx.exifinterface)                                 // Read camera rotation with AndroidX.
    implementation(libs.androidx.lifecycle.runtime)                             // Cancel screen requests when the activity is destroyed.
    implementation(libs.androidx.recyclerview)                                  // Reuse message rows in longer conversations.
    implementation(libs.material)                                               // Material user interface components.
    implementation(libs.retrofit)                                               // Turn ApiService annotations into HTTP requests.
    implementation(libs.retrofit.converter.gson)                                // Map Kotlin models to and from the API's JSON.
    testImplementation(libs.junit)                                              // Run screen time calculations on the JVM without a phone.
    androidTestImplementation(libs.androidx.espresso.core)                      // Provide on-device UI matchers and actions.
    androidTestImplementation(libs.androidx.junit)                              // Support JUnit assertions in Android tests.
}                                                                               // End library list.
