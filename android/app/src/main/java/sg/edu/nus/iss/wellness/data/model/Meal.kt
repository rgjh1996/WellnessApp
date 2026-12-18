package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class Meal(                             // Author: ryan. A saved meal in the weekly log.
    val id: Int,                             // Server-assigned identifier.
    val date: String,                        // Calendar date in yyyy-MM-dd format.
    val name: String,                        // Meal name and portion.
    val calories: Int                        // Estimated or confirmed kilocalories.
)                                            // End Meal.
