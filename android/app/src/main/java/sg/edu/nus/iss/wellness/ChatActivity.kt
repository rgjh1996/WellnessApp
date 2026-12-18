package sg.edu.nus.iss.wellness                                                             // Author: ryan. General wellness questions and weekly review entry.

import android.content.Intent                                                               // Open the separate goal review screen.
import android.os.Bundle                                                                    // Restore typed questions across rotation.
import androidx.activity.addCallback                                                        // Check the draft before Android Back exits.
import androidx.core.view.WindowCompat                                                      // Control the keyboard on supported Android versions.
import androidx.core.view.WindowInsetsCompat                                                // Select the keyboard insets.
import androidx.core.view.isVisible                                                         // Switch between starters, chat and feedback.
import androidx.core.widget.doAfterTextChanged                                              // Clear input errors after edits.
import androidx.lifecycle.lifecycleScope                                                    // Cancel work when the screen closes.
import androidx.recyclerview.widget.LinearLayoutManager                                     // Lay out messages from oldest to newest.
import com.google.android.material.dialog.MaterialAlertDialogBuilder                        // Warn before interrupting a send.
import java.io.IOException                                                                  // Distinguish a lost connection from an explicit server response.
import kotlinx.coroutines.CancellationException                                             // Preserve lifecycle cancellation.
import kotlinx.coroutines.launch                                                            // Await the repository without blocking the interface.
import sg.edu.nus.iss.wellness.data.model.ChatMessage                                       // One persisted exchange.
import sg.edu.nus.iss.wellness.data.model.ChatRequest                                       // Request body for the assistant.
import sg.edu.nus.iss.wellness.data.network.ApiException                                    // Handle session expiry and service errors.
import sg.edu.nus.iss.wellness.data.repository.ChatRepository                               // Access authenticated chat routes.
import sg.edu.nus.iss.wellness.databinding.ActivityChatBinding                              // Typed access to activity_chat.xml.

class ChatActivity : BaseActivity() {                                                       // Keep session handling consistent with the other tabs.
    private lateinit var binding: ActivityChatBinding                                       // Inflate the page once per activity.
    private val repository by lazy { ChatRepository(client.chatApi) }                       // Use the selected connection.
    private val messages = ChatAdapter()                                                    // Reuse conversation rows as the user scrolls.
    private val layout by lazy { LinearLayoutManager(this).apply { stackFromEnd = true } }  // Anchor new replies.
    private var pendingAfterId: Int? = null                                                 // Track a possible send interrupted by rotation.

    override fun onCreate(savedInstanceState: Bundle?) {                                    // Connect the page to its actions.
        super.onCreate(savedInstanceState)                                                  // Initialise shared session storage.
        if (!requireLogin()) return                                                         // Stop before requesting any private records.
        binding = ActivityChatBinding.inflate(layoutInflater)                               // Load the chat layout.
        setContentView(binding.root)                                                        // Attach it to this activity.
        fitSystemBars(binding.root)                                                         // Apply insets and shared navigation.
        binding.messageList.layoutManager = layout                                          // Keep new messages near the composer.
        binding.messageList.adapter = messages                                              // Bind question and reply bubbles.
        onBackPressedDispatcher.addCallback(this) { leaveScreen { finish() } }              // Protect an unsent question on Back.
        binding.agentButton.setOnClickListener {                                            // Open a review only on explicit request.
            startActivity(Intent(this, AgentActivity::class.java))                          // Return here with Back.
        }                                                                                   // End review navigation.
        val starters = with(binding) {                                                      // Use the suggested questions on the empty screen.
            listOf(sleepStarter, exerciseStarter, routineStarter)                           // Three starting points.
        }                                                                                   // End starter list.
        starters.forEach { button ->                                                        // Let the user edit a suggested question before sending.
            button.setOnClickListener {                                                     // Tapping a starter makes no network request.
                leaveScreen {                                                               // Ask before replacing a question already typed.
                    binding.questionText.setText(button.text)                               // Fill the chosen starter.
                    binding.questionText.setSelection(button.text.length)                   // Leave the cursor at the end.
                    binding.questionText.requestFocus()                                     // Allow changes before sending.
                    WindowCompat.getInsetsController(window, binding.root)                  // Use the current window.
                        .show(WindowInsetsCompat.Type.ime())                                // Open the keyboard.
                }                                                                           // End starter selection.
            }                                                                               // End selection.
        }                                                                                   // End question shortcuts.
        binding.questionText.doAfterTextChanged { binding.questionBox.error = null }        // Reset blank input errors.
        binding.sendButton.setOnClickListener {                                             // Validate before contacting the service.
            val question = binding.questionText.text.toString().trim()                      // Reject whitespace alone.
            if (question.isBlank()) {                                                       // Give feedback at the point of entry.
                binding.questionBox.error = getString(R.string.chat_empty)                  // Explain how to continue.
                binding.questionText.requestFocus()                                         // Keep the draft ready for editing.
                return@setOnClickListener                                                   // Skip invalid requests.
            }                                                                               // End local validation.
            runChat(question)                                                               // Send exactly once on this tap.
        }                                                                                   // End send action.
        binding.retryButton.setOnClickListener { runChat(null) }                            // Retry history without resending a question.
        pendingAfterId = savedInstanceState?.getInt("afterId", -1)?.takeIf { it >= 0 }      // Restore pending state.
        runChat(null)                                                                       // Retrieve this account's most recent exchanges.
    }                                                                                       // End setup.

    override fun leaveScreen(proceed: () -> Unit) {                                         // Keep a draft when the user changes their mind.
        if (!binding.composer.isVisible) {                                                  // A reply may arrive even if this screen closes.
            MaterialAlertDialogBuilder(this)                                                // Explain the difference between leaving and cancelling.
                .setTitle(R.string.chat_wait_title)                                         // Make the choice clear.
                .setMessage(R.string.chat_wait_message)                                     // Avoid sending a duplicate on return.
                .setNegativeButton(R.string.chat_stay, null)                                // Keep waiting for the reply.
                .setPositiveButton(R.string.chat_leave) { _, _ -> proceed() }               // Leave on request.
                .show()                                                                     // Display the confirmation.
        } else if (!binding.questionText.text.isNullOrBlank()) {                            // Preserve unsent text.
            confirmDiscard(proceed)                                                         // Reuse the editor confirmation.
        } else proceed()                                                                    // No question is at risk.
    }                                                                                       // End draft check.

    override fun onSaveInstanceState(outState: Bundle) {                                    // Keep a reference to an interrupted send.
        pendingAfterId?.let { outState.putInt("afterId", it) }                              // Never store tokens in the bundle.
        super.onSaveInstanceState(outState)                                                 // Android saves the editable draft automatically.
    }                                                                                       // End rotation state.

    private fun runChat(question: String?) {                                                // A missing question means read the conversation.
        val history = messages.currentList                                                  // Keep confirmed messages separate from the draft.
        val loading = question == null                                                      // Separate the read and send paths.
        binding.chatProgress.isVisible = true                                               // Show progress for slow model responses.
        binding.retryButton.isVisible = false                                               // Avoid duplicate requests.
        binding.sendButton.isEnabled = false                                                // Prevent double taps.
        binding.questionText.isEnabled = loading                                            // Hold the sent draft until a reply arrives.
        binding.starters.isVisible = false                                                  // Keep a pending draft intact.
        val status = if (loading) R.string.chat_loading else R.string.chat_thinking         // Progress text.
        binding.statusText.setText(status)                                                  // Show the current operation.
        if (question != null) {                                                             // Show the user’s message immediately while Ollama works.
            pendingAfterId = history.lastOrNull()?.id ?: 0                                  // Keep the last confirmed exchange for rotation.
            showMessages(history + ChatMessage(-1, question, "", ""))                       // The temporary row exists only in this view.
            binding.composer.isVisible = false                                              // Keep one copy of the question visible.
            hideKeyboard()                                                                  // Dismiss IME.
        }                                                                                   // End send preparation.
        lifecycleScope.launch {                                                             // All view changes run on the main thread.
            try {                                                                           // The repository performs network work in the background.
                val rows = if (question == null) {                                          // Restore history in reading order.
                    repository.getHistory(auth).getOrThrow().reversed()                     // API returns newest first.
                } else {                                                                    // Use the returned row to avoid a second request.
                    val request = ChatRequest(question)                                     // Build the question payload.
                    val reply = repository.sendMessage(auth, request).getOrThrow()          // Wait for the reply.
                    (history + reply).takeLast(50)                                          // Match the API history limit.
                }                                                                           // End network operation.
                val afterId = pendingAfterId                                                // Only a new answer can resolve an interrupted send.
                val draft = binding.questionText.text.toString().trim()                     // Preserve any unsent edits.
                val confirmed = afterId != null && rows.any {                               // A later message could be the newest row.
                    it.id > afterId && it.question == draft                                 // Match the outgoing question and a newer ID.
                }                                                                           // End reply check.
                if (!loading || confirmed) binding.questionText.text?.clear()               // Clear only an answered question.
                pendingAfterId = null                                                       // No automatic resubmission on rotation.
                showMessages(rows)                                                          // Refresh the conversation after a successful response.
                binding.statusText.setText(R.string.chat_note)                              // Explain the scope of AI replies.
            } catch (e: CancellationException) { throw e }                                  // Let Android cancel work on screen exit.
            catch (e: Exception) {                                                          // Keep the user's draft available for another attempt.
                val uncertain = !loading && e is IOException                                // The PC may have saved a reply before disconnection.
                val fallback = when {                                                       // Explain the next safe action.
                    uncertain -> R.string.chat_unconfirmed                                  // Check history instead of posting twice.
                    loading -> R.string.chat_history_error                                  // The conversation could not be fetched.
                    else -> R.string.chat_error                                             // A regular send failed.
                }                                                                           // End fallback selection.
                binding.statusText.text = if (e is ApiException) errorMessage(e)            // Server feedback.
                    else getString(fallback)                                                // Show the relevant fallback.
                val retry = if (uncertain) R.string.chat_check else R.string.chat_again     // Clarify what the button does.
                binding.retryButton.setText(retry)                                          // The button runs a GET, never a POST.
                binding.retryButton.isVisible = loading || uncertain                        // Reload before permitting another send.
                if (!loading) showMessages(history)                                         // Remove the temporary row and leave the editable question intact.
            } finally {                                                                     // Always restore controls after the request.
                binding.chatProgress.isVisible = false                                      // End loading feedback.
                binding.composer.isVisible = true                                           // Restore the input after success or failure.
                binding.questionText.isEnabled = true                                       // Restore editing on failure too.
                binding.sendButton.isEnabled = !binding.retryButton.isVisible               // Load history before appending.
            }                                                                               // End cleanup.
        }                                                                                   // End coroutine.
    }                                                                                       // End chat request.

    private fun showMessages(rows: List<ChatMessage>) {                                     // Update both empty and populated views.
        binding.starters.isVisible = rows.isEmpty()                                         // Show starters before the first exchange.
        binding.messageList.isVisible = rows.isNotEmpty()                                   // Avoid drawing an empty message list.
        messages.submitList(rows) {                                                         // Wait for the adapter to apply the new list.
            if (rows.isNotEmpty()) layout.scrollToPositionWithOffset(rows.lastIndex, 0)     // Align the newest reply.
        }                                                                                   // End list update.
    }                                                                                       // End display change.
}                                                                                           // End assistant screen.
