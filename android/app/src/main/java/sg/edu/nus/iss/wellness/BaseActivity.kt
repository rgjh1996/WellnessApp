package sg.edu.nus.iss.wellness                                                                // Application package.

import android.content.Intent                                                                  // Navigate between screens.
import android.os.Bundle                                                                       // Receive lifecycle state.
import android.view.View                                                                       // Apply system bar insets.
import android.widget.Toast                                                                    // Display short feedback.
import androidx.appcompat.app.AppCompatActivity                                                // Use the same activity base as the course walkthrough.
import androidx.activity.enableEdgeToEdge                                                      // Apply the same system bar behaviour to older devices.
import androidx.core.view.isVisible                                                            // Hide the tabs while typing.
import com.google.android.material.bottomnavigation.BottomNavigationView                       // Display the main navigation.
import androidx.core.view.ViewCompat                                                           // Use AndroidX on older and newer devices.
import androidx.core.view.WindowCompat                                                         // Control the keyboard across activities.
import androidx.core.view.WindowInsetsCompat                                                   // Keep content clear of the status and navigation bars.
import com.google.android.material.dialog.MaterialAlertDialogBuilder                           // Confirm a user-requested discard.
import sg.edu.nus.iss.wellness.data.network.ApiException                                       // ApiException for this screen.
import sg.edu.nus.iss.wellness.data.network.RetrofitClient                                     // RetrofitClient for this screen.

abstract class BaseActivity : AppCompatActivity() {                                            // Author: ryan. Share login and phone setup between screens.
    protected val client by lazy { RetrofitClient(connection()) }                              // Configure the selected PC on first use.
    protected lateinit var storage: TokenStorage                                               // Hold session preferences.
    protected val auth: String get() = "Bearer ${storage.readToken()}"                         // Send the signed JWT as a bearer token.

    override fun onCreate(savedInstanceState: Bundle?) {                                       // Initialize shared activity state.
        super.onCreate(savedInstanceState)                                                     // Call Android lifecycle implementation.
        enableEdgeToEdge()                                                                     // Handle all window insets in one place.
        storage = TokenStorage(this)                                                           // Open session preferences.
    }                                                                                          // End initialization.

    protected fun fitSystemBars(view: View) {                                                  // Keep content outside system bars.
        val tabs = view.findViewById<BottomNavigationView>(R.id.navigation)                    // Secondary pages use a Back button.
        if (tabs != null) configureTabs(tabs)                                                  // Match navigation to this screen.
        ViewCompat.setOnApplyWindowInsetsListener(view) { target, insets ->                    // Handle target SDK edge-to-edge layout.
            val edges = WindowInsetsCompat.Type.systemBars() or                                // Include the status and navigation bars.
                WindowInsetsCompat.Type.displayCutout()                                        // Protect against camera cutouts.
            val bars = insets.getInsets(edges or WindowInsetsCompat.Type.ime())                // Use the larger of the keyboard and system insets on each edge.
            target.setPadding(bars.left, bars.top, bars.right, bars.bottom)                    // Let each layout choose its inner spacing.
            tabs?.isVisible = !insets.isVisible(WindowInsetsCompat.Type.ime())                 // Give text input more room.
            WindowInsetsCompat.CONSUMED                                                        // Avoid a second inset inside Material navigation.
        }                                                                                      // End inset listener.
        view.requestApplyInsets()                                                              // Request initial insets.
    }                                                                                          // End layout helper.

    private fun configureTabs(tabs: BottomNavigationView) {                                    // Keep one Home and at most one other main tab.
        val pages = mapOf(                                                                     // Map menu IDs to the activities from the manifest.
            R.id.tabHome to HomeActivity::class.java,                                          // Daily summary.
            R.id.tabRecords to RecordsActivity::class.java,                                    // Sleep and exercise.
            R.id.tabMeals to MealsActivity::class.java,                                        // Nutrition.
            R.id.tabAssistant to ChatActivity::class.java,                                     // Conversation and goal reviews.
            R.id.tabMore to MoreActivity::class.java                                           // Settings and local screen time.
        )                                                                                      // End destinations.
        tabs.selectedItemId = pages.entries.first { it.value == javaClass }.key                // Highlight the active tab.
        tabs.setOnItemReselectedListener { }                                                   // Avoid opening a duplicate screen.
        tabs.setOnItemSelectedListener { item ->                                               // Switch tabs with an explicit intent.
            val intent = Intent(this, pages.getValue(item.itemId))                             // Use the selected activity.
            intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)                                 // Keep the tab bar stationary.
            if (item.itemId == R.id.tabHome) {                                                 // Return to the existing dashboard.
                val flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP  // Reuse Home.
                intent.addFlags(flags)                                                         // Clear the screens above it.
            }                                                                                  // Other tabs start fresh.
            leaveScreen {                                                                      // Let the active form check for unsaved changes.
                startActivity(intent)                                                          // Open the selected screen once the user agrees.
                if (this !is HomeActivity) finish()                                            // Return to Home on Back.
            }                                                                                  // End tab navigation.
            false                                                                              // The new activity selects its own tab.
        }                                                                                      // End tab selection.
    }                                                                                          // End navigation.

    protected open fun leaveScreen(proceed: () -> Unit) {                                      // Editors can ask before navigating away.
        proceed()                                                                              // Read-only screens can leave immediately.
    }                                                                                          // End navigation hook.

    protected fun confirmDiscard(proceed: () -> Unit) {                                        // Ask only when the user has edited a draft.
        MaterialAlertDialogBuilder(this)                                                       // Use the same dialog on all editable screens.
            .setTitle(R.string.discard_title)                                                  // Explain what is about to happen.
            .setMessage(R.string.discard_message)                                              // Clarify that only unsaved changes are lost.
            .setNegativeButton(R.string.keep_editing, null)                                    // Cancel, Back and outside taps keep the draft.
            .setPositiveButton(R.string.discard_changes) { _, _ -> proceed() }                 // Follow the original action.
            .show()                                                                            // Wait for a decision.
    }                                                                                          // End discard confirmation.

    protected fun connection(): String {                                                       // Choose USB by default on a physical Android phone.
        val virtual = android.os.Build.HARDWARE in listOf("goldfish", "ranchu")                // Standard Android Studio emulators.
        val default = if (virtual) "emulator" else "usb"                                       // Retain the lecturer emulator address for local testing.
        val server = getSharedPreferences("server", MODE_PRIVATE)                              // Read local connection settings.
        return server.getString("host", default) ?: default                                    // Fall back to the expected route.
    }                                                                                          // End connection lookup.

    protected fun openConnection() {                                                           // Also available when a previous network is unreachable.
        startActivity(Intent(this, ConnectionActivity::class.java))                            // Only change the saved address after a successful test.
    }                                                                                          // End connection settings.

    protected fun requireLogin(): Boolean {                                                    // Check for a token. The API checks expiry and owner.
        if (storage.readToken().isNotBlank()) return true                                      // Continue when a token exists.
        loginScreen()                                                                          // Return to login otherwise.
        return false                                                                           // Stop protected initialization.
    }                                                                                          // End local check.

    protected fun loginScreen() {                                                              // Clear local session and navigation history.
        storage.clearSession()                                                                 // Forget credentials.
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK           // New task only.
        startActivity(Intent(this, MainActivity::class.java).addFlags(flags))                  // Discard private history.
        finish()                                                                               // Close protected screen.
    }                                                                                          // End session reset.

    protected fun errorMessage(error: Throwable): String {                                     // Handle API failures shared by signed-in screens.
        if (error is ApiException && error.status == 401) {                                    // The JWT expired or was revoked.
            if (!isFinishing) {                                                                // Only the first rejected request should redirect
                toast("Session expired. Please log in again.")                                 // Show the reason while the sign-in screen opens
                loginScreen()                                                                  // Clear the expired session
            }                                                                                  // Other pending responses need no new screen
            return "Session expired. Please log in."                                           // Explain the return to login.
        }                                                                                      // Other errors need no change of account.
        return error.message ?: "Unable to complete this request."                             // Use the repository's error message.
    }                                                                                          // End error handling.

    protected fun hideKeyboard() {                                                             // Make room for results and progress.
        WindowCompat.getInsetsController(window, window.decorView)                             // Use the active window.
            .hide(WindowInsetsCompat.Type.ime())                                               // Dismiss the on-screen keyboard.
    }                                                                                          // End keyboard helper.

    protected fun toast(message: String) {                                                     // Show a short status message.
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()                                // Use a long toast.
    }                                                                                          // End feedback helper.
}                                                                                              // End base class.
