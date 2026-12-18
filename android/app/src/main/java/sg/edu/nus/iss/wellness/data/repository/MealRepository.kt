package sg.edu.nus.iss.wellness.data.repository                                              // Operations used by the activities.

import sg.edu.nus.iss.wellness.data.model.Meal                                               // Meal data.
import sg.edu.nus.iss.wellness.data.model.MealEstimate                                       // MealEstimate data.
import sg.edu.nus.iss.wellness.data.model.MealRequest                                        // MealRequest data.
import sg.edu.nus.iss.wellness.data.model.PhotoRequest                                       // PhotoRequest data.
import sg.edu.nus.iss.wellness.data.network.MealApiService                                   // Calls to the backend.
import sg.edu.nus.iss.wellness.data.network.apiCall                                          // Return a Result for the screen.

class MealRepository(private val api: MealApiService) {                                      // Author: ryan. Follow the course repository pattern.

    suspend fun getMeals(token: String, from: String): Result<List<Meal>> =                  // Seven days starting at the supplied date.
        apiCall { api.getMeals(token, from) }                                                // Use the shared error handling.

    suspend fun addMeal(token: String, request: MealRequest): Result<Meal> =                 // Save the reviewed meal.
        apiCall { api.addMeal(token, request) }                                              // Use the shared error handling.

    suspend fun deleteMeal(token: String, id: Int): Result<Unit> =                           // Remove an entry owned by this user.
        apiCall { api.deleteMeal(token, id) }                                                // Use the shared error handling.

    suspend fun estimateMeal(token: String, request: PhotoRequest): Result<MealEstimate> =   // Estimate without saving a meal.
        apiCall { api.estimateMeal(token, request) }                                         // Use the shared error handling.
}                                                                                            // End MealRepository.
