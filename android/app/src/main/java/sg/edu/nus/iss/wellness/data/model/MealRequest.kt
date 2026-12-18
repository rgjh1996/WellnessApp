package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class MealRequest(                      // Author: ryan. Only the confirmed details go into MySQL.
    val date: String,                        // Calendar date in yyyy-MM-dd format.
    val name: String,                        // Meal name and portion.
    val calories: Int                        // Estimated or confirmed kilocalories.
)                                            // End MealRequest.
