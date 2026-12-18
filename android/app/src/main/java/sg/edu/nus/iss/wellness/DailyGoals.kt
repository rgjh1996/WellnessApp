package sg.edu.nus.iss.wellness                                                         // Application package.

import android.content.Context                                                          // Read and save local preferences.
import androidx.core.content.edit                                                       // Save both targets in one preferences edit.

data class DailyGoals(val sleepHours: Double = 8.0, val exerciseMinutes: Int = 30) {    // Author ryan. Match the two AI targets.
    fun save(context: Context) {                                                        // Keep goal changes on this device.
        preferences(context).edit {                                                     // Edit the active account only.
            putString("sleep", sleepHours.toString())                                   // Preserve fractional hours.
            putInt("exercise", exerciseMinutes)                                         // Keep exercise in whole minutes.
        }                                                                               // Apply both goals together.
    }                                                                                   // End update.

    companion object {                                                                  // Share defaults with the dashboard and assistant.
        private fun preferences(context: Context): android.content.SharedPreferences {  // Separate sign-ins.
            val storage = TokenStorage(context)                                         // Use the current session.
            val name = storage.username().lowercase().ifBlank {                         // Use a stable account name.
                storage.readToken().hashCode().toString()                               // Fallback for legacy sessions.
            }                                                                           // End account selection.
            return context.getSharedPreferences("goals_$name", Context.MODE_PRIVATE)    // No password is stored.
        }                                                                               // End account selection.

        fun read(context: Context): DailyGoals {                                        // Load saved goals or start with editable defaults.
            val preferences = preferences(context)                                      // Find local settings.
            val defaults = DailyGoals()                                                 // Use the course agent’s starting targets.
            val sleep = preferences.getString("sleep", null)?.toDoubleOrNull()          // Read stored hours.
                ?: defaults.sleepHours                                                  // Use the default for a new account.
            val exercise = preferences.getInt("exercise", defaults.exerciseMinutes)     // Read minutes.
            return DailyGoals(sleep, exercise)                                          // Return both values.
        }                                                                               // End lookup.
    }                                                                                   // End shared functions.
}                                                                                       // End preferences.
