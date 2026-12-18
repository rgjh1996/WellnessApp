package sg.edu.nus.iss.wellness                                      // Wellness app.

internal class ScreenTimeLog(private val boundaries: List<Long>) {   // Author: ryan. The final boundary is the time we refreshed.
    val totals = MutableList<Long?>(boundaries.size - 1) { null }    // A missing observation is different from zero minutes.
    private var start: Long? = null                                  // Keep at most one open screen session.

    fun screenOn(time: Long) {                                       // Android reports that the screen became interactive.
        if (start == null) start = time                              // Repeated events must not restart the same interval.
    }                                                                // Wait for a matching end.

    fun screenOff(time: Long) {                                      // Close the session on screen-off, shutdown or refresh.
        val from = start ?: return                                   // Never invent a start time for an unmatched event.
        start = null                                                 // Do not count this session twice.
        for (i in totals.indices) {                                  // A session can extend past midnight.
            val beginning = maxOf(from, boundaries[i])               // Clip to the start of the local day.
            val end = minOf(time, boundaries[i + 1])                 // Clip to the next midnight or the refresh time.
            if (end > beginning) {                                   // Only add time inside this day.
                totals[i] = (totals[i] ?: 0L) + (end - beginning)    // Keep milliseconds until display time.
            }                                                        // Skip days outside the interval.
        }                                                            // Finish splitting this interval.
    }                                                                // Wait for the next session.

    fun restart() {                                                  // A reboot can follow an unexpected power loss.
        start = null                                                 // Drop an unclosed session rather than treating downtime as screen use.
    }                                                                // Start the new boot with no assumptions.
}                                                                    // End of the local duration calculator.
