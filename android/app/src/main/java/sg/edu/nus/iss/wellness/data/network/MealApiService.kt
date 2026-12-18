package sg.edu.nus.iss.wellness.data.network             // Retrofit and HTTP endpoints.

import retrofit2.http.Body                               // Retrofit @Body annotation.
import retrofit2.http.DELETE                             // Retrofit @DELETE annotation.
import retrofit2.http.GET                                // Retrofit @GET annotation.
import retrofit2.http.Header                             // Retrofit @Header annotation.
import retrofit2.http.POST                               // Retrofit @POST annotation.
import retrofit2.http.Path                               // Retrofit @Path annotation.
import retrofit2.http.Query                              // Retrofit @Query annotation.
import sg.edu.nus.iss.wellness.data.model.Meal           // Meal data.
import sg.edu.nus.iss.wellness.data.model.MealEstimate   // MealEstimate data.
import sg.edu.nus.iss.wellness.data.model.MealRequest    // MealRequest data.
import sg.edu.nus.iss.wellness.data.model.PhotoRequest   // PhotoRequest data.

interface MealApiService {                               // Author: ryan. Routes for meal operations.

    @GET("api/meals")                                    // Seven days starting at the supplied date.
    suspend fun getMeals(                                // getMeals accepts the following inputs.
        @Header("Authorization") token: String,          // Send the JWT with this request.
        @Query("from") from: String                      // First day of the week.
    ): List<Meal>                                        // Convert the JSON response.

    @POST("api/meals")                                   // Save the reviewed meal.
    suspend fun addMeal(                                 // addMeal accepts the following inputs.
        @Header("Authorization") token: String,          // Send the JWT with this request.
        @Body request: MealRequest                       // Body formatted as JSON.
    ): Meal                                              // Convert the JSON response.

    @DELETE("api/meals/{id}")                            // Remove an entry owned by this user.
    suspend fun deleteMeal(                              // deleteMeal accepts the following inputs.
        @Header("Authorization") token: String,          // Send the JWT with this request.
        @Path("id") id: Int                              // Select the saved entry.
    ): Unit                                              // No body on success.

    @POST("api/meals/estimate")                          // Estimate without saving a meal.
    suspend fun estimateMeal(                            // estimateMeal accepts the following inputs.
        @Header("Authorization") token: String,          // Send the JWT with this request.
        @Body request: PhotoRequest                      // Body formatted as JSON.
    ): MealEstimate                                      // Convert the JSON response.
}                                                        // End MealApiService.
