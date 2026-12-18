package sg.edu.nus.iss.wellness                                                          // Author: ryan. Display an exchange returned by the chat API.

import androidx.core.text.bold                                                           // Emphasise headings without printing Markdown delimiters.
import androidx.core.text.buildSpannedString                                             // Style plain text safely in a TextView.
import androidx.core.view.isVisible                                                      // Leave space for the current question before the reply arrives.
import android.view.LayoutInflater                                                       // Inflate each reusable conversation row.
import android.view.ViewGroup                                                            // Supply the actual list width when inflating.
import androidx.recyclerview.widget.DiffUtil                                             // Compare exchanges by their database IDs.
import androidx.recyclerview.widget.ListAdapter                                          // Reuse rows and update only changed exchanges.
import androidx.recyclerview.widget.RecyclerView                                         // Provide holders for visible exchanges.
import sg.edu.nus.iss.wellness.data.model.ChatMessage                                    // Pair a question with its saved reply.
import sg.edu.nus.iss.wellness.databinding.ChatRowBinding                                // Typed access to chat_row.xml.
import java.text.SimpleDateFormat                                                        // Support phones running Android 7 as well.
import java.util.Locale                                                                  // Parse server dates consistently in all locales.
import java.util.TimeZone                                                                // The database stores timestamps in UTC.

class ChatAdapter : ListAdapter<ChatMessage, ChatAdapter.Row>(Changes) {                 // Show oldest to newest.
    class Row(val binding: ChatRowBinding) : RecyclerView.ViewHolder(binding.root)       // One question and answer.

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Row {             // Create a row when needed.
        val inflater = LayoutInflater.from(parent.context)                               // Use the activity theme.
        return Row(ChatRowBinding.inflate(inflater, parent, false))                      // RecyclerView attaches the row.
    }                                                                                    // End row creation.

    override fun onBindViewHolder(holder: Row, position: Int) {                          // Replace recycled text with current values.
        val item = getItem(position)                                                     // An exchange has one server timestamp.
        val binding = holder.binding                                                     // Reuse the row references.
        val context = binding.root.context                                               // Read the current language resources.
        val name = context.getString(R.string.chat_title)                                // Match the assistant tab.
        val time = localChatTime(item.createdAt)                                         // Use the local 24-hour clock.
        binding.questionBubble.text = item.question                                      // User message at the right.
        binding.replyLabel.text = context.getString(R.string.chat_received, name, time)  // Timestamp the reply.
        binding.replyLabel.isVisible = item.id != -1                                     // Hide the assistant label for a pending question.
        binding.replyBubble.isVisible = item.id != -1                                    // A new message has no reply yet.
        binding.replyBubble.text = formatReply(item.reply)                               // Display saved messages the same way as new replies.
    }                                                                                    // End row binding.

    private fun formatReply(text: String) = buildSpannedString {                         // Keep replies plain except for bold headings.
        val emphasis = Regex("""\*\*([^*\n]+)\*\*""")                                    // Only match complete pairs on a single line.
        var start = 0                                                                    // Beginning of the next unstyled section.
        for (match in emphasis.findAll(text)) {                                          // Apply formatting to each marked phrase.
            append(text.substring(start, match.range.first))                             // Keep preceding characters as written.
            bold { append(match.groupValues[1]) }                                        // Use font weight instead of asterisks.
            start = match.range.last + 1                                                 // Continue after the closing pair.
        }                                                                                // End marked phrases.
        append(text.substring(start))                                                    // Include the remaining text and line breaks.
    }                                                                                    // End reply formatting.

    private object Changes : DiffUtil.ItemCallback<ChatMessage>() {                      // Preserve unchanged conversation rows.
        override fun areItemsTheSame(a: ChatMessage, b: ChatMessage) = a.id == b.id      // Compare server IDs.
        override fun areContentsTheSame(a: ChatMessage, b: ChatMessage) = a == b         // Compare every field.
    }                                                                                    // End comparison.
}                                                                                        // End conversation adapter.

internal fun localChatTime(value: String, showDate: Boolean = false): String {           // Shared with saved reviews.
    val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)                    // Parse through whole seconds.
    parser.timeZone = TimeZone.getTimeZone("UTC")                                        // MySQL can return UTC without a trailing Z.
    val time = runCatching { parser.parse(value.take(19)) }.getOrNull()                  // Ignore fractions and suffix.
    if (time == null) return value.take(16).replace('T', ' ')                            // Keep unexpected dates readable.
    val pattern = if (showDate) "d MMM yyyy, HH:mm" else "HH:mm"                         // Include dates in the review archive.
    return SimpleDateFormat(pattern, Locale.getDefault()).format(time)                   // Display in the phone time zone.
}                                                                                        // End timestamp conversion.
