package sg.edu.nus.iss.wellness                                                                  // Author: ryan. Review one week with single-use consent.

import android.os.Bundle                                                                         // Retain the last result when the screen rotates.
import androidx.core.view.isVisible                                                              // Show relevant targets and feedback only.
import androidx.core.widget.doAfterTextChanged                                                   // Clear individual form errors after an edit.
import androidx.lifecycle.lifecycleScope                                                         // Stop work when the activity closes.
import kotlinx.coroutines.CancellationException                                                  // Preserve coroutine cancellation.
import kotlinx.coroutines.Job                                                                    // Cancel stale history reads before a refresh.
import kotlinx.coroutines.launch                                                                 // Keep network requests off the UI thread.
import sg.edu.nus.iss.wellness.data.model.AgentRequest                                           // Goal, daily targets and consent.
import sg.edu.nus.iss.wellness.data.network.ApiException                                         // Handle expired sessions through BaseActivity.
import sg.edu.nus.iss.wellness.data.repository.AgentRepository                                   // Access the authenticated agent service.
import sg.edu.nus.iss.wellness.databinding.ActivityAgentBinding                                  // Access the review form.
import sg.edu.nus.iss.wellness.databinding.AgentHistoryRowBinding                                // Inflate individual saved suggestions.

class AgentActivity : BaseActivity() {                                                           // Review the signed-in user's own wellness records.
    private lateinit var binding: ActivityAgentBinding                                           // Attach the form after checking login.
    private val repository by lazy { AgentRepository(client.agentApi) }                          // Use the chosen server.
    private var historyJob: Job? = null                                                          // Only the latest read should update the history.

    override fun onCreate(savedInstanceState: Bundle?) {                                         // Prepare the weekly review.
        super.onCreate(savedInstanceState)                                                       // Initialise shared login state.
        if (!requireLogin()) return                                                              // Protect private records.
        binding = ActivityAgentBinding.inflate(layoutInflater)                                   // Load activity_agent.xml.
        setContentView(binding.root)                                                             // Display the form.
        fitSystemBars(binding.root)                                                              // Respect system bars and keyboard.
        binding.backButton.setOnClickListener { finish() }                                       // Return to the requesting screen.
        val goals = DailyGoals.read(this)                                                        // Start with the user's saved daily goals.
        binding.sleepTarget.setText(goals.sleepHours.forInput())                                 // Preserve fractional hours.
        binding.exerciseTarget.setText(goals.exerciseMinutes.forInput())                         // Display whole minutes.
        binding.sleepTarget.doAfterTextChanged { binding.sleepRow.error = null }                 // Clear the corrected error.
        binding.exerciseTarget.doAfterTextChanged { binding.exerciseRow.error = null }           // Recheck on submit.
        binding.goalGroup.setOnCheckedChangeListener { _, id ->                                  // Show just the requested metrics.
            binding.sleepRow.isVisible = id != R.id.exerciseGoal                                 // Include sleep for the combined review.
            binding.exerciseRow.isVisible = id != R.id.sleepGoal                                 // Include exercise for the combined review.
        }                                                                                        // End target selection.
        binding.goalGroup.check(savedInstanceState?.getInt("goal") ?: R.id.sleepGoal)            // Restore the topic.
        binding.analyseButton.setOnClickListener { analyse() }                                   // Start one review on request.
        binding.retryHistory.setOnClickListener { loadHistory() }                                // Read only, without running another review.
        binding.detailsButton.setOnClickListener { expandTools(!binding.toolNames.isVisible) }   // Toggle trace.
        savedInstanceState?.let { state ->                                                       // Recreate the last result without resending a request.
            val status = state.getString("status").orEmpty()                                     // Includes interrupted operation feedback.
            val tools = state.getStringArrayList("tools").orEmpty()                              // Restore original model actions.
            val summary = state.getString("summary").orEmpty()                                   // Read the last preview.
            if (status.isNotBlank()) showResult(status, summary, tools)                          // Restore the tool trace.
            expandTools(state.getBoolean("expanded"))                                            // Restore the optional detail view.
        }                                                                                        // End state restoration.
        loadHistory()                                                                            // Retrieve recent suggestions for this account.
    }                                                                                            // End setup.

    override fun onSaveInstanceState(outState: Bundle) {                                         // Save results but never grant permission again.
        if (::binding.isInitialized) {                                                           // Login could have redirected before inflation.
            val status = if (binding.agentProgress.isVisible) getString(R.string.agent_check)    // Check history first.
                else binding.statusText.text.toString()                                          // Keep the previous outcome.
            outState.putString("status", status)                                                 // Restore current feedback.
            outState.putString("summary", binding.summaryText.text.toString())                   // Restore analysis.
            val names = binding.toolNames.text.lines().filter { it.isNotBlank() }                // One tool per line.
            outState.putStringArrayList("tools", ArrayList(names))                               // Rebuild friendly steps after rotation.
            outState.putBoolean("expanded", binding.toolNames.isVisible)                         // Restore detail preference.
            outState.putInt("goal", binding.goalGroup.checkedRadioButtonId)                      // Restore the selected topic.
        }                                                                                        // End review state.
        super.onSaveInstanceState(outState)                                                      // Android retains edits to the two targets.
    }                                                                                            // End saved state.

    private fun analyse() {                                                                      // Validate the current form before reading any records.
        val goal = when (binding.goalGroup.checkedRadioButtonId) {                               // Match the backend goal values.
            R.id.exerciseGoal -> "exercise"                                                      // Check movement alone.
            R.id.balanceGoal -> "balance"                                                        // Check both histories.
            else -> "sleep"                                                                      // Review sleep alone.
        }                                                                                        // End goal mapping.
        val hours = if (goal == "exercise") 8.0                                                  // The API still needs a valid unused target.
            else binding.sleepTarget.text.toString().asHours()                                   // Accept either decimal mark.
        val minutes = if (goal == "sleep") 30                                                    // Exercise is unused for this goal.
            else binding.exerciseTarget.text.toString().toIntOrNull()                            // Read the exercise target.
        if (hours == null || hours !in 1.0..24.0) {                                              // Match the service's sleep range.
            binding.sleepRow.error = getString(R.string.agent_sleep_error)                       // Explain the valid interval.
            binding.sleepTarget.requestFocus()                                                   // Return to the invalid field.
            return                                                                               // Do not consume consent on a validation error.
        }                                                                                        // End sleep check.
        if (minutes == null || minutes !in 1..1440) {                                            // Reject durations longer than one day.
            binding.exerciseRow.error = getString(R.string.agent_exercise_error)                 // Explain the limit.
            binding.exerciseTarget.requestFocus()                                                // Highlight the input to correct.
            return                                                                               // Wait for valid minutes.
        }                                                                                        // End exercise check.
        val task = AgentRequest(goal, hours, minutes, binding.allowSave.isChecked)               // Capture explicit consent.
        binding.allowSave.isChecked = false                                                      // Require fresh permission for every new request.
        hideKeyboard()                                                                           // Reveal result.
        setBusy(true)                                                                            // Prevent a duplicate review.
        showResult(getString(R.string.agent_running))                                            // Remove any stale summary.
        lifecycleScope.launch {                                                                  // Call the authenticated repository.
            try {                                                                                // The server controls which tools can run.
                val result = repository.analyse(auth, task).getOrThrow()                         // Ask for one review.
                val status = if (result.saved) R.string.agent_saved else R.string.agent_unsaved  // Actual save result.
                showResult(getString(status), result.summary, result.steps)                      // Show evidence and suggestion.
                if (result.saved) loadHistory()                                                  // Include the newly confirmed save.
            } catch (e: CancellationException) { throw e }                                       // Stop when the activity closes.
            catch (e: Exception) {                                                               // A connection can fail after a save reaches the server.
                val fallback = if (task.allowSave) R.string.agent_check                          // A save may have succeeded.
                    else R.string.agent_failure                                                  // No write was permitted.
                showResult(if (e is ApiException) errorMessage(e) else getString(fallback))      // Handle expired login.
                if (task.allowSave && !isFinishing) loadHistory()                                // Check for any completed write.
            } finally { setBusy(false) }                                                         // Restore the form even when analysis fails.
            binding.agentScroll.post {                                                           // Scroll after the result has a measured height.
                binding.agentScroll.smoothScrollTo(0, binding.resultPanel.top)                   // Bring the answer into view.
            }                                                                                    // End result positioning.
        }                                                                                        // End analysis request.
    }                                                                                            // End submission.

    private fun setBusy(busy: Boolean) {                                                         // Keep the displayed targets consistent with the request.
        with(binding) {                                                                          // Group the controls that should be locked together.
            agentProgress.isVisible = busy                                                       // Show a moving progress bar while the agent works.
            val controls = listOf(                                                               // Disable the form while reviewing.
                sleepGoal, exerciseGoal, balanceGoal,                                            // Review type.
                sleepTarget, exerciseTarget, allowSave, analyseButton                            // Targets, consent and action.
            )                                                                                    // End list.
            controls.forEach { it.isEnabled = !busy }                                            // Keep Back available throughout.
            analyseButton.setText(if (busy) R.string.agent_running else R.string.agent_run)      // Visible even above result.
        }                                                                                        // End form controls.
    }                                                                                            // End busy state.

    private fun showResult(                                                                      // Show the current result or a progress message.
        status: String,                                                                          // Short summary of the outcome.
        summary: String = "",                                                                    // Explanation and suggestion if available.
        tools: List<String> = emptyList()                                                        // Tool trace for this run.
    ) {                                                                                          // Bind the result panel.
        binding.resultPanel.isVisible = true                                                     // Reveal the highlighted review.
        binding.statusText.text = status                                                         // Report progress, completion or failure.
        binding.summaryText.text = summary                                                       // Include evidence and the recommendation.
        binding.summaryText.isVisible = summary.isNotBlank()                                     // Hide on pending or failed requests.
        binding.stepsTitle.isVisible = tools.isNotEmpty()                                        // Show steps only for a completed review.
        binding.stepsText.isVisible = tools.isNotEmpty()                                         // Avoid empty rows.
        binding.stepsText.text = tools.mapIndexed { i, step ->                                   // Use the server's actual execution order.
            getString(R.string.agent_step, i + 1, describe(step))                                // Present a numbered explanation.
        }.joinToString("\n")                                                                     // One action per line.
        binding.toolNames.text = tools.joinToString("\n")                                        // Retain exact names for optional inspection.
        binding.detailsButton.isVisible = tools.isNotEmpty()                                     // Do not offer empty details.
        expandTools(false)                                                                       // Start with the plain-language explanation.
    }                                                                                            // End result display.

    private fun describe(step: String): String {                                                 // Translate the backend's tool names for everyday use.
        val detail = step.substringAfter(" · ", "")                                              // Day counts and previous suggestion status.
        return when (step.substringBefore(" · ")) {                                              // Preserve tool order without exposing jargon.
            "GetSleepHistory" -> getString(R.string.agent_checked_sleep, detail)                 // Actual logged sleep days.
            "GetExerciseHistory" -> getString(R.string.agent_checked_exercise, detail)           // Logged movement days.
            "GetPreviousSuggestion" -> {                                                         // Explain the previous-suggestion lookup.
                val label = if (detail == "found") R.string.agent_checked_previous               // Found a tip.
                    else R.string.agent_no_previous                                              // No matching tip.
                getString(label)                                                                 // Use the relevant result text.
            }                                                                                    // End lookup.
            "SaveRecommendation" -> getString(R.string.agent_did_save)                           // The server saved the suggestion.
            "Finish" -> getString(R.string.agent_finished)                                       // No write was made.
            else -> getString(R.string.agent_other)                                              // Keep an unfamiliar name in the expanded trace.
        }                                                                                        // End translation.
    }                                                                                            // End tool explanation.

    private fun expandTools(expanded: Boolean) {                                                 // Show the original trace on demand.
        binding.toolNames.isVisible = expanded                                                   // Display technical names only when requested.
        val action = if (expanded) R.string.agent_hide else R.string.agent_show                  // Next toggle action.
        binding.detailsButton.setText(action)                                                    // Update the button label.
    }                                                                                            // End details toggle.

    private fun loadHistory() {                                                                  // Load suggestions for the signed-in account.
        historyJob?.cancel()                                                                     // Avoid overwriting fresh data with a stale response.
        binding.retryHistory.isVisible = false                                                   // Debounce retry while loading.
        binding.historyText.isVisible = true                                                     // Convey progress even on a slow network.
        binding.historyText.setText(R.string.agent_loading)                                      // Use a separate archive status.
        historyJob = lifecycleScope.launch {                                                     // Save the active read for cancellation.
            try {                                                                                // Read only the current user's records.
                val rows = repository.getRecommendations(auth).getOrThrow()                      // Newest first.
                binding.historyRows.removeAllViews()                                             // Replace previous cards after a successful response.
                binding.historyText.isVisible = rows.isEmpty()                                   // Show empty guidance when relevant.
                binding.historyText.setText(R.string.agent_empty)                                // Explain how saved suggestions appear.
                rows.take(5).forEach { item ->                                                   // Keep the latest five to limit page length.
                    val label = when (item.goal) {                                               // Describe each saved review topic.
                        "sleep" -> R.string.agent_sleep                                          // Sleep review.
                        "exercise" -> R.string.agent_exercise                                    // Activity review.
                        else -> R.string.agent_balance                                           // Combined review.
                    }                                                                            // End history label mapping.
                    val time = localChatTime(item.createdAt, showDate = true)                    // Display the phone's date and time.
                    val parent = binding.historyRows                                             // Add the suggestion to the history panel.
                    val row = AgentHistoryRowBinding.inflate(layoutInflater, parent, true)       // Attach the row.
                    val goal = getString(label)                                                  // Use the goal name.
                    row.historyLabel.text = getString(R.string.agent_history_entry, goal, time)  // Date and goal.
                    row.historySummary.text = item.summary                                       // Keep original evidence and suggestion.
                }                                                                                // End recent history cards.
            } catch (e: CancellationException) { throw e }                                       // Drop stale reads.
            catch (e: Exception) {                                                               // Keep the latest result visible even if history fails.
                binding.historyText.text = if (e is ApiException) errorMessage(e)                // Handle expired JWT.
                    else getString(R.string.agent_unavailable)                                   // Offer recovery for network failure.
                binding.retryHistory.isVisible = true                                            // Reload without writing anything.
            }                                                                                    // End error handling.
        }                                                                                        // End history request.
    }                                                                                            // End history display.
}                                                                                                // End weekly review screen.
