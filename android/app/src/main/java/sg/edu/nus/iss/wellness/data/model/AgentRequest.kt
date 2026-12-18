package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class AgentRequest(                     // Author: ryan. Daily targets and one-time permission.
    val goal: String,                        // Sleep, exercise or both.
    val sleepTarget: Double,                 // Requested hours per day.
    val exerciseTarget: Int,                 // Requested minutes per day.
    val allowSave: Boolean                   // One review only, off by default.
)                                            // End AgentRequest.
