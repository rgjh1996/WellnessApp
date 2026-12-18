package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class MealEstimate(                     // Author: ryan. Let the user correct the estimate before saving.
    val name: String,                        // Meal name and portion.
    val calories: Int                        // Estimated or confirmed kilocalories.
)                                            // End MealEstimate.
