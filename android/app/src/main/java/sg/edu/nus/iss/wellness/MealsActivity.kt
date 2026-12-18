package sg.edu.nus.iss.wellness                                                                  // Group all wellness screens together.

import android.app.DatePickerDialog                                                              // Let the user select a valid date.
import android.content.ActivityNotFoundException                                                 // Some devices omit the standard document picker.
import android.content.ClipData                                                                  // Share the output URI with the system camera.
import android.content.DialogInterface                                                           // Access the delete confirmation button
import android.content.Intent                                                                    // Launch the phone's camera.
import android.graphics.Bitmap                                                                   // Keep only the small preview.
import android.net.Uri                                                                           // Identify the selected photo.
import android.os.Bundle                                                                         // Save dates and pending camera state.
import android.provider.MediaStore                                                               // Use Android's camera contract.
import android.widget.TextView                                                                   // Display request feedback near the action.
import androidx.activity.OnBackPressedCallback                                                   // Return to history on Back
import androidx.activity.addCallback                                                             // Scope the callback to this activity
import androidx.activity.result.PickVisualMediaRequest                                           // Limit the photo picker to images.
import androidx.activity.result.contract.ActivityResultContracts.GetContent                      // Fallback picker.
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia                 // Photo picker.
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult          // Camera.
import androidx.activity.viewModels                                                              // Keep the preview when the device rotates.
import androidx.core.content.ContextCompat                                                       // Resolve day and night colours
import androidx.core.content.FileProvider                                                        // Grant access to a single temporary file.
import androidx.core.view.isEmpty                                                                // Check for existing day rows.
import androidx.core.view.isVisible                                                              // Switch page sections
import androidx.core.widget.doAfterTextChanged                                                   // Remove corrected field errors
import androidx.lifecycle.Lifecycle                                                              // Close the estimate prompt when this screen is destroyed.
import androidx.lifecycle.LifecycleEventObserver                                                 // Watch only while the prompt is open.
import androidx.lifecycle.ViewModel                                                              // Retain the resized image in memory.
import androidx.lifecycle.lifecycleScope                                                         // Cancel unfinished work when the activity is destroyed.
import com.google.android.material.dialog.MaterialAlertDialogBuilder                             // Theme the estimate and delete prompts.
import java.io.File                                                                              // Hold the camera result until it is resized.
import java.io.IOException                                                                       // Distinguish lost connections from rejected requests.
import java.text.SimpleDateFormat                                                                // Format local dates for the API and display.
import java.util.Calendar                                                                        // Move by calendar days across time changes.
import java.util.Locale                                                                          // Use a fixed ISO date format.
import kotlinx.coroutines.CancellationException                                                  // Preserve screen cancellation.
import kotlinx.coroutines.Dispatchers                                                            // Run image work off the UI thread.
import kotlinx.coroutines.launch                                                                 // Start the screen's background tasks.
import kotlinx.coroutines.withContext                                                            // Switch threads for photo processing.
import sg.edu.nus.iss.wellness.data.model.Meal                                                   // Identify the saved entry selected for deletion.
import sg.edu.nus.iss.wellness.data.model.MealRequest                                            // Submit the meal fields reviewed by the user.
import sg.edu.nus.iss.wellness.data.model.PhotoRequest                                           // Send the encoded image only for an estimate.
import sg.edu.nus.iss.wellness.data.repository.MealRepository                                    // Keep Retrofit calls outside the activity.
import sg.edu.nus.iss.wellness.databinding.ActivityMealsBinding                                  // Bind activity_meals.xml.
import sg.edu.nus.iss.wellness.databinding.MealsDayBinding                                       // One card per day
import sg.edu.nus.iss.wellness.databinding.MealsRowBinding                                       // One saved meal

class MealPreview : ViewModel() {                                                                // Author: ryan. Retain one small image across rotation.
    var image: Bitmap? = null                                                                    // Avoid placing a bitmap in the activity state bundle.
}                                                                                                // Clear this state when the user leaves Meals.

class MealsActivity : BaseActivity() {                                                           // Author: ryan. Review a meal before logging its calories.
    private lateinit var binding: ActivityMealsBinding                                           // Access the views by their XML IDs.
    private val repository by lazy { MealRepository(client.mealApi) }                            // Use the chosen API connection.
    private val preview by viewModels<MealPreview>()                                             // Reuse the last preview on rotation.
    private val date = Calendar.getInstance()                                                    // Date shown in the entry form.
    private val week = Calendar.getInstance()                                                    // Monday of the week being viewed.
    private val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)                                  // Match the API's DateOnly format.
    private val day = SimpleDateFormat("EEE, d MMM", Locale.US)                                  // Label the daily totals.
    private var cameraFile: File? = null                                                         // Remember the camera output across recreation.
    private val fullDate = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault())              // Calendar selection
    private val shortDay = SimpleDateFormat("EEE", Locale.US)                                    // Three-letter weekday labels
    private lateinit var editorBack: OnBackPressedCallback                                       // Match the active panel
    private var busy = false                                                                     // Avoid duplicate posts and deletes.

    private val pickImage = registerForActivityResult(PickVisualMedia()) { uri ->                // Select one image.
        if (uri != null && ::binding.isInitialized) loadPhoto(uri)                               // Cancellation leaves the existing draft untouched.
    }                                                                                            // The picker grants access to the chosen photo only.

    private val pickFile = registerForActivityResult(GetContent()) { uri ->                      // Fall back to a gallery.
        if (uri != null && ::binding.isInitialized) loadPhoto(uri)                               // Reuse the same validation and resizing.
    }                                                                                            // Older phones can return an image from a content provider.

    private val capture = registerForActivityResult(StartActivityForResult()) { result ->        // Camera result.
        val file = cameraFile                                                                    // Only the app's temporary camera output belongs to us.
        cameraFile = null                                                                        // Clear the pending request once the camera returns.
        if (file != null && result.resultCode == RESULT_OK && ::binding.isInitialized) {         // A photo was taken.
            loadPhoto(Uri.fromFile(file), file)                                                  // Delete the full-size file after preparing its preview.
        } else {                                                                                 // A cancelled capture must leave the old preview alone.
            file?.delete()                                                                       // Discard the unused camera output.
        }                                                                                        // Never delete photos selected from the gallery.
    }                                                                                            // End camera callback.

    override fun onCreate(savedInstanceState: Bundle?) {                                         // Create the page
        super.onCreate(savedInstanceState)                                                       // Restore the session
        if (!requireLogin()) return                                                              // Require a signed-in user
        binding = ActivityMealsBinding.inflate(layoutInflater)                                   // Create bound views
        setContentView(binding.root)                                                             // Display both panels
        fitSystemBars(binding.root)                                                              // Set shared navigation and insets
        editorBack = onBackPressedDispatcher.addCallback(this, enabled = false) {                // While editing.
            cancelMeal()                                                                         // Close the form before leaving Meals.
        }                                                                                        // End Back handler.
        with(binding) {                                                                          // Connect meal actions
            newButton.setOnClickListener { newMeal() }                                           // Start a draft
            cameraButton.setOnClickListener { takePhoto() }                                      // Use the device camera
            pickButton.setOnClickListener { choosePhoto() }                                      // Request a single file
            estimateButton.setOnClickListener { estimate() }                                     // Send the image only on request
            removeButton.setOnClickListener { showPhoto(null) }                                  // Clear the preview
            dateButton.setOnClickListener { chooseDate() }                                       // Restrict the date to the past or today
            nameText.doAfterTextChanged { nameBox.error = null }                                 // Remove stale name feedback
            caloriesText.doAfterTextChanged { caloriesBox.error = null }                         // Remove stale kcal feedback
            saveButton.setOnClickListener { saveMeal() }                                         // Commit the reviewed values
            cancelButton.setOnClickListener { cancelMeal() }                                     // Discard the draft
            previousButton.setOnClickListener { loadWeek(-7) }                                   // Previous Monday
            nextButton.setOnClickListener { loadWeek(7) }                                        // Next Monday
            refreshButton.setOnClickListener { loadWeek(0) }                                     // Reload the same week
        }                                                                                        // End actions
        if (savedInstanceState == null) {                                                        // First launch
            showWeekOfMeal()                                                                     // Begin with this week
        } else {                                                                                 // Restore the active week and any draft
            date.timeInMillis = savedInstanceState.getLong("date")                               // Preserve the meal day
            week.timeInMillis = savedInstanceState.getLong("week")                               // Preserve the week range
            cameraFile = savedInstanceState.getString("camera")?.let { File(it) }                // Pending camera output
            if (savedInstanceState.getBoolean("editing")) {                                      // Resume entry after rotation
                showEditor(true)                                                                 // Editable text is restored by Android
                showPhoto(preview.image)                                                         // Recover the resized photo
                return                                                                           // Avoid a competing request while a photo result is pending
            }                                                                                    // End draft restoration
        }                                                                                        // End screen restoration
        loadWeek(0)                                                                              // Display the selected week
    }                                                                                            // End initialisation

    private fun newMeal() = with(binding) {                                                      // Open the entry form for the viewed week
        date.timeInMillis = System.currentTimeMillis()                                           // Default to today
        val monday = date.clone() as Calendar                                                    // Find the start of this week
        monday.add(Calendar.DAY_OF_MONTH, -((monday.get(Calendar.DAY_OF_WEEK) + 5) % 7))         // Shift back to Monday
        if (iso.format(week.time) < iso.format(monday.time)) date.time = week.time               // Past weeks start on Monday
        nameText.text?.clear()                                                                   // Clear any previous entry
        caloriesText.text?.clear()                                                               // Reset the portion calories
        showPhoto(null)                                                                          // Never reuse a previous photo
        showEditor(true)                                                                         // Switch to the form
        editorScroll.scrollTo(0, 0)                                                              // Start at the heading
    }                                                                                            // End new meal setup

    private fun showEditor(show: Boolean): Unit = with(binding) {                                // Switch panels
        editorBack.isEnabled = show                                                              // Allow Back to leave history normally
        editorScroll.isVisible = show                                                            // Display the editor when needed
        historyScroll.isVisible = !show                                                          // Give each panel full height
        editorStatus.isVisible = false                                                           // Reset submission feedback
        displayDate()                                                                            // Update the date button
        if (!show) hideKeyboard()                                                                // Restore history space
    }                                                                                            // End panel switch

    override fun leaveScreen(proceed: () -> Unit) {                                              // Apply the same draft check on Back, Cancel and another tab.
        if (!binding.editorScroll.isVisible) return proceed()                                    // Leave the weekly list directly.
        if (busy) return                                                                         // Keep the open editor while its request is in progress.
        val hasDraft = preview.image != null || !binding.nameText.text.isNullOrBlank() ||        // Include a photo even before estimating it.
            !binding.caloriesText.text.isNullOrBlank()                                           // Preserve a partially typed calorie count.
        if (hasDraft) confirmDiscard(proceed) else proceed()                                     // Only ask when there is work to lose.
    }                                                                                            // End meal draft check.

    private fun cancelMeal() {                                                                   // Close without saving only after the draft check.
        leaveScreen {                                                                            // Returning from the prompt keeps the same fields and photo.
            showPhoto(null)                                                                      // Release the preview.
            showEditor(false)                                                                    // Go back to the selected week.
            if (binding.days.isEmpty()) loadWeek(0)                                              // Load the list after a rotation.
        }                                                                                        // End confirmed cancellation.
    }                                                                                            // End cancelMeal.

    private fun takePhoto() {                                                                    // Open the installed camera without direct camera access.
        try {                                                                                    // A device might have no camera app.
            val folder = File(cacheDir, "meal-camera").apply { mkdirs() }                        // Match the dedicated FileProvider path.
            val file = File.createTempFile("meal-", ".jpg", folder)                              // Avoid reusing another capture.
            cameraFile = file                                                                    // Keep the file until the camera returns.
            val uri = FileProvider.getUriForFile(this, "$packageName.mealphotos", file)          // Expose only this file.
            val camera = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {                         // Ask the camera for a full image.
                putExtra(MediaStore.EXTRA_OUTPUT, uri)                                           // Avoid a low-resolution camera thumbnail.
                clipData = ClipData.newRawUri("Meal", uri)                                       // Carry the grant to older camera apps.
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)                                  // Read the temporary image.
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)                                 // Allow camera output here.
            }                                                                                    // Finish camera setup.
            capture.launch(camera)                                                               // Wait for capture or cancellation.
        } catch (e: SecurityException) {                                                         // A work profile or device policy can block camera use.
            cameraFailed(R.string.meals_camera_restricted)                                       // Keep the draft intact.
        } catch (e: Exception) {                                                                 // The camera or temporary storage may be unavailable.
            cameraFailed(R.string.meals_camera_failed)                                           // Offer the other entry options.
        }                                                                                        // Only successful launches keep a pending file.
    }                                                                                            // Wait for the camera result.

    private fun cameraFailed(message: Int) {                                                     // A failed launch never delivers a result callback.
        cameraFile?.delete()                                                                     // Remove the empty capture file here instead.
        cameraFile = null                                                                        // Do not restore a stale capture after rotation.
        toast(getString(message))                                                                // Leave the current form ready for manual entry.
    }                                                                                            // End capture cleanup.

    private fun choosePhoto() {                                                                  // Request one image without access to the rest of the gallery.
        try {                                                                                    // Use the picker shown in AddPhotoActivity.
            try {                                                                                // Prefer Android's single photo selector.
                pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))              // Show images only.
            } catch (_: ActivityNotFoundException) {                                             // Some devices have no system photo or document picker.
                pickFile.launch("image/*")                                                       // Allow another installed gallery to supply an image.
            }                                                                                    // A denied request must respect the device policy.
        } catch (_: SecurityException) {                                                         // Either action may be restricted.
            toast(getString(R.string.meals_gallery_restricted))                                  // Keep the form usable.
        } catch (_: ActivityNotFoundException) {                                                 // Neither action has a handler.
            toast(getString(R.string.meals_gallery_failed))                                      // No extra permission is needed.
        }                                                                                        // Leave an existing preview intact if no picker opens.
    }                                                                                            // End image selection.

    private fun loadPhoto(uri: Uri, file: File? = null) {                                        // Prepare a camera file or a selected gallery image.
        if (file == null && uri.scheme != "content") {                                           // Only our own camera files may use file paths.
            toast(getString(R.string.meals_gallery_source))                                      // Avoid opening arbitrary file paths.
            return                                                                               // Keep the current preview.
        }                                                                                        // Continue with the camera output or a granted content URI.
        setBusy(true)                                                                            // Prevent a second selection during decoding
        binding.photoStatus.setTextColor(ContextCompat.getColor(this, R.color.muted))            // Neutral progress
        binding.photoStatus.setText(R.string.meals_photo_loading)                                // Explain processing time
        binding.photoStatus.isVisible = true                                                     // Announce photo loading
        lifecycleScope.launch {                                                                  // Return the processed image to the UI thread.
            try {                                                                                // A picker may provide a corrupt or unsupported image.
                val image = withContext(Dispatchers.IO) {                                        // Load off the UI thread.
                    MealPhoto.read(contentResolver, uri)                                         // Resize the selected image.
                }                                                                                // Return to the form.
                showPhoto(image)                                                                 // Let the user check it before sending.
            } catch (e: CancellationException) { throw e }                                       // Cancel when leaving the screen.
            catch (_: SecurityException) { toast(getString(R.string.meals_gallery_expired)) }    // Picker grants are temporary.
            catch (_: Exception) { toast(getString(R.string.meals_photo_failed)) }               // Keep the form available.
            finally {                                                                            // Finish processing the image
                file?.delete()                                                                   // Delete only the temporary camera file
                binding.photoStatus.isVisible = false                                            // Clear photo progress after either outcome
                setBusy(false)                                                                   // Allow manual entry or an estimate
            }                                                                                    // End image cleanup
        }                                                                                        // End preview loading.
    }                                                                                            // End photo result handling.

    private fun showPhoto(image: Bitmap?) {                                                      // Update the local preview
        preview.image = image                                                                    // Retain only the resized image
        binding.preview.setImageBitmap(image)                                                    // Display or clear the image
        binding.photoPanel.isVisible = image != null                                             // Consent controls require a selected photo
        binding.photoStatus.isVisible = false                                                    // Remove feedback for the previous selection
    }                                                                                            // End preview

    private fun estimate() {                                                                     // Send the selected photo after the user taps Estimate
        val image = preview.image ?: return                                                      // A photo is required
        work(binding.photoStatus, R.string.meals_estimating) {                                   // Show progress near the photo
            val encoded = withContext(Dispatchers.IO) { MealPhoto.encode(image) }                // Encode off the main thread
            val guess = repository.estimateMeal(auth, PhotoRequest(encoded)).getOrThrow()        // Request a suggestion only
            val useEstimate: () -> Unit = {                                                      // Apply both values together only when wanted.
                binding.nameText.setText(guess.name)                                             // Fill the editable name.
                binding.caloriesText.setText(guess.calories.forInput())                          // Keep the estimate editable.
                binding.photoStatus.setText(R.string.meals_review)                               // Ask the user to verify the suggestion.
                binding.photoStatus.isVisible = true                                             // Show the review message after accepting.
                binding.editorScroll.post {                                                      // Wait for the updated layout.
                    binding.editorScroll.smoothScrollTo(0, binding.photoStatus.top)              // Reveal the result.
                }                                                                                // End scroll.
            }                                                                                    // End estimate application.
            val empty = binding.nameText.text.isNullOrBlank() &&                                 // Check both fields before replacing anything.
                binding.caloriesText.text.isNullOrBlank()                                        // A partial entry also needs confirmation.
            if (empty) {                                                                         // An empty form has no edits to lose.
                useEstimate()                                                                    // Fill it immediately for review.
            } else {                                                                             // Let the user compare the suggestion with their draft.
                binding.photoStatus.isVisible = false                                            // Clear the progress message while deciding.
                val suggestion = getString(R.string.meals_suggestion,                            // Show exactly what would replace the entry.
                    guess.name, energy(guess.calories))                                          // Include the suggested portion and kcal.
                val dialog = MaterialAlertDialogBuilder(this)                                    // Keep the current fields unless explicitly replaced.
                    .setTitle(R.string.meals_replace_title)                                      // Explain what will change.
                    .setMessage(suggestion)                                                      // Show the estimate before accepting.
                    .setNegativeButton(R.string.meals_keep, null)                                // Dismiss without touching either field.
                    .setPositiveButton(R.string.meals_use) { _, _ -> useEstimate() }             // Apply the suggested details.
                    .show()                                                                      // Present the choice once.
                val cleanup = LifecycleEventObserver { _, event ->                               // Tie this prompt to the current activity.
                    if (event == Lifecycle.Event.ON_DESTROY) dialog.dismiss()                    // Keep the draft across rotation.
                }                                                                                // End lifecycle check.
                lifecycle.addObserver(cleanup)                                                   // Dismiss the old window if the screen rotates.
                dialog.setOnDismissListener { lifecycle.removeObserver(cleanup) }                // Stop observing once closed.
            }                                                                                    // End review choice.
        }                                                                                        // No database write until Save meal
    }                                                                                            // End estimate

    private fun displayDate() {                                                                  // Show the selected date in a readable format
        binding.dateButton.text = fullDate.format(date.time)                                     // Keep the ISO format for the API only
    }                                                                                            // End date display

    private fun chooseDate() {                                                                   // Limit the entry to today and earlier.
        val picker = DatePickerDialog(this, { _, year, month, dayOfMonth ->                      // Android supplies a zero-based month.
            date.set(year, month, dayOfMonth)                                                    // Store the user's choice.
            displayDate()                                                                        // Update the button.
        }, date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH))   // Start at the current choice.
        picker.datePicker.maxDate = System.currentTimeMillis()                                   // Disallow future entries.
        picker.show()                                                                            // Display the calendar.
    }                                                                                            // End date selection.

    private fun saveMeal() = with(binding) {                                                     // Validate manual or estimated details
        val name = nameText.text.toString().trim()                                               // Ignore surrounding spaces
        val calories = caloriesText.text.toString().toIntOrNull()                                // Whole kilocalories only
        if (name.isBlank()) nameBox.error = getString(R.string.meals_invalid_name)               // Require a portion description
        if (calories == null || calories !in 1..10000) {                                         // Reject invalid amounts.
            caloriesBox.error = getString(R.string.meals_invalid_calories)                       // Show the limit.
        }                                                                                        // End calorie check.
        if (name.isBlank() || calories == null || calories !in 1..10000) {                       // Leave invalid input editable
            if (name.isBlank()) nameText.requestFocus() else caloriesText.requestFocus()         // Focus the first issue
            return@with                                                                          // Do not send invalid data
        }                                                                                        // End validation
        val request = MealRequest(iso.format(date.time), name, calories)                         // Save details without photo data
        work(editorStatus, R.string.meals_saving) {                                              // Prevent accidental double submission
            repository.addMeal(auth, request).getOrThrow()                                       // Save this user's meal
            showPhoto(null)                                                                      // Release the reviewed preview
            showWeekOfMeal()                                                                     // Navigate to the saved date
            showEditor(false)                                                                    // Return to the weekly view
            historyScroll.scrollTo(0, 0)                                                         // Reveal the updated summary
            toast(getString(R.string.meals_saved))                                               // Confirm the write even if reloading fails
            refresh()                                                                            // Read the updated week
        }                                                                                        // End save request
    }                                                                                            // End meal submission

    private fun showWeekOfMeal() {                                                               // Find the Monday containing the selected date
        week.time = date.time                                                                    // Start from the chosen day
        val daysSinceMonday = (week.get(Calendar.DAY_OF_WEEK) + 5) % 7                           // Convert Sunday-first numbering
        week.add(Calendar.DAY_OF_MONTH, -daysSinceMonday)                                        // Use calendar days across daylight changes
    }                                                                                            // End week selection

    private fun loadWeek(offset: Int) {                                                          // Move or reload the weekly view
        work(binding.statusText, R.string.meals_loading) {                                       // Keep the controls in step with the request
            week.add(Calendar.DAY_OF_MONTH, offset)                                              // Navigate by seven days
            refresh()                                                                            // Load the selected Monday
        }                                                                                        // End week request
    }                                                                                            // End week navigation

    private suspend fun refresh() = with(binding) {                                              // Fetch and render the seven-day summary
        val cursor = week.clone() as Calendar                                                    // Preserve the Monday anchor
        val dates = List(7) { cursor.time.also { cursor.add(Calendar.DAY_OF_MONTH, 1) } }        // Monday to Sunday
        val first = SimpleDateFormat("d MMM", Locale.getDefault()).format(dates.first())         // Compact start
        val last = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(dates.last())      // Include the year
        weekText.text = getString(R.string.meals_week, first, last)                              // Display the selected range
        days.removeAllViews()                                                                    // Remove outdated rows
        listOf(weekChart, totalText, weekCaption, dailyTitle).forEach { it.isVisible = false }   // Hide old totals
        statusText.setTextColor(ContextCompat.getColor(this@MealsActivity, R.color.muted))       // Neutral loading feedback
        statusText.setText(R.string.meals_loading)                                               // Announce loading
        statusText.isVisible = true                                                              // Show progress even after saving
        val meals = repository.getMeals(auth, iso.format(week.time)).getOrThrow()                // Fetch this user's entries
        val byDate = meals.groupBy { it.date }                                                   // Group all portions on the same date
        val totals = dates.map { byDate[iso.format(it)]?.sumOf { meal -> meal.calories } }       // Missing days stay null
        val labels = dates.map { shortDay.format(it) }                                           // One weekday per bar
        val colour = ContextCompat.getColor(this@MealsActivity, R.color.nutrition)               // Match the home screen
        val unit = getString(R.string.home_unit_energy)                                          // Use one energy unit on all screens.
        weekChart.show(labels, totals.map { it?.toFloat() }, colour, unit)                       // Plot daily totals.
        weekChart.isVisible = meals.isNotEmpty()                                                 // Hide an entirely empty plot
        totalText.text = energy(meals.sumOf { it.calories })                                     // Total logged energy
        totalText.isVisible = meals.isNotEmpty()                                                 // No entries means unknown intake, not zero kcal.
        weekCaption.isVisible = meals.isNotEmpty()                                               // Show the label only alongside a total.
        statusText.isVisible = meals.isEmpty()                                                   // Provide an empty state
        statusText.setText(R.string.meals_empty)                                                 // Explain how to get started
        dailyTitle.isVisible = true                                                              // Label the breakdown
        dates.forEachIndexed { index, entryDate ->                                               // Render each day in calendar order
            val entries = byDate[iso.format(entryDate)].orEmpty()                                // No fabricated entries
            addDay(day.format(entryDate), totals[index], entries)                                // Match the plotted value
        }                                                                                        // End daily cards
    }                                                                                            // End week rendering

    private fun energy(amount: Int): String {                                                    // Format each meal and both totals consistently.
        val unit = getString(R.string.home_unit_energy)                                          // Use the same unit as Home.
        return getString(R.string.meals_kcal, amount, unit)                                      // Group large calorie totals.
    }                                                                                            // End energy label.

    private fun addDay(label: String, total: Int?, entries: List<Meal>) {                        // Populate one card
        val card = MealsDayBinding.inflate(layoutInflater, binding.days, false)                  // Use the themed row layout
        card.dayLabel.text = label                                                               // Show weekday and date
        card.dailyTotal.text = if (total == null) getString(R.string.meals_none)                 // No meals logged
            else energy(total)                                                                   // Show the total once
        for (meal in entries) {                                                                  // List each saved portion
            val row = MealsRowBinding.inflate(layoutInflater, card.entries, false)               // One accessible action per meal
            row.mealName.text = meal.name                                                        // Preserve the entered portion
            row.mealCalories.text = energy(meal.calories)                                        // Show individual calories
            val remove = getString(R.string.meals_delete_description, meal.name)                 // Name the target.
            row.deleteButton.contentDescription = remove                                         // Announce the action with its meal name.
            row.deleteButton.setOnClickListener { if (!busy) confirmDelete(meal) }               // Confirm before removal
            card.entries.addView(row.root)                                                       // Place the meal inside its day
        }                                                                                        // End entries
        binding.days.addView(card.root)                                                          // Add the day to the week
    }                                                                                            // End daily card

    private fun confirmDelete(meal: Meal) {                                                      // Require explicit deletion
        val dialog = MaterialAlertDialogBuilder(this)                                            // Match system appearance
            .setTitle(R.string.meals_delete_title)                                               // State the action
            .setMessage(getString(R.string.meals_delete_warning, meal.name, meal.date))          // Identify the exact entry
            .setNegativeButton(R.string.meals_cancel, null)                                      // Keep the meal
            .setPositiveButton(R.string.meals_delete) { _, _ ->                                  // Confirm removal
                work(binding.statusText, R.string.meals_deleting) {                              // Prevent duplicate requests
                    repository.deleteMeal(auth, meal.id).getOrThrow()                            // Delete by server ID
                    toast(getString(R.string.meals_removed))                                     // Confirm successful deletion
                    refresh()                                                                    // Recalculate daily and weekly totals
                }                                                                                // End delete request
            }.show()                                                                             // Display the dialog
        val remove = dialog.getButton(DialogInterface.BUTTON_POSITIVE)                           // Find the delete action.
        remove.setTextColor(ContextCompat.getColor(this, R.color.danger))                        // Highlight removal.
    }                                                                                            // End confirmation

    private fun work(status: TextView, message: Int, action: suspend () -> Unit) {               // Keep feedback near the action
        if (busy) return                                                                         // Ignore repeated taps
        setBusy(true)                                                                            // Disable input while waiting
        status.setTextColor(ContextCompat.getColor(this, R.color.muted))                         // Neutral progress
        status.setText(message)                                                                  // Explain the running task
        status.isVisible = true                                                                  // Announce progress
        lifecycleScope.launch {                                                                  // Tie work to the screen
            try { action() }                                                                     // Run the requested operation
            catch (e: CancellationException) { throw e }                                         // Propagate lifecycle cancellation
            catch (e: Exception) {                                                               // Keep failed drafts editable
                val target = if (binding.editorScroll.isVisible) status else binding.statusText  // Reload may fail after saving
                target.setTextColor(ContextCompat.getColor(this@MealsActivity, R.color.danger))  // Distinguish failures
                val uncertain = message == R.string.meals_saving && e is IOException &&          // The API may have received the meal.
                    target == binding.editorStatus                                               // A later refresh failure is a separate issue.
                target.text = if (uncertain) {                                                   // Avoid suggesting a duplicate submission.
                    getString(R.string.meals_unconfirmed, day.format(date.time))                 // Identify which day to check.
                } else errorMessage(e)                                                           // Keep normal server errors and sign-in handling.
                target.isVisible = true                                                          // Display the explanation
                if (target == binding.statusText) binding.historyScroll.smoothScrollTo(0, 0)     // Reveal failed deletes
            } finally { setBusy(false) }                                                         // Re-enable controls
        }                                                                                        // End asynchronous work
    }                                                                                            // End request handling

    private fun setBusy(value: Boolean) = with(binding) {                                        // Synchronise buttons and form fields
        busy = value                                                                             // Block repeated actions
        val controls = listOf(                                                                   // Freeze all fields during requests.
            cameraButton, pickButton, estimateButton, removeButton,                              // Photo actions.
            dateButton, nameText, caloriesText,                                                  // Meal details.
            newButton, cancelButton, saveButton, previousButton, refreshButton                   // Week actions.
        )                                                                                        // End controls.
        controls.forEach { it.isEnabled = !value }                                               // Restore them after the request.
        val next = week.clone() as Calendar                                                      // Do not change the displayed week
        next.add(Calendar.DAY_OF_MONTH, 7)                                                       // Find next Monday
        val today = iso.format(Calendar.getInstance().time)                                      // Compare calendar dates.
        nextButton.isEnabled = !value && iso.format(next.time) <= today                          // Block future weeks.
        nextButton.alpha = if (nextButton.isEnabled) 1f else 0.35f                               // Make the disabled state visible
    }                                                                                            // End control update

    override fun onSaveInstanceState(outState: Bundle) {                                         // Keep only small values in the bundle
        super.onSaveInstanceState(outState)                                                      // Preserve form fields
        outState.putBoolean("editing", binding.editorScroll.isVisible)                           // Restore the current panel
        outState.putLong("date", date.timeInMillis)                                              // Keep the meal date
        outState.putLong("week", week.timeInMillis)                                              // Keep the displayed week
        outState.putString("camera", cameraFile?.path)                                           // Resume any pending camera result
    }                                                                                            // End state saving
}                                                                                                // End MealsActivity
