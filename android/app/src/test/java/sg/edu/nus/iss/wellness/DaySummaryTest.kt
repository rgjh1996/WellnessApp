package sg.edu.nus.iss.wellness                                                             // Match the dashboard summary calculator.

import org.junit.Assert.assertEquals                                                        // Compare the full list of daily metrics.
import org.junit.Test                                                                       // Run locally without a phone.
import sg.edu.nus.iss.wellness.data.model.Meal                                              // Create meals without a database.
import sg.edu.nus.iss.wellness.data.model.WellnessRecord                                    // Supply synthetic sleep and activity logs.

class DaySummaryTest {                                                                      // Author: ryan. Verify how dashboard values are grouped by day.
    @Test fun combineActivitiesAndMealsWithoutAddingSleepTwice() {                          // One day can have several entries.
        val date = "2026-12-17"                                                             // All records describe the same day.
        val logs = listOf(                                                                  // The longest sleep is neither the first nor last entry.
            WellnessRecord(1, date, 7.0, "Walk", 15, ""),                                   // First activity.
            WellnessRecord(2, date, 7.5, "Swim", 25, ""),                                   // Longest reported sleep.
            WellnessRecord(3, date, 6.0, "Yoga", 10, "")                                    // Final exercise session.
        )                                                                                   // End activity data.
        val meals = listOf(Meal(1, date, "Oats", 320), Meal(2, date, "Rice", 510))          // Two meal entries.
        val days = DaySummary.week(listOf(date), logs, meals, emptyList())                  // No usage permission.
        assertEquals(DaySummary(7.5f, 50f, 830f, null), days.single())                      // Sum minutes and calories only.
    }                                                                                       // End aggregation test.

    @Test fun keepSleepAndExerciseIndependent() {                                           // Either measurement can be missing on a logged day.
        val dates = listOf("2026-12-14", "2026-12-15", "2026-12-16", "2026-12-17")          // Four consecutive days.
        val logs = listOf(                                                                  // Include both zero and nonzero readings without the other metric.
            WellnessRecord(1, dates[0], 7.5, null, null, ""),                               // Morning sleep entry.
            WellnessRecord(2, dates[1], null, "Walk", 25, ""),                              // Exercise on another day.
            WellnessRecord(3, dates[2], null, "Rest", 0, ""),                               // Explicitly logged rest.
            WellnessRecord(4, dates[3], 0.0, null, null, "")                                // Explicitly logged sleepless night.
        )                                                                                   // End independent entries.
        val days = DaySummary.week(dates, logs, emptyList(), emptyList())                   // No meals or device data.
        assertEquals(listOf(7.5f, null, null, 0f), days.map { it.sleep })                   // No invented sleep days.
        assertEquals(listOf(null, 25f, 0f, null), days.map { it.exercise })                 // No invented rest days.
    }                                                                                       // End partial record test.

    @Test fun groupSeparateEntriesOnTheSameDay() {                                          // Log sleep before two workouts.
        val date = "2026-12-17"                                                             // Same date for every entry.
        val logs = listOf(                                                                  // Match the API order, newest first.
            WellnessRecord(3, date, null, "Swim", 30, ""),                                  // Evening.
            WellnessRecord(2, date, null, "Walk", 15, ""),                                  // Lunchtime.
            WellnessRecord(1, date, 8.0, null, null, "")                                    // Morning.
        )                                                                                   // End independent entries.
        val day = DaySummary.week(listOf(date), logs, emptyList(), emptyList()).single()    // Combine the day.
        assertEquals(DaySummary(8f, 45f, null, null), day)                                  // Sleep once and include both activities.
    }                                                                                       // End combined day test.

    @Test fun distinguishRecordedZerosFromMissingData() {                                   // Empty charts should show gaps.
        val dates = listOf("2026-12-16", "2026-12-17")                                      // Only the first date has readings.
        val logs = listOf(WellnessRecord(1, dates.first(), 0.0, "Rest", 0, ""))             // Explicit zero values.
        val meals = listOf(Meal(1, dates.first(), "Water", 0))                              // Zero calories were logged.
        val days = DaySummary.week(dates, logs, meals, listOf(0L, null))                    // Compare known and unknown usage.
        assertEquals(DaySummary(0f, 0f, 0f, 0f), days.first())                              // Preserve all reported zeros.
        assertEquals(DaySummary(null, null, null, null), days.last())                       // Keep missing metrics absent.
    }                                                                                       // End empty day test.

    @Test fun respectBothWeekBoundariesAcrossNewYear() {                                    // Exclude data outside the requested dates.
        val dates = listOf("2026-12-29", "2026-12-30", "2026-12-31",                        // End of the old year.
            "2027-01-01", "2027-01-02", "2027-01-03", "2027-01-04")                         // Beginning of the new year.
        val logs = listOf(                                                                  // The API can return newest records first.
            WellnessRecord(3, dates.last(), 8.0, "Run", 40, ""),                            // Include the final day.
            WellnessRecord(2, dates.first(), 6.5, "Walk", 20, ""),                          // Include the first day.
            WellnessRecord(1, "2026-12-28", 9.0, "Cycle", 60, "")                           // Ignore the day before the week.
        )                                                                                   // End records spanning the boundary.
        val meals = listOf(                                                                 // Meals on separate dates.
            Meal(1, "2027-01-01", "Soup", 240),                                             // First day.
            Meal(2, "2027-01-05", "Pasta", 620)                                             // Later in the week.
        )                                                                                   // End sample meals.
        val days = DaySummary.week(dates, logs, meals, emptyList())                         // Produce one entry per requested date.
        assertEquals(7, days.size)                                                          // Outside records must not create extra days.
        assertEquals(DaySummary(6.5f, 20f, null, null), days.first())                       // First date follows the requested order.
        assertEquals(DaySummary(null, null, 240f, null), days[3])                           // Meal data can stand alone.
        assertEquals(DaySummary(8f, 40f, null, null), days.last())                          // End date stays inclusive.
    }                                                                                       // End week boundary test.

    @Test fun convertUsageToWholeMinutesWithoutShiftingMissingDays() {                      // Android reports milliseconds.
        val dates = listOf("2028-02-27", "2028-02-28", "2028-02-29", "2028-03-01")          // Include leap day.
        val usage = listOf(59_999L, null, 120_001L)                                         // Last day has no matching usage entry.
        val days = DaySummary.week(dates, emptyList(), emptyList(), usage)                  // No other wellness data.
        assertEquals(listOf(0f, null, 2f, null), days.map { it.screen })                    // Drop partial minutes and keep gaps.
    }                                                                                       // End usage conversion test.

    @Test fun ignoreUsageOutsideAnEmptyDateRange() {                                        // No date means no place to display a reading.
        val days = DaySummary.week(emptyList(), emptyList(), emptyList(), listOf(60_000L))  // Extra usage entry.
        assertEquals(emptyList<DaySummary>(), days)                                         // Do not invent a date from a usage value.
    }                                                                                       // End empty range test.
}                                                                                           // End dashboard summary tests.
