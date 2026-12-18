package sg.edu.nus.iss.wellness                                                                  // Author: ryan. Sign in or return to the current account.

import android.content.Intent                                                                    // Navigate to the dashboard.
import android.os.Bundle                                                                         // Receive Android activity state.
import android.view.inputmethod.EditorInfo                                                       // Let the keyboard submit the password.
import androidx.core.view.isVisible                                                              // Show errors only when needed.
import androidx.core.widget.doAfterTextChanged                                                   // Clear a field error as the user edits.
import androidx.lifecycle.lifecycleScope                                                         // Cancel the request when this activity closes.
import java.io.IOException                                                                       // Recognise a network problem.
import kotlinx.coroutines.launch                                                                 // Keep sign-in responsive.
import kotlinx.coroutines.withTimeoutOrNull                                                      // Limit the wait for a PC that stops responding.
import sg.edu.nus.iss.wellness.data.model.LoginRequest                                           // Send the credentials together.
import sg.edu.nus.iss.wellness.data.network.ApiException                                         // Distinguish invalid credentials from server errors.
import sg.edu.nus.iss.wellness.data.repository.AuthRepository                                    // Reuse the course repository pattern.
import sg.edu.nus.iss.wellness.databinding.ActivityMainBinding                                   // Read the sign-in controls safely.

class MainActivity : BaseActivity() {                                                            // Entry point for Wellness.
    private lateinit var binding: ActivityMainBinding                                            // Views from activity_main.xml.
    private val repository by lazy { AuthRepository(client.authApi) }                            // Connect only when signing in.

    override fun onCreate(savedInstanceState: Bundle?) {                                         // Prepare the sign-in screen.
        super.onCreate(savedInstanceState)                                                       // Initialise token storage.
        if (storage.readToken().isNotBlank()) {                                                  // Continue an existing session.
            openHome()                                                                           // The backend checks the token on authenticated requests.
            return                                                                               // Avoid flashing the login screen.
        }                                                                                        // End session check.
        binding = ActivityMainBinding.inflate(layoutInflater)                                    // Create the login form.
        setContentView(binding.root)                                                             // Display the scrollable page.
        fitSystemBars(binding.root)                                                              // Leave room for the keyboard and system bars.
        val route = when (connection()) {                                                        // Identify the connection without revealing the PC address.
            "usb" -> R.string.connection_usb_short                                               // A physical phone with port forwarding.
            "emulator" -> R.string.connection_emulator_short                                     // A virtual Android device.
            else -> R.string.connection_wifi_short                                               // A phone on the same network.
        }                                                                                        // End route selection.
        binding.connectionButton.text = getString(R.string.login_connection, getString(route))   // Show the current route.
        binding.connectionButton.setOnClickListener { openConnection() }                         // Check or change the PC connection.
        binding.usernameText.doAfterTextChanged {                                                // The user has edited the username.
            binding.usernameBox.error = null                                                     // Remove the username warning.
            binding.statusText.isVisible = false                                                 // Discard feedback from the previous attempt.
        }                                                                                        // End username listener.
        binding.passwordText.doAfterTextChanged {                                                // The user has edited the password.
            binding.passwordBox.error = null                                                     // Remove the password warning.
            binding.statusText.isVisible = false                                                 // Clear any previous sign-in error.
        }                                                                                        // End password listener.
        binding.passwordText.setOnEditorActionListener { _, action, _ ->                         // Support the keyboard Go button.
            if (action != EditorInfo.IME_ACTION_GO) return@setOnEditorActionListener false       // Keep other actions intact.
            login()                                                                              // Use the same checks as the button.
            true                                                                                 // Consume the keyboard event.
        }                                                                                        // End keyboard listener.
        binding.loginButton.setOnClickListener { login() }                                       // Submit the form.
    }                                                                                            // End onCreate.

    private fun login() {                                                                        // Validate both fields before contacting the server.
        if (!binding.loginButton.isEnabled) return                                               // Ignore repeated submissions.
        val username = binding.usernameText.text.toString().trim()                               // Discard accidental spaces around the username.
        val password = binding.passwordText.text.toString()                                      // Preserve spaces in the password.
        if (username.isBlank()) binding.usernameBox.error = getString(R.string.login_need_user)  // Explain the first gap.
        if (password.isBlank()) {                                                                // Explain a missing password.
            binding.passwordBox.error = getString(R.string.login_need_password)                  // Prompt here.
        }                                                                                        // End password check.
        if (username.isBlank() || password.isBlank()) {                                          // Let the user correct the first missing field.
            if (username.isBlank()) binding.usernameText.requestFocus()                          // Start with the username.
            else binding.passwordText.requestFocus()                                             // Otherwise focus the password.
            return                                                                               // Keep incomplete credentials on the device.
        }                                                                                        // End field checks.
        hideKeyboard()                                                                           // Reveal the result.
        binding.statusText.isVisible = false                                                     // Clear old errors while waiting.
        setBusy(true)                                                                            // Prevent duplicate requests and connection changes.
        lifecycleScope.launch {                                                                  // Suspend while Retrofit contacts the PC.
            val reply = withTimeoutOrNull(15_000) {                                              // Limit the sign-in wait.
                repository.login(LoginRequest(username, password))                               // Ask the backend to authenticate.
            }                                                                                    // A timeout produces no reply.
            setBusy(false)                                                                       // Make the form available again after a failure.
            val result = reply?.getOrNull()                                                      // A timeout or failed request has no login response.
            if (result != null) {                                                                // Only a successful sign-in creates a local session.
                storage.saveToken(result.token, username)                                        // Scope goal preferences to this account.
                binding.passwordText.text?.clear()                                               // Remove the password before leaving.
                openHome()                                                                       // Start at the dashboard.
                return@launch                                                                    // Skip error handling.
            }                                                                                    // End successful sign-in.
            val error = reply?.exceptionOrNull()                                                 // Identify the next useful step.
            val message = when {                                                                 // Avoid displaying raw exceptions to the user.
                error is ApiException && error.status == 401 -> R.string.login_invalid           // Check both fields.
                error is IOException || reply == null -> R.string.login_offline                  // Offer connection testing.
                else -> R.string.login_failed                                                    // A server error may be temporary.
            }                                                                                    // End error selection.
            binding.statusText.setText(message)                                                  // Provide a clear recovery action.
            binding.statusText.isVisible = true                                                  // Announce the error via the live region.
        }                                                                                        // End sign-in request.
    }                                                                                            // End login.

    private fun setBusy(busy: Boolean) {                                                         // Keep the input and submitted credentials in sync.
        binding.usernameBox.isEnabled = !busy                                                    // Prevent changes while signing in.
        binding.passwordBox.isEnabled = !busy                                                    // Include the password visibility control.
        binding.loginButton.isEnabled = !busy                                                    // Block duplicate taps.
        binding.connectionButton.isEnabled = !busy                                               // Keep the server fixed during the request.
        binding.loginButton.setText(if (busy) R.string.login_wait else R.string.login_submit)    // Show progress.
    }                                                                                            // End setBusy.

    private fun openHome() {                                                                     // Enter the main app after sign-in.
        startActivity(Intent(this, HomeActivity::class.java))                                    // Open the dashboard.
        finish()                                                                                 // Back should leave the app instead of reopening the form.
    }                                                                                            // End openHome.
}                                                                                                // End MainActivity.
