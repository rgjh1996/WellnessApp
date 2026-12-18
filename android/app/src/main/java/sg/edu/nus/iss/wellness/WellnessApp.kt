package sg.edu.nus.iss.wellness                                                          // Application package.

import android.app.Application                                                           // Initialise the appearance before creating any screens.
import androidx.appcompat.app.AppCompatDelegate                                          // Choose the app-wide day or night theme.

class WellnessApp : Application() {                                                      // Author ryan. Remember one appearance for this phone.
    override fun onCreate() {                                                            // Called once when the app process starts.
        super.onCreate()                                                                 // Initialise Android services.
        val settings = getSharedPreferences("appearance", MODE_PRIVATE)                  // Use the value selected in More.
        val mode = settings.getInt("night", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)  // Follow the device by default.
        AppCompatDelegate.setDefaultNightMode(mode)                                      // Apply matching resources across all activities.
    }                                                                                    // End initialisation.
}                                                                                        // End application.
