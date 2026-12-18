plugins {                                                 // Author: ryan. Declare the Android build plugin once for the project.
    alias(libs.plugins.android.application) apply false   // Only the app module applies the plugin and produces an APK.
}                                                         // End project plugins.
