package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class ChatMessage(                      // Author: ryan. saved exchange.
    val id: Int,                             // Server-assigned identifier.
    val question: String,                    // Question stored in chat history.
    val reply: String,                       // Answer returned by the assistant.
    val createdAt: String                    // UTC time on the server.
)                                            // End ChatMessage.
