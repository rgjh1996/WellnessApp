package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class AgentResult(                      // Author: ryan. Outcome and actual tool calls.
    val summary: String,                     // Measured result and guidance.
    val steps: List<String>,                 // Tools the agent actually invoked.
    val saved: Boolean                       // True after a confirmed database write.
)                                            // End AgentResult.
