package sg.edu.nus.iss.wellness                                                 // Application package.
import android.content.Context                                                  // Access application preferences.
import androidx.core.content.edit                                               // Apply a group of changes together.

class TokenStorage(context: Context) {                                          // Author: ryan. Use the course SharedPreferences pattern.
    private val preferences =                                                   // Keep the session private to this app.
        context.getSharedPreferences("wellness_session", Context.MODE_PRIVATE)  // Session file.

    fun saveToken(token: String, username: String) {                            // Store the account name alongside the token.
        preferences.edit {                                                      // Save both fields in one operation.
            putString("token", token)                                           // Send this token with later requests.
            putString("user", username)                                         // Keep settings separate by username.
        }                                                                       // Apply both values.
    }                                                                           // End successful sign-in.
    fun username(): String = preferences.getString("user", "").orEmpty()        // Identify this account for local goal settings.
    fun readToken(): String = preferences.getString("token", "") ?: ""          // Read token without storing the password.
    fun clearSession() {                                                        // Remove the local session.
        preferences.edit { clear() }                                            // Clear both keys on logout or expiry.
    }                                                                           // End session cleanup.
}                                                                               // End storage helper.
