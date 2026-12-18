package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class Recommendation(                   // Author: ryan. A previously saved suggestion.
    val id: Int,                             // Server-assigned identifier.
    val goal: String,                        // Sleep, exercise or both.
    val summary: String,                     // Measured result and guidance.
    val createdAt: String                    // UTC time on the server.
)                                            // End Recommendation.
