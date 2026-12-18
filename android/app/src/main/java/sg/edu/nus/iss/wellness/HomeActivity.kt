package sg.edu.nus.iss.wellness                                                                 // Home dashboard.

import android.content.Intent                                                                   // Open the record editor, review or usage settings.
import android.os.Bundle                                                                        // Retain the selected chart across rotation.
import androidx.core.view.isVisible                                                             // Show loading and error states.
import java.io.IOException                                                                      // Distinguish network trouble from an API error.
import androidx.lifecycle.lifecycleScope                                                        // Cancel work when this screen closes.
import java.text.DecimalFormat                                                                  // Keep numbers compact.
import java.text.SimpleDateFormat                                                               // Format dates on Android 7 and later.
import java.util.Calendar                                                                       // Calculate dates in the phone’s time zone.
import java.util.Locale                                                                         // Keep API dates independent of device language.
import kotlinx.coroutines.Dispatchers                                                           // Read system usage events on a worker thread.
import kotlinx.coroutines.Job                                                                   // Prevent an older refresh replacing new data.
import kotlinx.coroutines.async                                                                 // Fetch independent summaries in parallel.
import kotlinx.coroutines.launch                                                                // Update views on the main thread.
import sg.edu.nus.iss.wellness.data.repository.AgentRepository                                  // Read saved recommendations.
import sg.edu.nus.iss.wellness.data.repository.MealRepository                                   // Load this week’s confirmed meals.
import sg.edu.nus.iss.wellness.data.repository.RecordRepository                                 // Load the signed-in user’s records.
import sg.edu.nus.iss.wellness.databinding.ActivityHomeBinding                                  // Dashboard views.
import sg.edu.nus.iss.wellness.databinding.MetricCardBinding                                    // Shared tile layout.

class HomeActivity : BaseActivity() {                                                           // Author ryan. Bring the four measures together.
    private lateinit var binding: ActivityHomeBinding                                           // Bound once in onCreate.
    private lateinit var tiles: List<MetricCardBinding>                                         // Keep the same order as the metric descriptions.
    private var request: Job? = null                                                            // Active refresh.
    private var selected = 0                                                                    // Show sleep first.
    private var labels = emptyList<String>()                                                    // Weekday names from oldest to newest.
    private var week = emptyList<DaySummary>()                                                  // Aggregate only actual observations.
    private var usageAvailable = false                                                          // Missing access opens setup instead of showing zero.
    private val unavailable = mutableSetOf<Metric>()                                            // Keep failed requests distinct from empty logs.
    private val number = DecimalFormat("0.##")                                                  // Omit unnecessary trailing zeros.

    private enum class Metric(                                                                  // Match each card to its chart.
        val title: Int, val icon: Int, val color: Int,                                          // Title, symbol and accent.
        val disc: Int, val unit: Int                                                            // Icon background and measurement unit.
    ) {                                                                                         // Follow the order of the dashboard cards.
        SLEEP(R.string.home_sleep, R.drawable.ic_sleep, R.color.sleep,                          // Sleep card.
            R.drawable.sleep_disc, R.string.home_unit_hours),                                   // Sleep in hours.
        EXERCISE(R.string.home_exercise, R.drawable.ic_exercise, R.color.exercise,              // Exercise.
            R.drawable.exercise_disc, R.string.home_unit_minutes),                              // Duration in minutes.
        FOOD(R.string.home_nutrition, R.drawable.ic_meals, R.color.nutrition,                   // Meals.
            R.drawable.nutrition_disc, R.string.home_unit_energy),                              // Energy in kcal.
        SCREEN(R.string.home_screen, R.drawable.ic_screen, R.color.screen,                      // Screen time.
            R.drawable.screen_disc, R.string.home_unit_minutes)                                 // Device time in minutes.
    }                                                                                           // End tile resources.

    override fun onCreate(savedInstanceState: Bundle?) {                                        // Prepare the dashboard.
        super.onCreate(savedInstanceState)                                                      // Restore session preferences.
        if (!requireLogin()) return                                                             // Only open for a signed-in user.
        selected = savedInstanceState?.getInt("chart") ?: 0                                     // Restore the selected metric.
        binding = ActivityHomeBinding.inflate(layoutInflater)                                   // Inflate the XML layout.
        setContentView(binding.root)                                                            // Display the view hierarchy.
        fitSystemBars(binding.root)                                                             // Set up the bottom tabs and system margins.
        tiles = with(binding) {                                                                 // Use the same order as Metric.
            listOf(sleepCard, exerciseCard, nutritionCard, screenCard)                          // All four cards.
        }                                                                                       // End card selection.
        for ((index, tile) in tiles.withIndex()) {                                              // Set up the four interactive tiles.
            val metric = Metric.entries[index]                                                  // Read the corresponding resources.
            tile.symbol.setBackgroundResource(metric.disc)                                      // Use a tinted disc.
            tile.symbol.setImageResource(metric.icon)                                           // Show the matching symbol.
            tile.symbol.setColorFilter(getColor(metric.color))                                  // Use its category colour.
            tile.label.setText(metric.title)                                                    // Keep labels visible with missing values.
            tile.reading.setText(R.string.home_none)                                            // Avoid showing zero before data arrives.
            tile.root.setOnClickListener {                                                      // Open setup or select a comparison.
                if (metric == Metric.SCREEN && !usageAvailable) {                               // The chart needs usage access.
                    startActivity(Intent(this, ScreenTimeActivity::class.java))                 // Explain the permission first.
                } else if (week.isNotEmpty()) {                                                 // Wait for the first response.
                    selected = index                                                            // Remember the chosen measure.
                    showTrend()                                                                 // Refresh the chart without another server call.
                    val page = binding.pageScroll                                               // Read the scrollable content height.
                    page.smoothScrollTo(0, page.getChildAt(0).height)                           // Reveal the chart.
                }                                                                               // End card action.
            }                                                                                   // End listener.
        }                                                                                       // End tile setup.
        binding.refreshButton.setOnClickListener { refresh() }                                  // Retry an interrupted update.
        binding.checkConnectionButton.setOnClickListener { openConnection() }                   // Test the link directly after a failed refresh.
        binding.logButton.setOnClickListener {                                                  // Jump directly to a new entry.
            startActivity(Intent(this, RecordsActivity::class.java)                             // Open Records.
                .putExtra("newRecord", true))                                                   // Start in the editor.
        }                                                                                       // End shortcut.
        binding.agentButton.setOnClickListener {                                                // Weekly review shortcut.
            startActivity(Intent(this, AgentActivity::class.java))                              // Open the goal selector.
        }                                                                                       // End review shortcut.
        showTip(null)                                                                           // Explain the feature while previous suggestions load.
    }                                                                                           // End setup.

    override fun onSaveInstanceState(outState: Bundle) {                                        // Preserve the chart through theme changes too.
        outState.putInt("chart", selected)                                                      // Store just the selected metric.
        super.onSaveInstanceState(outState)                                                     // Allow Android to save scroll position.
    }                                                                                           // End state saving.

    override fun onResume() {                                                                   // Refresh after returning from changes on another screen.
        super.onResume()                                                                        // Resume the activity.
        if (::binding.isInitialized && !isFinishing) refresh()                                  // Skip an expired session.
    }                                                                                           // End resume.

    private fun refresh() {                                                                     // Fetch independent dashboard sources.
        request?.cancel()                                                                       // Ignore any previous load.
        binding.loading.isVisible = true                                                        // Indicate progress.
        binding.statusText.isVisible = false                                                    // Clear old errors.
        binding.checkConnectionButton.isVisible = false                                         // Wait for the latest result before offering connection help.
        val day = Calendar.getInstance()                                                        // Anchor all dates to one local day.
        val heading = SimpleDateFormat("EEE, d MMMM", Locale.ENGLISH)                           // Readable date.
        binding.dateLabel.text = heading.format(day.time)                                       // Show today.
        val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)                                     // Match the API.
        val short = SimpleDateFormat("EEE", Locale.ENGLISH)                                     // Compact chart labels.
        day.add(Calendar.DATE, -6)                                                              // Start six calendar days before today.
        val days = List(7) { day.time.also { day.add(Calendar.DATE, 1) } }                      // Include today.
        val dates = days.map { iso.format(it) }                                                 // Match records by date.
        request = lifecycleScope.launch {                                                       // Keep the interface responsive.
            val records = async { RecordRepository(client.recordApi).getRecords(auth) }         // Fetch wellness history.
            val meals = async { MealRepository(client.mealApi).getMeals(auth, dates.first()) }  // Fetch the same seven days.
            val tips = async { AgentRepository(client.agentApi).getRecommendations(auth) }      // Do not start an AI review automatically.
            val usage = async(Dispatchers.IO) {                                                 // Device events can take time to scan.
                try {                                                                           // Query Android usage events.
                    UsageReport.read(this@HomeActivity)                                         // Read on this device only.
                } catch (_: RuntimeException) {                                                 // Some devices restrict usage statistics.
                    null                                                                        // No available reading.
                }                                                                               // End usage lookup.
            }                                                                                   // End device query.
            val logs = records.await()                                                          // Retrofit wraps errors in Result.
            val food = meals.await()                                                            // Keep meals independent of records.
            val history = tips.await()                                                          // Use the most recent saved suggestion.
            val screen = usage.await()                                                          // Screen time never leaves the device.
            val failures = listOfNotNull(                                                       // Keep successful sections visible.
                logs.exceptionOrNull(), food.exceptionOrNull(), history.exceptionOrNull()       // Failures.
            )                                                                                   // End error list.
            failures.forEach { errorMessage(it) }                                               // Handle an expired session even on a partial failure.
            if (isFinishing) return@launch                                                      // Stop after returning to login.
            binding.loading.isVisible = false                                                   // Finish the update.
            binding.statusText.isVisible = failures.isNotEmpty()                                // Offer a retry while keeping successful results.
            binding.statusText.setText(R.string.home_incomplete)                                // Do not mistake a failed request for a clean history.
            binding.checkConnectionButton.isVisible = failures.any { it is IOException }        // Offer a shortcut when the PC cannot be reached.
            unavailable.clear()                                                                 // A successful retry restores the affected charts.
            if (logs.isFailure) unavailable.addAll(listOf(Metric.SLEEP, Metric.EXERCISE))       // Both measures share the records request.
            if (food.isFailure) unavailable.add(Metric.FOOD)                                    // Keep other successful metrics available.
            labels = days.map { short.format(it) }                                              // Apply the same dates to every metric.
            usageAvailable = screen != null                                                     // Distinguish access from an empty day.
            val usageMillis = screen.orEmpty().asReversed().map { it.second }                   // Put device milliseconds in calendar order.
            week = DaySummary.week(                                                             // Combine the three datasets by date.
                dates, logs.getOrNull().orEmpty(), food.getOrNull().orEmpty(), usageMillis      // Oldest first.
            )                                                                                   // End daily summaries.
            showToday(logs.isFailure, food.isFailure)                                           // Display values, sources and goal progress.
            showTip(history.getOrNull()?.firstOrNull()?.summary)                                // Use saved advice only.
            showTrend()                                                                         // Render the chosen seven-day series.
        }                                                                                       // End refresh.
    }                                                                                           // End request.

    private fun showTip(summary: String?) {                                                     // Show a compact weekly suggestion.
        val title = if (summary == null) R.string.home_welcome else R.string.home_tip           // Card title.
        binding.tipTitle.setText(title)                                                         // Indicate whether a tip is saved.
        binding.tipText.text = summary?.substringAfterLast("\n\n")                              // Use the suggestion only.
            ?: getString(R.string.home_intro)                                                   // Explain how to start a review.
    }                                                                                           // End suggestion.

    private fun showToday(logError: Boolean, mealError: Boolean) {                              // Format the most recent day.
        val goals = DailyGoals.read(this)                                                       // Match the defaults used by the agent.
        val today = week.last()                                                                 // The final date is today.
        val sleep = getString(R.string.home_hour, number.format(goals.sleepHours))              // Express target hours.
        val exercise = getString(R.string.home_min, goals.exerciseMinutes)                      // Express target minutes.
        val failed = getString(R.string.home_unavailable)                                       // The server did not supply these readings.
        val unlogged = getString(R.string.home_none_logged)                                     // A successful request found no entry today.
        val missing = getString(R.string.home_none)                                             // Display a dash for an unknown reading.
        with(binding.sleepCard) {                                                               // Daily sleep.
            reading.text = today.sleep?.let {                                                   // Use the longest sleep entry for today.
                getString(R.string.home_hour, number.format(it))                                // Display fractional hours.
            } ?: missing                                                                        // No sleep entry.
            detail.text = when {                                                                // Distinguish missing sleep from a recorded zero.
                logError -> failed                                                              // Could not fetch records.
                today.sleep == null -> unlogged                                                 // Exercise may still have been logged.
                else -> getString(R.string.home_goal, sleep)                                    // Show the sleep target for recorded days.
            }                                                                                   // End sleep details.
            progress(this, Metric.SLEEP, today.sleep, goals.sleepHours)                         // Fill to the daily goal.
        }                                                                                       // End sleep.
        with(binding.exerciseCard) {                                                            // Daily activity.
            reading.text = today.exercise?.let {                                                // Sum today’s activities.
                getString(R.string.home_min, it.toInt())                                        // Display whole minutes.
            } ?: missing                                                                        // No activity entry.
            detail.text = when {                                                                // Keep rest days visible as zero minutes.
                logError -> failed                                                              // Could not fetch records.
                today.exercise == null -> unlogged                                              // Sleep alone supplies no exercise reading.
                else -> getString(R.string.home_goal, exercise)                                 // Show the exercise target for recorded days.
            }                                                                                   // End exercise details.
            progress(this, Metric.EXERCISE, today.exercise, goals.exerciseMinutes.toDouble())   // Cap at 100 percent.
        }                                                                                       // End exercise.
        with(binding.nutritionCard) {                                                           // Confirmed intake.
            reading.text = today.calories?.let {                                                // Sum saved meals only.
                val unit = getString(R.string.home_unit_energy)                                 // Use the chart unit.
                getString(R.string.home_kcal, it.toInt(), unit)                                 // Display total energy.
            } ?: missing                                                                        // No meals for today.
            val source = if (today.calories == null) R.string.home_none_logged                  // Empty log.
                else R.string.home_meals                                                        // From saved meals.
            detail.text = if (mealError) failed else getString(source)                          // Separate a missing meal from a failed request.
        }                                                                                       // End meals.
        with(binding.screenCard) {                                                              // Screen time on this device.
            val empty = if (usageAvailable) R.string.home_none else R.string.home_no_access     // Invite setup when needed.
            reading.text = today.screen?.toInt()?.let {                                         // Convert minutes for the card.
                getString(R.string.home_screen_total, it / 60, it % 60)                         // Hours and minutes.
            } ?: getString(empty)                                                               // No usage data.
            val label = if (usageAvailable) R.string.home_device else R.string.home_permission  // Source.
            detail.setText(label)                                                               // Explain what the reading covers.
        }                                                                                       // End screen time.
    }                                                                                           // End daily values.

    private fun progress(                                                                       // Update a progress bar for sleep or exercise.
        tile: MetricCardBinding, metric: Metric, value: Float?, target: Double                  // Value and goal.
    ) {                                                                                         // Use matching colours for the bar and track.
        tile.progress.setIndicatorColor(getColor(metric.color))                                 // Match the symbol.
        val track = if (metric == Metric.SLEEP) R.color.sleep_soft else R.color.exercise_soft   // Track.
        tile.progress.trackColor = getColor(track)                                              // Set the lighter background.
        tile.progress.isVisible = value != null                                                 // An empty bar means a measured zero, so hide it for gaps.
        if (value == null) return                                                               // Leave a missing value out of the goal calculation.
        tile.progress.progress = (value * 100 / target).toInt().coerceIn(0, 100)                // Limit the bar, keep the actual value.
    }                                                                                           // End progress.

    private fun showTrend() {                                                                   // Update the active tile and seven-day plot.
        val metric = Metric.entries[selected]                                                   // Look up the selected category.
        val color = getColor(metric.color)                                                      // Match the card and graph.
        for ((i, tile) in tiles.withIndex()) {                                                  // Mark the selection by outline and accessibility state.
            tile.root.isSelected = selected == i                                                // Announce selection to accessibility services.
            tile.root.strokeColor = if (i == selected) color else getColor(R.color.line)        // Outline the active card.
            val parts = listOf(tile.label.text, tile.reading.text, tile.detail.text)            // Card content.
            tile.root.contentDescription = parts.joinToString(", ")                             // Read it as one element.
        }                                                                                       // End selection.
        val values = week.map { day ->                                                          // Choose one series.
            when (metric) {                                                                     // Match the selected tile.
                Metric.SLEEP -> day.sleep                                                       // Daily maximum.
                Metric.EXERCISE -> day.exercise                                                 // Daily sum.
                Metric.FOOD -> day.calories                                                     // Daily kcal.
                Metric.SCREEN -> day.screen                                                     // Local phone minutes.
            }                                                                                   // End reading selection.
        }                                                                                       // End series.
        val unit = getString(metric.unit)                                                       // Show the measurement unit.
        val known = values.filterNotNull()                                                      // Exclude days without readings.
        val average = if (known.isEmpty()) null else number.format(known.average())             // Preserve measured zeros.
        binding.plotTitle.text = getString(R.string.home_plot, getString(metric.title), unit)   // Chart title.
        binding.average.setTextColor(color)                                                     // Highlight the summary.
        val failed = metric in unavailable                                                      // Missing history cannot be summarised as an empty week.
        binding.average.text = when {                                                           // Show the selected metric's own result.
            failed -> getString(R.string.home_unavailable)                                      // Do not imply that the user has no records.
            average == null -> getString(R.string.home_missing)                                 // No recorded days.
            else -> getString(R.string.home_average, average)                                   // Average days with readings, including real zeroes.
        }                                                                                       // End trend summary.
        binding.plotDetail.text = when {                                                        // Give the user a next step when there is no chart
            failed -> getString(R.string.home_retry_chart)                                      // Retry a failed request
            known.isNotEmpty() -> getString(R.string.home_trend, known.size)                    // Count the days with readings
            metric == Metric.FOOD -> getString(R.string.home_start_food)                        // Meals can be entered without a photo
            metric == Metric.SCREEN -> getString(R.string.home_start_screen)                    // Usage access is optional
            else -> getString(R.string.home_start_log)                                          // Sleep and exercise share one entry screen
        }                                                                                       // End chart instructions
        binding.chart.isVisible = !failed && known.isNotEmpty()                                 // Hide an empty grid, but keep real zeros
        binding.chart.show(labels, values, color, unit, metric == Metric.SCREEN)                // Connect consecutive screen time points only.
    }                                                                                           // End trend.
}                                                                                               // End dashboard.
