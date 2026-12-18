package sg.edu.nus.iss.wellness.data.model  // Kotlin data shared with the API.

data class WellnessRecord(                  // Author: ryan. saved record.
    val id: Int,                            // Server-assigned identifier.
    val date: String,                       // Calendar date in yyyy-MM-dd format.
    val sleepHours: Double?,                // Missing sleep is different from zero hours.
    val activity: String?,                  // Name or Rest when exercise is logged.
    val exerciseMinutes: Int?,              // Null if exercise was left blank.
    val notes: String                       // Optional details.
)                                           // End WellnessRecord.
