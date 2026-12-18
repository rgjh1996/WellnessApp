package sg.edu.nus.iss.wellness                                                                  // Author: ryan. Check the PC before changing routes.

import android.os.Bundle                                                                         // Restore the current route when opening settings.
import android.view.View                                                                         // Keep test results in the visible area.
import android.view.inputmethod.EditorInfo                                                       // Let the keyboard submit the PC address.
import androidx.core.content.ContextCompat                                                       // Resolve theme colours.
import androidx.core.content.edit                                                                // Remember the tested connection.
import androidx.core.view.isVisible                                                              // Show only controls for the chosen route.
import androidx.core.widget.doAfterTextChanged                                                   // Clear stale errors after editing.
import androidx.lifecycle.lifecycleScope                                                         // Cancel a test if the user leaves.
import javax.net.ssl.SSLException                                                                // Explain an untrusted PC certificate.
import kotlinx.coroutines.CancellationException                                                  // Preserve normal coroutine cancellation.
import kotlinx.coroutines.launch                                                                 // Keep the form responsive during the test.
import kotlinx.coroutines.withTimeoutOrNull                                                      // Bound the health check.
import sg.edu.nus.iss.wellness.data.network.RetrofitClient                                       // Probe the proposed host without sending credentials.
import sg.edu.nus.iss.wellness.databinding.ActivityConnectionBinding                             // Bind activity_connection.xml.

class ConnectionActivity : BaseActivity() {                                                      // Settings shared by signed-in and signed-out users.
    private lateinit var binding: ActivityConnectionBinding                                      // Form controls.

    override fun onCreate(savedInstanceState: Bundle?) {                                         // Set up the current connection.
        super.onCreate(savedInstanceState)                                                       // Initialise account storage.
        binding = ActivityConnectionBinding.inflate(layoutInflater)                              // Inflate the settings layout.
        setContentView(binding.root)                                                             // Show the page.
        fitSystemBars(binding.root)                                                              // Leave room for system controls and the keyboard.
        binding.backButton.setOnClickListener { finish() }                                       // Discard untested changes.
        binding.switchNote.isVisible = storage.readToken().isNotBlank()                          // Warn signed-in users about switching.
        binding.routes.setOnCheckedChangeListener { _, id ->                                     // Update instructions when the route changes.
            binding.addressBox.isVisible = id == R.id.wifi                                       // USB and the emulator have fixed addresses.
            binding.addressBox.error = null                                                      // Clear errors for the previous selection.
            binding.statusText.isVisible = false                                                 // Discard the previous result.
            val help = when (id) {                                                               // Provide the matching PC instructions.
                R.id.usb -> R.string.connection_usb_help                                         // Forward the API port over the cable.
                R.id.wifi -> R.string.connection_wifi_help                                       // Obtain a private address from the PC.
                else -> R.string.connection_emulator_help                                        // Start the local VS Code task.
            }                                                                                    // End route selection.
            binding.help.setText(help)                                                           // Show the relevant instructions.
        }                                                                                        // End route listener.
        when (val current = connection()) {                                                      // Preselect the saved or default route.
            "usb" -> binding.usb.isChecked = true                                                // Default for physical phones.
            "emulator" -> binding.emulator.isChecked = true                                      // Default for virtual devices.
            else -> {                                                                            // A saved address means Wi-Fi.
                binding.wifi.isChecked = true                                                    // Reveal the field.
                binding.address.setText(current)                                                 // Allow a changed address to be corrected.
            }                                                                                    // End Wi-Fi setup.
        }                                                                                        // End initial selection.
        binding.address.doAfterTextChanged {                                                     // Editing the address invalidates any earlier result.
            binding.addressBox.error = null                                                      // Remove an old validation message.
            binding.statusText.isVisible = false                                                 // Require a fresh check.
        }                                                                                        // End editing listener.
        binding.address.setOnEditorActionListener { _, action, _ ->                              // Accept Done from the keyboard.
            if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false     // Preserve other keys.
            testConnection()                                                                     // Use the same health check as the button.
            true                                                                                 // Consume Done.
        }                                                                                        // End keyboard listener.
        binding.testButton.setOnClickListener { testConnection() }                               // Test without changing the existing session.
    }                                                                                            // End onCreate.

    private fun testConnection() {                                                               // Verify the proposed route with an unauthenticated request.
        if (!binding.testButton.isEnabled) return                                                // Ignore repeated taps.
        val host = when (binding.routes.checkedRadioButtonId) {                                  // Use the names expected by RetrofitClient.
            R.id.usb -> "usb"                                                                    // Localhost via port forwarding.
            R.id.emulator -> "emulator"                                                          // Host through the emulator alias.
            else -> binding.address.text.toString().trim()                                       // Private network address.
        }                                                                                        // End host selection.
        if (binding.wifi.isChecked && !privateAddress(host)) {                                   // Refuse external or malformed addresses.
            binding.addressBox.error = getString(R.string.connection_invalid)                    // Show the expected format.
            binding.address.requestFocus()                                                       // Keep editing in the address field.
            return                                                                               // Do not contact an invalid address.
        }                                                                                        // End validation.
        hideKeyboard()                                                                           // Show results.
        val controls = with(binding) {                                                           // Find controls that can change the connection.
            listOf(testButton, addressBox, usb, wifi, emulator)                                  // Lock all routes together.
        }                                                                                        // End control list.
        controls.forEach { it.isEnabled = false }                                                // Back can still cancel the request.
        binding.statusText.isVisible = false                                                     // Clear the previous test.
        binding.testButton.setText(R.string.connection_busy)                                     // Show progress.
        lifecycleScope.launch {                                                                  // The request ends automatically if the activity closes.
            try {                                                                                // Only a recognised service may replace the saved host.
                val result = withTimeoutOrNull(8000) { RetrofitClient(host).authApi.health() }   // Wait up to eight seconds.
                when {                                                                           // Match the result to an action.
                    result == null -> showStatus(connectionError())                              // Network timeout.
                    result.service != "WellnessCA" -> showStatus(R.string.connection_wrong_api)  // A different service.
                    host == connection() -> showStatus(R.string.connection_ok, true)             // Retain the current session.
                    else -> {                                                                    // A working route has changed.
                        getSharedPreferences("server", MODE_PRIVATE).edit {                      // Save a working route.
                            putString("host", host)                                              // Keep the host for future launches.
                        }                                                                        // Commit the selected route.
                        val signedIn = storage.readToken().isNotBlank()                          // Existing sessions belong to the previous PC.
                        val text = if (signedIn) R.string.connection_changed                     // Sign in again.
                            else R.string.connection_saved                                       // First connection.
                        toast(getString(text))                                                   // Confirm the change on the next screen.
                        loginScreen()                                                            // Recreate the API client and clear the old token.
                    }                                                                            // End saving.
                }                                                                                // End result handling.
            } catch (e: CancellationException) {                                                 // Back or rotation cancelled the request.
                throw e                                                                          // Let the activity lifecycle handle cancellation.
            } catch (_: SSLException) {                                                          // Certificate mismatch or handshake failure.
                showStatus(R.string.connection_certificate)                                      // Offer the correct build or USB.
            } catch (_: Exception) {                                                             // The PC did not answer successfully.
                showStatus(connectionError())                                                    // Offer troubleshooting for the selected connection.
            } finally {                                                                          // Restore every control after the check.
                controls.forEach { it.isEnabled = true }                                         // Allow a correction or retry.
                binding.testButton.setText(R.string.connection_test)                             // Restore the action label.
            }                                                                                    // End cleanup.
        }                                                                                        // End health check.
    }                                                                                            // End testConnection.

    private fun connectionError() = when (binding.routes.checkedRadioButtonId) {                 // Target the likely failure.
        R.id.usb -> R.string.connection_usb_error                                                // Check forwarding and cable.
        R.id.wifi -> R.string.connection_wifi_error                                              // Check the address and network.
        else -> R.string.connection_emulator_error                                               // Check the local server.
    }                                                                                            // End connectionError.

    private fun showStatus(message: Int, success: Boolean = false) {                             // Show the last test near the button.
        val colour = if (success) R.color.primary else R.color.danger                            // Reinforce the text with colour.
        binding.statusText.setTextColor(ContextCompat.getColor(this, colour))                    // Match day or night mode.
        binding.statusText.setText(message)                                                      // Explain the result in words.
        binding.statusText.isVisible = true                                                      // Announce it to accessibility services.
        binding.connectionScroll.post { binding.connectionScroll.fullScroll(View.FOCUS_DOWN) }   // Reveal it on short screens.
    }                                                                                            // End showStatus.

    private fun privateAddress(value: String): Boolean {                                         // Permit only private IPv4 networks.
        val parts = value.split('.')                                                             // An IPv4 address has four decimal parts.
        if (parts.size != 4) return false                                                        // Reject URLs and incomplete input.
        for (part in parts) {                                                                    // Validate before parsing.
            if (part.length !in 1..3) return false                                               // Each group has one to three digits.
            if (part.any { it !in '0'..'9' }) return false                                       // Reject non-ASCII digits.
            if (part.toInt() > 255) return false                                                 // Enforce the IPv4 limit.
        }                                                                                        // End octet validation.
        val first = parts[0].toInt()                                                             // Network prefix.
        val second = parts[1].toInt()                                                            // The next octet distinguishes private ranges.
        return first == 10 || first == 192 && second == 168 || first == 172 && second in 16..31  // RFC 1918.
    }                                                                                            // End privateAddress.
}                                                                                                // End ConnectionActivity.
