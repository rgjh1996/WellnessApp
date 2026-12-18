package sg.edu.nus.iss.wellness.data.repository                                     // Operations used by the activities.

import sg.edu.nus.iss.wellness.data.model.AgentRequest                              // AgentRequest data.
import sg.edu.nus.iss.wellness.data.model.AgentResult                               // AgentResult data.
import sg.edu.nus.iss.wellness.data.model.Recommendation                            // Recommendation data.
import sg.edu.nus.iss.wellness.data.network.AgentApiService                         // Calls to the backend.
import sg.edu.nus.iss.wellness.data.network.apiCall                                 // Return a Result for the screen.

class AgentRepository(private val api: AgentApiService) {                           // Author: ryan. Follow the course repository pattern.

    suspend fun analyse(token: String, task: AgentRequest): Result<AgentResult> =   // Run one review with explicit save permission.
        apiCall { api.analyse(token, task) }                                        // Check the selected goal on the server.

    suspend fun getRecommendations(token: String): Result<List<Recommendation>> =   // Read this user's saved suggestions.
        apiCall { api.getRecommendations(token) }                                   // Use the shared error handling.
}                                                                                   // End AgentRepository.
