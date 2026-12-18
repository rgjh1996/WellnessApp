package sg.edu.nus.iss.wellness.data.network                                               // Retrofit and HTTP endpoints.

import retrofit2.http.Body                                                                 // Retrofit @Body annotation.
import retrofit2.http.DELETE                                                               // Retrofit @DELETE annotation.
import retrofit2.http.GET                                                                  // Retrofit @GET annotation.
import retrofit2.http.Header                                                               // Retrofit @Header annotation.
import retrofit2.http.POST                                                                 // Retrofit @POST annotation.
import retrofit2.http.PUT                                                                  // Retrofit @PUT annotation.
import retrofit2.http.Path                                                                 // Retrofit @Path annotation.
import sg.edu.nus.iss.wellness.data.model.RecordRequest                                    // RecordRequest data.
import sg.edu.nus.iss.wellness.data.model.WellnessRecord                                   // WellnessRecord data.

interface RecordApiService {                                                               // Author: ryan. Routes for record operations.

    @GET("api/records")                                                                    // Load saved wellness records.
    suspend fun getRecords(@Header("Authorization") token: String): List<WellnessRecord>   // Send the JWT with this request.

    @POST("api/records")                                                                   // Create record.
    suspend fun createRecord(                                                              // createRecord accepts the following inputs.
        @Header("Authorization") token: String,                                            // Send the JWT with this request.
        @Body request: RecordRequest                                                       // Body formatted as JSON.
    ): WellnessRecord                                                                      // Convert the JSON response.

    @PUT("api/records/{id}")                                                               // Update selected record.
    suspend fun updateRecord(                                                              // updateRecord accepts the following inputs.
        @Header("Authorization") token: String,                                            // Send the JWT with this request.
        @Path("id") id: Int,                                                               // Select the saved entry.
        @Body request: RecordRequest                                                       // Body formatted as JSON.
    ): WellnessRecord                                                                      // Convert the JSON response.

    @DELETE("api/records/{id}")                                                            // Delete selected record.
    suspend fun deleteRecord(                                                              // deleteRecord accepts the following inputs.
        @Header("Authorization") token: String,                                            // Send the JWT with this request.
        @Path("id") id: Int                                                                // Select the saved entry.
    ): Unit                                                                                // No body on success.
}                                                                                          // End RecordApiService.
