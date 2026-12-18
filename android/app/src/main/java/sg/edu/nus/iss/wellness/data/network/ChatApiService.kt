package sg.edu.nus.iss.wellness.data.network                                            // Retrofit and HTTP endpoints.

import retrofit2.http.Body                                                              // Retrofit @Body annotation.
import retrofit2.http.GET                                                               // Retrofit @GET annotation.
import retrofit2.http.Header                                                            // Retrofit @Header annotation.
import retrofit2.http.POST                                                              // Retrofit @POST annotation.
import sg.edu.nus.iss.wellness.data.model.ChatMessage                                   // ChatMessage data.
import sg.edu.nus.iss.wellness.data.model.ChatRequest                                   // ChatRequest data.

interface ChatApiService {                                                              // Author: ryan. Routes for chat operations.

    @GET("api/chat")                                                                    // Load saved exchanges.
    suspend fun getHistory(@Header("Authorization") token: String): List<ChatMessage>   // Send the JWT with this request.

    @POST("api/chat")                                                                   // Ask wellness assistant.
    suspend fun sendMessage(                                                            // sendMessage accepts the following inputs.
        @Header("Authorization") token: String,                                         // Send the JWT with this request.
        @Body request: ChatRequest                                                      // Body formatted as JSON.
    ): ChatMessage                                                                      // Convert the JSON response.
}                                                                                       // End ChatApiService.
