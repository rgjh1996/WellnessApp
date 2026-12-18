package sg.edu.nus.iss.wellness.data.network              // Retrofit and HTTP endpoints.

import retrofit2.http.Body                                // Retrofit @Body annotation.
import retrofit2.http.GET                                 // Retrofit @GET annotation.
import retrofit2.http.Header                              // Retrofit @Header annotation.
import retrofit2.http.POST                                // Retrofit @POST annotation.
import sg.edu.nus.iss.wellness.data.model.AgentRequest    // AgentRequest data.
import sg.edu.nus.iss.wellness.data.model.AgentResult     // AgentResult data.
import sg.edu.nus.iss.wellness.data.model.Recommendation  // Recommendation data.

interface AgentApiService {                               // Author: ryan. Routes for agent operations.

    @POST("api/agent/analyse")                            // Run one review with explicit save permission.
    suspend fun analyse(                                  // analyse accepts the following inputs.
        @Header("Authorization") token: String,           // Send the JWT with this request.
        @Body task: AgentRequest                          // Targets and consent for this review.
    ): AgentResult                                        // Convert the JSON response.

    @GET("api/agent/recommendations")                     // Read this user's saved suggestions.
    suspend fun getRecommendations(                       // Load the recommendation history.
        @Header("Authorization") token: String            // Identify this session.
    ): List<Recommendation>                               // Return the saved suggestions.
}                                                         // End AgentApiService.
