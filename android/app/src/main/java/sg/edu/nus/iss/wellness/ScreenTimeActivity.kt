package sg.edu.nus.iss.wellness                                                                   // Author: ryan. Device-only screen time.

import android.content.ActivityNotFoundException                                                  // Some manufacturers omit the settings shortcut.
import android.content.Intent                                                                     // Open Android usage access on request.
import android.os.Build                                                                           // Check support for interactive screen events.
import android.os.Bundle                                                                          // Receive activity state.
import android.provider.Settings                                                                  // Locate the usage access screen.
import androidx.core.content.ContextCompat                                                        // Resolve day and night chart colours.
import androidx.core.view.isVisible                                                               // Switch between permission instructions and readings.
import androidx.lifecycle.lifecycleScope                                                          // Automatically cancel work when the activity closes.
import kotlinx.coroutines.CancellationException                                                   // Preserve lifecycle cancellation.
import kotlinx.coroutines.Dispatchers                                                             // Read device history off the UI thread.
import kotlinx.coroutines.Job                                                                     // Track the current refresh.
import kotlinx.coroutines.launch                                                                  // Start a cancellable read.
import kotlinx.coroutines.withContext                                                             // Return the result to Android's UI thread.
import sg.edu.nus.iss.wellness.databinding.ActivityScreenTimeBinding                              // Bind activity_screen_time.xml.
import sg.edu.nus.iss.wellness.databinding.ScreenTimeRowBinding                                   // Bind a row in the daily breakdown.

class ScreenTimeActivity : BaseActivity() {                                                       // Explain access and display a seven-day report.
    private lateinit var binding: ActivityScreenTimeBinding                                       // Screen controls.
    private var reading: Job? = null                                                              // Accept only the latest read.
    private val appName by lazy { applicationInfo.loadLabel(packageManager) }                     // Match the app name shown by Settings.

    override fun onCreate(savedInstanceState: Bundle?) {                                          // Prepare the report page.
        super.onCreate(savedInstanceState)                                                        // Initialise the session.
        if (!requireLogin()) return                                                               // Signed-out users return to sign-in.
        binding = ActivityScreenTimeBinding.inflate(layoutInflater)                               // Load the layout.
        setContentView(binding.root)                                                              // Show the summary and privacy information.
        fitSystemBars(binding.root)                                                               // Keep actions clear of system controls.
        binding.backButton.setOnClickListener { finish() }                                        // Return to the previous screen.
        binding.refreshButton.setOnClickListener { refresh() }                                    // Update the latest session.
        binding.accessButton.setOnClickListener {                                                 // Leave permission changes to the user.
            try {                                                                                 // Ask Android for the system permission page.
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))                      // Return here after choosing Wellness.
            } catch (_: ActivityNotFoundException) {                                              // Alternate Android settings layout.
                binding.statusText.text = getString(R.string.usage_manual, appName)               // Give manual instructions.
            } catch (_: SecurityException) {                                                      // Managed devices may block the page.
                binding.statusText.setText(R.string.usage_blocked)                                // Explain the restriction.
            }                                                                                     // End settings launch.
        }                                                                                         // End access listener.
    }                                                                                             // End onCreate.

    override fun onResume() {                                                                     // Check permission again after returning from Settings.
        super.onResume()                                                                          // Resume normal Android behaviour.
        if (::binding.isInitialized) refresh()                                                    // Skip the read during a login redirect.
    }                                                                                             // End onResume.

    private fun refresh() {                                                                       // Remove old values before reading the latest permissions.
        reading?.cancel()                                                                         // Supersede any previous read.
        binding.days.removeAllViews()                                                             // Avoid duplicate rows.
        binding.summaryTitle.setText(R.string.usage_title)                                        // Reset the heading.
        binding.todayText.isVisible = false                                                       // Hide values if access has been revoked.
        binding.chartLabel.isVisible = false                                                      // Hide the units until a chart is available.
        binding.usageChart.isVisible = false                                                      // Keep old data off screen.
        binding.dailyCard.isVisible = false                                                       // Hide the list until Android returns readings.
        binding.accessButton.isVisible = false                                                    // Wait for the permission result.
        binding.refreshButton.isVisible = false                                                   // Prevent repeated taps while loading.
        if (Build.VERSION.SDK_INT < 28) {                                                         // Android 9 added interactive screen events.
            binding.statusText.setText(R.string.usage_unsupported)                                // Other features remain available.
            return                                                                                // Avoid an unusable permission request.
        }                                                                                         // End compatibility check.
        binding.statusText.setText(R.string.usage_loading)                                        // Confirm the refresh started.
        reading = lifecycleScope.launch {                                                         // Tie this read to the activity.
            try {                                                                                 // Usage access may be missing or restricted.
                val days = withContext(Dispatchers.IO) { UsageReport.read(applicationContext) }   // Read locally.
                if (days == null) {                                                               // No Android permission or service.
                    binding.summaryTitle.setText(R.string.usage_access_title)                     // Explain the benefit of access.
                    binding.statusText.text = getString(R.string.usage_access, appName)           // Identify the app to select.
                    binding.accessButton.isVisible = true                                         // Offer Android settings without opening them automatically.
                } else {                                                                          // Access is available, even if the history is incomplete.
                    showDays(days)                                                                // Render the seven-day report.
                    binding.refreshButton.isVisible = true                                        // Allow a manual update.
                }                                                                                 // End permission handling.
            } catch (e: CancellationException) {                                                  // The activity closed or a new read began.
                throw e                                                                           // Let the lifecycle finish cancellation.
            } catch (_: Exception) {                                                              // Android could not supply the report.
                binding.statusText.setText(R.string.usage_error)                                  // Explain how to recover.
                binding.accessButton.isVisible = true                                             // Allow a settings check.
                binding.refreshButton.isVisible = true                                            // Offer a retry.
            }                                                                                     // End error handling.
        }                                                                                         // End refresh job.
    }                                                                                             // End refresh.

    private fun showDays(days: List<Pair<String, Long?>>) {                                       // UsageReport places today first.
        val measured = days.mapNotNull { it.second }                                              // Keep missing days out of the total.
        binding.summaryTitle.setText(R.string.usage_today)                                        // Label the most recent measurement.
        binding.todayText.text = duration(days.first().second)                                    // Show today's available time.
        binding.todayText.isVisible = true                                                        // Reveal the current day.
        if (measured.isEmpty()) {                                                                 // A new device may have no recorded sessions.
            binding.statusText.setText(R.string.usage_empty)                                      // Suggest how to obtain a first reading.
            return                                                                                // Avoid drawing an empty graph and seven blank rows.
        }                                                                                         // End empty state.
        binding.statusText.text = getString(R.string.usage_weekly, duration(measured.sum()))      // Total measured time.
        val history = days.asReversed()                                                           // The graph runs from oldest to newest.
        val labels = history.map { it.first.substringBefore(',') }                                // Short weekday labels from the report.
        val minutes = history.map { it.second?.div(60_000f) }                                     // Preserve gaps instead of plotting zeros.
        val colour = ContextCompat.getColor(this, R.color.screen)                                 // Match the screen time icon.
        binding.usageChart.show(labels, minutes, colour, "min", line = true)                      // Draw the weekly trend.
        binding.chartLabel.isVisible = true                                                       // Display the chart units.
        binding.usageChart.isVisible = true                                                       // Show the completed graph.
        for ((date, time) in days) {                                                              // Present the daily list with today first.
            val row = ScreenTimeRowBinding.inflate(layoutInflater, binding.days, false)           // One row per date.
            row.dateText.text = date                                                              // Use the local calendar label.
            row.durationText.text = duration(time)                                                // State when a reading is missing.
            binding.days.addView(row.root)                                                        // Attach the row to the list.
        }                                                                                         // End daily rows.
        binding.dailyCard.isVisible = true                                                        // Reveal the text alternative to the graph.
    }                                                                                             // End showDays.

    private fun duration(time: Long?): String {                                                   // Convert milliseconds to a compact reading.
        if (time == null) return getString(R.string.usage_missing)                                // Distinguish a missing day.
        val minutes = time / 60_000                                                               // Keep whole minutes.
        if (minutes == 0L) return getString(R.string.usage_under_minute)                          // Less than a minute.
        if (minutes < 60) return getString(R.string.usage_minutes, minutes)                       // No leading zero hours.
        return getString(R.string.usage_hours, minutes / 60, minutes % 60)                        // Show hours and remaining minutes.
    }                                                                                             // End duration.
}                                                                                                 // End ScreenTimeActivity.
