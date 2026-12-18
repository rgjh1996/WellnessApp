package sg.edu.nus.iss.wellness                                                // Daily totals for the dashboard.

import sg.edu.nus.iss.wellness.data.model.Meal                                 // Confirmed meal entries.
import sg.edu.nus.iss.wellness.data.model.WellnessRecord                       // Saved wellness logs.

data class DaySummary(                                                         // Author ryan. A missing value means that the day has no reading.
    val sleep: Float?,                                                         // Longest recorded sleep in hours.
    val exercise: Float?,                                                      // Total exercise in minutes.
    val calories: Float?,                                                      // Total confirmed calories.
    val screen: Float?                                                         // Local phone usage in minutes.
) {                                                                            // Keep these calculations independent of the UI.
    companion object {                                                         // Construct the week from the API and phone.
        fun week(                                                              // Use the same sleep and exercise rules as WellnessTools.cs.
            dates: List<String>, records: List<WellnessRecord>,                // One date list and its logs.
            meals: List<Meal>, usage: List<Long?>                              // Meals and phone readings, oldest first.
        ): List<DaySummary> {                                                  // Return exactly one summary for each requested date.
            val logs = records.groupBy { it.date }                             // Collect all activity entries per day.
            val food = meals.groupBy { it.date }                               // Keep meals on their recorded dates.
            return dates.mapIndexed { i, date ->                               // Skip entries outside the visible range.
                val entries = logs[date].orEmpty()                             // A date may have separate sleep and activity entries.
                val hours = entries.mapNotNull { it.sleepHours }               // Skip activities with no sleep reading.
                val minutes = entries.mapNotNull { it.exerciseMinutes }        // Retain explicit rest days.
                DaySummary(                                                    // Preserve gaps so each average uses its own logged days.
                    hours.maxOrNull()?.toFloat(),                              // Count the longest sleep reading once.
                    if (minutes.isEmpty()) null else minutes.sum().toFloat(),  // Add only logged minutes.
                    food[date]?.sumOf { it.calories }?.toFloat(),              // Include only saved meals.
                    usage.getOrNull(i)?.let { (it / 60_000L).toFloat() }       // Convert device milliseconds to whole minutes.
                )                                                              // End daily totals.
            }                                                                  // End date mapping.
        }                                                                      // End calculation.
    }                                                                          // End helper.
}                                                                              // End summary.
