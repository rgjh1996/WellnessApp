package sg.edu.nus.iss.wellness                                                                  // Author: ryan. Goals, appearance and account settings.

import android.content.Intent                                                                    // Open device screen time.
import android.os.Bundle                                                                         // Restore activity state.
import android.view.inputmethod.EditorInfo                                                       // Save goals from the keyboard.
import android.widget.RadioGroup                                                                 // Arrange theme choices to fit the display.
import androidx.activity.addCallback                                                             // Check for unsaved goals when going back.
import androidx.appcompat.app.AppCompatDelegate                                                  // Apply the app-wide day or night theme.
import androidx.core.content.edit                                                                // Save the theme with the Kotlin helper.
import androidx.core.view.isVisible                                                              // Hide a missing account label.
import androidx.core.widget.doAfterTextChanged                                                   // Clear field errors during edits.
import androidx.lifecycle.lifecycleScope                                                         // Tie logout to this activity.
import com.google.android.material.dialog.MaterialAlertDialogBuilder                             // Ask before a local-only logout.
import kotlinx.coroutines.launch                                                                 // Contact the PC without blocking the interface.
import kotlinx.coroutines.withTimeoutOrNull                                                      // Offer a local logout if the PC stops responding.
import sg.edu.nus.iss.wellness.data.network.ApiException                                         // Recognise an already expired session.
import sg.edu.nus.iss.wellness.data.repository.AuthRepository                                    // Revoke the server session.
import sg.edu.nus.iss.wellness.databinding.ActivityMoreBinding                                   // Access activity_more.xml.

class MoreActivity : BaseActivity() {                                                            // Settings for the current user and device.
    private lateinit var binding: ActivityMoreBinding                                            // Settings controls.

    override fun onCreate(savedInstanceState: Bundle?) {                                         // Prepare More.
        super.onCreate(savedInstanceState)                                                       // Load the account token.
        if (!requireLogin()) return                                                              // Only signed-in users have goals.
        binding = ActivityMoreBinding.inflate(layoutInflater)                                    // Create the settings page.
        setContentView(binding.root)                                                             // Show the layout.
        fitSystemBars(binding.root)                                                              // Configure system insets and bottom navigation.
        val username = storage.username()                                                        // Identify the account that owns these goals.
        binding.accountText.isVisible = username.isNotBlank()                                    // Older sessions may lack a username.
        binding.accountText.text = getString(R.string.more_account, username)                    // Show who is signed in.
        setupGoals()                                                                             // Load local targets and connect the form.
        setupTheme()                                                                             // Reflect the saved appearance.
        binding.usageButton.setOnClickListener {                                                 // Screen time stays on this phone.
            startActivity(Intent(this, ScreenTimeActivity::class.java))                          // Show access instructions or a report.
        }                                                                                        // End screen time action.
        binding.connectionButton.setOnClickListener { openConnection() }                         // Check the PC connection.
        binding.logoutButton.setOnClickListener { leaveScreen { logout() } }                     // Check pending goal edits before signing out.
        onBackPressedDispatcher.addCallback(this) { leaveScreen { finish() } }                   // Use the same check on Android Back.
    }                                                                                            // End onCreate.

    override fun leaveScreen(proceed: () -> Unit) {                                              // Protect unsaved goal edits on Back, logout or another tab.
        if (!binding.logoutButton.isEnabled) return                                              // Wait for the current sign-out request.
        val saved = DailyGoals.read(this)                                                        // Compare against the active account on this device.
        val hours = binding.sleepGoalText.text.toString().asHours()                              // Equivalent decimal formats count as unchanged.
        val minutes = binding.exerciseGoalText.text.toString().toIntOrNull()                     // Treat an empty edit as unfinished.
        if (hours != saved.sleepHours || minutes != saved.exerciseMinutes) {                     // Ask only when a target changed.
            confirmDiscard(proceed)                                                              // Let the user return and tap Save goals.
        } else proceed()                                                                         // Nothing is waiting to be saved.
    }                                                                                            // End goal draft check.

    private fun setupGoals() {                                                                   // Load the targets for this account.
        val goals = DailyGoals.read(this)                                                        // Use defaults when the user has not saved any goals.
        binding.sleepGoalText.setText(goals.sleepHours.forInput())                               // Keep fractional hours.
        binding.exerciseGoalText.setText(goals.exerciseMinutes.forInput())                       // Show whole minutes.
        binding.sleepGoalText.doAfterTextChanged { binding.sleepBox.error = null }               // Clear the sleep warning.
        binding.exerciseGoalText.doAfterTextChanged { binding.exerciseBox.error = null }         // Clear the exercise warning.
        binding.saveButton.setOnClickListener { saveGoals() }                                    // Save the two fields as one change.
        binding.exerciseGoalText.setOnEditorActionListener { _, action, _ ->                     // Support keyboard completion.
            if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false     // Preserve other keys.
            saveGoals()                                                                          // Apply the same checks as the button.
            true                                                                                 // Consume Done.
        }                                                                                        // End keyboard listener.
    }                                                                                            // End setupGoals.

    private fun saveGoals() {                                                                    // Validate both targets before writing either one.
        val hours = binding.sleepGoalText.text.toString().asHours()                              // Allow decimal commas.
        val minutes = binding.exerciseGoalText.text.toString().toIntOrNull()                     // Reject fractional minutes.
        if (hours == null || hours !in 1.0..24.0) {                                              // Sleep must fit a single day.
            binding.sleepBox.error = getString(R.string.more_sleep_error)                        // Explain the allowed range.
            binding.sleepGoalText.requestFocus()                                                 // Focus the invalid value.
            return                                                                               // Keep both existing goals.
        }                                                                                        // End hours validation.
        if (minutes == null || minutes !in 1..1440) {                                            // A day has at most 1,440 minutes.
            binding.exerciseBox.error = getString(R.string.more_exercise_error)                  // Give a specific correction.
            binding.exerciseGoalText.requestFocus()                                              // Focus exercise minutes.
            return                                                                               // Leave saved goals unchanged.
        }                                                                                        // End minutes validation.
        DailyGoals(hours, minutes).save(this)                                                    // Update the preferences used by Home and AI reviews.
        hideKeyboard()                                                                           // Restore tabs.
        binding.root.clearFocus()                                                                // Finish editing.
        toast(getString(R.string.more_saved))                                                    // Confirm the change.
    }                                                                                            // End saveGoals.

    private fun setupTheme() {                                                                   // Use the same preferences as WellnessApp.
        val display = resources.configuration                                                    // Respect the user's display and font sizes.
        if (display.screenWidthDp < 380 || display.fontScale > 1.1f) {                           // Avoid clipped radio labels.
            binding.themeGroup.orientation = RadioGroup.VERTICAL                                 // Stack choices when space is limited.
            val modes = listOf(binding.systemButton, binding.lightButton, binding.darkButton)    // Theme options.
            for (button in modes) {                                                              // Stack the options on narrow displays.
                button.layoutParams = RadioGroup.LayoutParams(-1, -2)                            // Use full width and wrap the label.
            }                                                                                    // End responsive adjustment.
        }                                                                                        // End narrow layout.
        val settings = getSharedPreferences("appearance", MODE_PRIVATE)                          // Device-wide appearance.
        val mode = settings.getInt("night", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)          // Default to Android.
        val current = when (mode) {                                                              // Match the persisted mode to a radio button.
            AppCompatDelegate.MODE_NIGHT_NO -> R.id.lightButton                                  // Light appearance.
            AppCompatDelegate.MODE_NIGHT_YES -> R.id.darkButton                                  // Dark appearance.
            else -> R.id.systemButton                                                            // Follow system settings.
        }                                                                                        // End selection.
        binding.themeGroup.check(current)                                                        // Select before registering the listener.
        binding.themeGroup.setOnCheckedChangeListener { _, id ->                                 // Apply a new selection immediately.
            val selected = when (id) {                                                           // Convert the chosen control to an AppCompat mode.
                R.id.lightButton -> AppCompatDelegate.MODE_NIGHT_NO                              // Light.
                R.id.darkButton -> AppCompatDelegate.MODE_NIGHT_YES                              // Dark.
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM                               // System.
            }                                                                                    // End theme selection.
            settings.edit { putInt("night", selected) }                                          // Preserve the theme across launches.
            AppCompatDelegate.setDefaultNightMode(selected)                                      // Recreate screens if their colours changed.
        }                                                                                        // End appearance listener.
    }                                                                                            // End setupTheme.

    private fun logout() {                                                                       // Try to revoke the token on the server first.
        binding.logoutButton.isEnabled = false                                                   // Prevent duplicate requests.
        lifecycleScope.launch {                                                                  // Let Retrofit perform the request asynchronously.
            val reply = withTimeoutOrNull(8000) { AuthRepository(client.authApi).logout(auth) }  // Bound the wait.
            binding.logoutButton.isEnabled = true                                                // Permit another attempt if the PC was unavailable.
            val expired = (reply?.exceptionOrNull() as? ApiException)?.status == 401             // The server already rejects this token.
            if (reply?.isSuccess == true || expired) {                                           // Neither outcome leaves an active login on this phone.
                loginScreen()                                                                    // Clear local credentials and remove the signed-in screens.
            } else {                                                                             // Ask before removing only this phone's session.
                MaterialAlertDialogBuilder(this@MoreActivity)                                    // Match the selected appearance.
                    .setTitle(R.string.more_signout)                                             // Identify the pending action.
                    .setMessage(R.string.more_logout_failed)                                     // Explain that the server did not confirm.
                    .setPositiveButton(R.string.more_local) { _, _ -> loginScreen() }            // Confirm local logout.
                    .setNegativeButton(R.string.more_keep, null)                                 // Keep the session for a retry.
                    .show()                                                                      // Wait for the user's choice.
            }                                                                                    // End logout result.
        }                                                                                        // End logout request.
    }                                                                                            // End logout.
}                                                                                                // End MoreActivity.
