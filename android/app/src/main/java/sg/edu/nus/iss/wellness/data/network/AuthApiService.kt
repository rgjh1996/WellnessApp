package sg.edu.nus.iss.wellness.data.network                           // Retrofit and HTTP endpoints.

import retrofit2.http.Body                                             // Retrofit @Body annotation.
import retrofit2.http.GET                                              // Retrofit @GET annotation.
import retrofit2.http.Header                                           // Retrofit @Header annotation.
import retrofit2.http.POST                                             // Retrofit @POST annotation.
import sg.edu.nus.iss.wellness.data.model.Health                       // Health data.
import sg.edu.nus.iss.wellness.data.model.LoginRequest                 // LoginRequest data.
import sg.edu.nus.iss.wellness.data.model.LoginResponse                // LoginResponse data.

interface AuthApiService {                                             // Author: ryan. Routes for auth operations.

    @GET("api/health")                                                 // No token or login data is sent.
    suspend fun health(): Health                                       // Public connection check.

    @POST("api/auth/login")                                            // Validate login through backend.
    suspend fun login(@Body request: LoginRequest): LoginResponse      // Body formatted as JSON.

    @POST("api/auth/logout")                                           // Revoke session.
    suspend fun logout(@Header("Authorization") token: String): Unit   // Send the JWT with this request.
}                                                                      // End AuthApiService.
