package sg.edu.nus.iss.wellness                                                                          // Author: ryan

import android.app.DatePickerDialog                                                                      // Android calendar
import android.content.DialogInterface                                                                   // Positive confirmation button
import android.os.Bundle                                                                                 // Form state
import android.view.View                                                                                 // Row recycling
import android.view.ViewGroup                                                                            // List parent
import android.widget.ArrayAdapter                                                                       // Reuse views as records scroll
import androidx.activity.OnBackPressedCallback                                                           // Back handler while editing
import androidx.activity.addCallback                                                                     // Close the editor on Back
import androidx.core.content.ContextCompat                                                               // Theme colours
import androidx.core.view.isVisible                                                                      // Switch panels
import androidx.core.widget.doAfterTextChanged                                                           // Dismiss corrected field errors
import androidx.lifecycle.lifecycleScope                                                                 // Cancel requests on destruction
import com.google.android.material.dialog.MaterialAlertDialogBuilder                                     // Confirm deletion
import java.io.IOException                                                                               // A dropped connection can hide a successful save
import java.text.SimpleDateFormat                                                                        // API and display dates
import java.util.Calendar                                                                                // Selected local day
import java.util.Locale                                                                                  // Fixed server format
import kotlinx.coroutines.CancellationException                                                          // Keep cancellation separate from failures
import kotlinx.coroutines.launch                                                                         // Run repository requests
import sg.edu.nus.iss.wellness.data.model.RecordRequest                                                  // Create or update payload
import sg.edu.nus.iss.wellness.data.model.WellnessRecord                                                 // Saved record
import sg.edu.nus.iss.wellness.data.repository.RecordRepository                                          // Authenticated record access
import sg.edu.nus.iss.wellness.databinding.ActivityRecordsBinding                                        // Page views
import sg.edu.nus.iss.wellness.databinding.RecordsRowBinding                                             // Card views

class RecordsActivity : BaseActivity() {                                                                 // Browse and edit wellness records
    private lateinit var binding: ActivityRecordsBinding                                                 // Shared screen binding
    private val repository by lazy { RecordRepository(client.recordApi) }                                // Reuse the configured server
    private val date = Calendar.getInstance()                                                            // Date chosen in the form
    private val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)                                          // Server expects ISO dates
    private val day = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault())                           // Human-readable date
    private var selectedId: Int? = null                                                                  // Null creates a new record
    private lateinit var editorBack: OnBackPressedCallback                                               // Back returns to the list
    private var originalDate = ""                                                                        // Identify the saved record even after changing its date
    private var originalFields = arrayListOf<String>()                                                   // Detect unsaved edits, even after rotation.
    private var busy = false                                                                             // Prevent repeated saves

    override fun onCreate(savedInstanceState: Bundle?) {                                                 // Build the history and editor
        super.onCreate(savedInstanceState)                                                               // Set up session storage
        if (!requireLogin()) return                                                                      // Redirect without a token
        binding = ActivityRecordsBinding.inflate(layoutInflater)                                         // Inflate the two panels
        setContentView(binding.root)                                                                     // Attach the layout
        fitSystemBars(binding.root)                                                                      // Apply navigation and insets
        with(binding) {                                                                                  // Connect the form actions
            newButton.setOnClickListener { edit(null) }                                                  // Start a fresh draft
            refreshButton.setOnClickListener { reload() }                                                // Retry or fetch recent changes
            dateText.setOnClickListener { chooseDate() }                                                 // Use the calendar only
            listOf(sleepText, activityText, minutesText).forEach { field ->                              // Errors can depend on two inputs.
                field.doAfterTextChanged {                                                               // Recheck all three on the next save.
                    sleepBox.error = null                                                                // Remove a corrected sleep error.
                    activityBox.error = null                                                             // An activity may no longer be required.
                    minutesBox.error = null                                                              // A duration may no longer be required.
                    editorStatus.isVisible = false                                                       // Remove the empty-form message.
                }                                                                                        // End feedback reset.
            }                                                                                            // End field listeners.
            saveButton.setOnClickListener { save() }                                                     // Validate before writing
            cancelButton.setOnClickListener { cancelEdit() }                                             // Return without saving
            deleteButton.setOnClickListener { confirmDelete() }                                          // Confirm before deleting
        }                                                                                                // End form actions
        editorBack = onBackPressedDispatcher.addCallback(this, enabled = false) {                        // In the editor.
            cancelEdit()                                                                                 // Back returns to history.
        }                                                                                                // End Back handler.
        if (savedInstanceState?.getBoolean("editing") == true) {                                         // Restore a draft after rotation
            if (savedInstanceState.containsKey("selectedId")) {                                          // Restore an edit in progress.
                selectedId = savedInstanceState.getInt("selectedId")                                     // Keep the original ID.
            }                                                                                            // End ID restoration.
            originalFields = savedInstanceState.getStringArrayList("originalFields") ?: arrayListOf()    // Prior inputs.
            originalDate = savedInstanceState.getString("originalDate").orEmpty()                        // Keep the date used for confirmation
            date.timeInMillis = savedInstanceState.getLong("date")                                       // Keep the chosen day
            showEditor(true)                                                                             // Android restores text using field IDs
        } else if (savedInstanceState == null && intent.getBooleanExtra("newRecord", false)) {           // Shortcut from Home
            edit(null)                                                                                   // Skip history for a quick entry
        } else {                                                                                         // Default to the latest entries
            reload()                                                                                     // Fetch history
        }                                                                                                // End startup choice
    }                                                                                                    // End activity setup

    override fun onSaveInstanceState(outState: Bundle) {                                                 // Keep draft identity across rotation
        outState.putBoolean("editing", binding.editorScroll.isVisible)                                   // Preserve the panel
        selectedId?.let { outState.putInt("selectedId", it) }                                            // Update the same row
        outState.putStringArrayList("originalFields", originalFields)                                    // Keep the initial draft for comparisons.
        outState.putString("originalDate", originalDate)                                                 // Keep the saved day
        outState.putLong("date", date.timeInMillis)                                                      // Preserve the calendar
        super.onSaveInstanceState(outState)                                                              // Save editable text
    }                                                                                                    // End state capture

    private fun edit(item: WellnessRecord?) = with(binding) {                                            // Populate the selected record or a blank form
        if (busy) return@with                                                                            // Avoid edits during a write
        selectedId = item?.id                                                                            // Use the server identifier
        date.time = item?.let { iso.parse(it.date) } ?: Calendar.getInstance().time                      // Default to today
        originalDate = day.format(date.time)                                                             // Preserve the original day for deletion
        sleepText.setText(item?.sleepHours?.forInput().orEmpty())                                        // Retain fractional hours
        activityText.setText(item?.activity.orEmpty())                                                   // Restore the activity
        minutesText.setText(item?.exerciseMinutes?.forInput().orEmpty())                                 // Only display a logged duration.
        notesText.setText(item?.notes.orEmpty())                                                         // Keep optional notes
        originalFields = currentFields()                                                                 // Remember the untouched values before any edits.
        showEditor(true)                                                                                 // Show only the form
        editorScroll.scrollTo(0, 0)                                                                      // Start at the heading
    }                                                                                                    // End form population

    private fun showEditor(show: Boolean): Unit = with(binding) {                                        // Switch between history and the form
        editorBack.isEnabled = show                                                                      // Restore normal Back in history
        historyPanel.isVisible = !show                                                                   // Hide the list while entering data
        editorActions.isVisible = show                                                                   // Keep Save and Cancel accessible while typing.
        editorScroll.isVisible = show                                                                    // Give the form the available space
        editorStatus.isVisible = false                                                                   // Clear previous server feedback
        val adding = selectedId == null                                                                  // Check which action the user chose.
        editorTitle.setText(if (adding) R.string.records_add else R.string.records_editing)              // Explain mode
        guidance.setText(if (adding) R.string.records_totals else R.string.records_correct)              // Explain what this action changes
        saveButton.setText(if (adding) R.string.records_save else R.string.records_update)               // Match submit action
        deleteButton.isVisible = selectedId != null                                                      // Only existing items can be removed
        dateText.setText(day.format(date.time))                                                          // Show the selected date
        if (!show) hideKeyboard()                                                                        // Restore list space
    }                                                                                                    // End panel switch

    private fun currentFields() = with(binding) {                                                        // Compare text before parsing to protect unfinished edits.
        arrayListOf(                                                                                     // Take a snapshot of the five editable values.
            iso.format(date.time), sleepText.text.toString(), activityText.text.toString(),              // Day, sleep and activity.
            minutesText.text.toString(), notesText.text.toString()                                       // Duration and optional notes.
        )                                                                                                // End snapshot.
    }                                                                                                    // End draft lookup.

    override fun leaveScreen(proceed: () -> Unit) {                                                      // Handle Back, Cancel and bottom tabs consistently.
        if (!binding.editorScroll.isVisible) proceed()                                                   // Allow switching from history while it loads.
        else if (!busy) {                                                                                // Finish a pending write before leaving the form.
            if (currentFields() == originalFields) proceed()                                             // Close an untouched form immediately.
            else confirmDiscard(proceed)                                                                 // Let the user keep editing.
        }                                                                                                // End draft check.
    }                                                                                                    // End navigation guard.

    private fun cancelEdit() = leaveScreen {                                                             // Leave the editor when it is safe.
        showEditor(false)                                                                                // Restore history.
        if (binding.recordsList.adapter == null) reload()                                                // Load history after a shortcut or rotation.
    }                                                                                                    // End cancellation.

    private fun chooseDate() {                                                                           // Open at the current selection
        val picker = DatePickerDialog(this, { _, year, month, dayOfMonth ->                              // Receive the chosen calendar day
            date.set(year, month, dayOfMonth)                                                            // Keep the value used for saving
            binding.dateText.setText(day.format(date.time))                                              // Refresh the visible field
        }, date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH))           // Initial position
        picker.datePicker.maxDate = System.currentTimeMillis()                                           // Disallow future entries
        picker.show()                                                                                    // Display the picker
    }                                                                                                    // End date selection

    private fun save() = with(binding) {                                                                 // Check all fields before sending
        val sleepInput = sleepText.text.toString().trim()                                                // Blank sleep means no sleep entry.
        val name = activityText.text.toString().trim()                                                   // An activity needs a duration.
        val duration = minutesText.text.toString().trim()                                                // Blank minutes differ from a logged zero.
        if (sleepInput.isEmpty() && name.isEmpty() && duration.isEmpty()) {                              // Notes alone are insufficient.
            editorStatus.setTextColor(ContextCompat.getColor(this@RecordsActivity, R.color.danger))      // Error.
            editorStatus.setText(R.string.records_missing)                                               // Either sleep or exercise will do.
            editorStatus.isVisible = true                                                                // Keep the draft for correction.
            return@with                                                                                  // Never submit an empty record.
        }                                                                                                // End empty check.
        val sleep = sleepInput.asHours()                                                                 // Accept a decimal point or comma.
        val minutes = duration.toIntOrNull()                                                             // Only whole minutes are valid.
        if (sleepInput.isNotEmpty() && (sleep == null || sleep !in 0.0..24.0)) {                         // Check supplied sleep.
            sleepBox.error = getString(R.string.records_invalid_sleep)                                   // Show the valid range.
        }                                                                                                // End sleep check.
        val hasExercise = name.isNotEmpty() || duration.isNotEmpty()                                     // Check both exercise fields together.
        if (hasExercise && (minutes == null || minutes !in 0..1440)) {                                   // Require a valid duration.
            minutesBox.error = getString(R.string.records_invalid_minutes)                               // Complete or fix this activity.
        }                                                                                                // End duration check.
        if (minutes != null && minutes in 1..1440 && name.isEmpty()) {                                   // Name any positive exercise.
            activityBox.error = getString(R.string.records_invalid_activity)                             // Explain the missing name.
        }                                                                                                // End name check.
        val fields = listOf(sleepBox, activityBox, minutesBox)                                           // Check in screen order.
        val invalid = fields.firstOrNull { it.error != null }                                            // Find the first issue.
        if (invalid != null) {                                                                           // Keep the draft in place.
            invalid.editText?.requestFocus()                                                             // Guide the user to the correction.
            return@with                                                                                  // Do not submit invalid values.
        }                                                                                                // End validation.
        val activity = if (minutes == null) null else name.ifEmpty { getString(R.string.records_rest) }  // Zero is rest.
        val request = RecordRequest(                                                                     // Allow a sleep entry, an activity or both.
            iso.format(date.time), sleep, activity, minutes, notesText.text.toString()                   // Preserve missing readings.
        )                                                                                                // End request body.
        val id = selectedId                                                                              // Keep the target fixed
        work(R.string.records_save_progress) {                                                           // Save once
            if (id == null) repository.createRecord(auth, request).getOrThrow()                          // Add a new record
            else repository.updateRecord(auth, id, request).getOrThrow()                                 // Update the selected row
            toast(getString(R.string.records_saved))                                                     // Acknowledge the committed change
            showEditor(false)                                                                            // Return to history before reloading
            refresh()                                                                                    // Read back server data
        }                                                                                                // End save request
    }                                                                                                    // End save

    private fun confirmDelete() {                                                                        // Require a second action for deletion
        val id = selectedId ?: return                                                                    // Only a saved entry has an ID
        val (_, hours, name, duration, notes) = originalFields                                           // Confirm the saved values even after an unsaved edit
        val details = mutableListOf<String>()                                                            // Show only fields belonging to this record
        if (hours.isNotBlank()) details.add(getString(R.string.records_sleep_value, hours))              // Show a real zero, too
        duration.toIntOrNull()?.let { minutes ->                                                         // A blank duration means there is no exercise entry
            details.add(getString(R.string.records_exercise_value, name, minutes))                       // Identify this activity among others that day
        }                                                                                                // End exercise details
        if (notes.isNotBlank()) details.add(notes)                                                       // Distinguish similar entries by their saved notes
        val summary = details.joinToString("\n")                                                         // Put each reading on its own line
        val dialog = MaterialAlertDialogBuilder(this)                                                    // Match the current theme
            .setTitle(R.string.records_delete_title)                                                     // State the action
            .setMessage(getString(R.string.records_delete_warning, originalDate, summary))               // Identify the exact saved entry
            .setNegativeButton(R.string.records_cancel, null)                                            // Preserve the record
            .setPositiveButton(R.string.records_delete) { _, _ ->                                        // Delete only if confirmed
                work(R.string.records_delete_progress) {                                                 // Block duplicate deletion
                    repository.deleteRecord(auth, id).getOrThrow()                                       // Delete using the signed-in account
                    toast(getString(R.string.records_removed))                                           // Confirm success
                    showEditor(false)                                                                    // Close the obsolete editor
                    refresh()                                                                            // Refresh the remaining entries
                }                                                                                        // End delete request
            }.show()                                                                                     // Present the dialog
        val remove = dialog.getButton(DialogInterface.BUTTON_POSITIVE)                                   // Find the delete action.
        remove.setTextColor(ContextCompat.getColor(this, R.color.danger))                                // Highlight removal.
    }                                                                                                    // End confirmation

    private fun reload() = work(R.string.records_loading) { refresh() }                                  // Load or retry history

    private suspend fun refresh() = with(binding) {                                                      // Replace the saved record cards
        statusText.setTextColor(ContextCompat.getColor(this@RecordsActivity, R.color.muted))             // Reset status colour
        statusText.setText(R.string.records_loading)                                                     // Show loading while history reloads
        statusText.isVisible = true                                                                      // Announce the request
        recordsList.adapter = null                                                                       // Clear old rows even if refresh fails.
        countText.isVisible = false                                                                      // Hide the old count
        val items = repository.getRecords(auth).getOrThrow().sortedByDescending { it.date }              // Most recent days first
        recordsList.adapter = RecordAdapter(items)                                                       // Bind recyclable cards
        countText.isVisible = items.isNotEmpty()                                                         // Skip the count in the empty state
        countText.text = getString(R.string.records_count, items.size)                                   // Display the total
        statusText.isVisible = items.isEmpty()                                                           // Offer a starting point
        statusText.setText(R.string.records_empty)                                                       // Explain the first step
    }                                                                                                    // End history loading

    private inner class RecordAdapter(items: List<WellnessRecord>) :                                     // Use a card for each record
        ArrayAdapter<WellnessRecord>(this@RecordsActivity, R.layout.records_row, items) {                // Standard ListView adapter
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {               // Bind a visible row
            val row = if (convertView == null) {                                                         // No recycled row is available.
                RecordsRowBinding.inflate(layoutInflater, parent, false)                                 // Create a new card.
            } else RecordsRowBinding.bind(convertView)                                                   // Reuse a scrolled card
            val item = getItem(position)!!                                                               // Adapter contains only saved records
            val label = day.format(iso.parse(item.date)!!)                                               // Convert the server day
            row.dateLabel.text = label                                                                   // Display the day
            val sleep = item.sleepHours?.let { hours ->                                                  // Missing sleep has no label.
                getString(R.string.records_sleep_value, hours.forInput())                                // Retain fractional hours.
            }                                                                                            // End sleep display.
            val exercise = item.exerciseMinutes?.let { minutes ->                                        // Include actual rest days.
                getString(R.string.records_exercise_value, item.activity.orEmpty(), minutes)             // Name and whole minutes.
            }                                                                                            // End exercise display.
            row.sleepLabel.text = sleep                                                                  // Replace any recycled text.
            row.sleepLabel.isVisible = sleep != null                                                     // Hide sleep on exercise-only rows.
            row.exerciseLabel.text = exercise                                                            // Replace the previous activity.
            row.exerciseLabel.isVisible = exercise != null                                               // Hide exercise on sleep-only rows.
            row.noteLabel.text = item.notes                                                              // Preview notes
            row.noteLabel.isVisible = item.notes.isNotBlank()                                            // Collapse unused space
            val detail = listOfNotNull(sleep, exercise).joinToString(", ")                               // Distinguish entries on the same date.
            row.editButton.contentDescription = getString(R.string.records_edit_date, detail, label)     // Screen reader.
            row.editButton.setOnClickListener { edit(item) }                                             // Explicit edit action
            row.root.setOnClickListener { edit(item) }                                                   // Whole card is tappable
            return row.root                                                                              // Supply the card to ListView
        }                                                                                                // End row binding
    }                                                                                                    // End record adapter

    private fun currentStatus() = with(binding) {                                                        // Find the visible status label.
        if (editorScroll.isVisible) editorStatus else statusText                                         // Editor or history.
    }                                                                                                    // End label selection.

    private fun work(message: Int, action: suspend () -> Unit) {                                         // Keep one request active
        if (busy) return                                                                                 // Ignore repeated taps
        setBusy(true)                                                                                    // Protect input during submission
        val status = currentStatus()                                                                     // Select visible feedback
        status.setTextColor(ContextCompat.getColor(this, R.color.muted))                                 // Neutral progress message
        status.setText(message)                                                                          // Explain the request
        status.isVisible = true                                                                          // Announce progress
        lifecycleScope.launch {                                                                          // Tie the request to the screen
            try { action() }                                                                             // Use repository results
            catch (e: CancellationException) { throw e }                                                 // Respect lifecycle cancellation
            catch (e: Exception) {                                                                       // Keep errors visible on the active panel
                val target = currentStatus()                                                             // A reload can fail after saving
                val danger = ContextCompat.getColor(this@RecordsActivity, R.color.danger)                // Error red.
                target.setTextColor(danger)                                                              // Distinguish failures.
                val saving = message == R.string.records_save_progress && target == binding.editorStatus // The write might have succeeded before the connection dropped
                target.text = if (saving && e is IOException) getString(R.string.records_check_save)     // Check a lost response before trying again
                    else errorMessage(e)                                                                 // Handle validation and authentication normally
                target.isVisible = true                                                                  // Offer the error without losing input
            } finally { setBusy(false) }                                                                 // Restore controls
        }                                                                                                // End asynchronous request
    }                                                                                                    // End request handling

    private fun setBusy(value: Boolean) = with(binding) {                                                // Synchronise action availability
        busy = value                                                                                     // Lock row taps too
        listOf(newButton, refreshButton, saveButton, deleteButton, cancelButton, dateText,               // Form actions
            sleepText, activityText, minutesText, notesText).forEach { it.isEnabled = !value }           // Prevent mid-save edits
    }                                                                                                    // End control update
}                                                                                                        // End RecordsActivity
