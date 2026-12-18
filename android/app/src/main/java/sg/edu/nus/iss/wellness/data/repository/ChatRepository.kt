package sg.edu.nus.iss.wellness.data.repository                                           // Operations used by the activities.

import sg.edu.nus.iss.wellness.data.model.ChatMessage                                     // ChatMessage data.
import sg.edu.nus.iss.wellness.data.model.ChatRequest                                     // ChatRequest data.
import sg.edu.nus.iss.wellness.data.network.ChatApiService                                // Calls to the backend.
import sg.edu.nus.iss.wellness.data.network.apiCall                                       // Return a Result for the screen.

class ChatRepository(private val api: ChatApiService) {                                   // Author: ryan. Follow the course repository pattern.

    suspend fun getHistory(token: String): Result<List<ChatMessage>> =                    // Load saved exchanges.
        apiCall { api.getHistory(token) }                                                 // Use the shared error handling.

    suspend fun sendMessage(token: String, request: ChatRequest): Result<ChatMessage> =   // Ask wellness assistant.
        apiCall { api.sendMessage(token, request) }                                       // Use the shared error handling.
}                                                                                         // End ChatRepository.
