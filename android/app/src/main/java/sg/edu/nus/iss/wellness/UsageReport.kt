package sg.edu.nus.iss.wellness                                                               // Author: ryan. Share device usage across both screens.

import android.app.AppOpsManager                                                              // Check the special permission without prompting the user.
import android.app.usage.UsageEvents.Event                                                    // Reuse one Android event while scanning the history.
import android.app.usage.UsageStatsManager                                                    // Read screen events from this device.
import android.content.Context                                                                // Obtain services for the current app.
import android.os.Build                                                                       // Screen events require Android 9.
import android.os.PowerManager                                                                // Check whether a session is still active.
import android.os.SystemClock                                                                 // Locate the last restart.
import androidx.annotation.RequiresApi                                                        // Guard calls unavailable on older versions.
import androidx.annotation.WorkerThread                                                       // Both activities read usage away from the UI thread.
import java.time.Instant                                                                      // Convert device timestamps to local dates.
import java.time.ZoneId                                                                       // Use the phone's current time zone.
import java.time.format.DateTimeFormatter                                                     // Format a readable weekday and date.

object UsageReport {                                                                          // Keep device history local and separate from the backend.
    @WorkerThread                                                                             // A week of Android events can take time to process.
    fun read(context: Context): List<Pair<String, Long?>>? {                                  // Return today first, or null if access is unavailable.
        if (Build.VERSION.SDK_INT < 28) return null                                           // Older phones still support the rest of the app.
        return try {                                                                          // Access may be revoked while a read is in progress.
            val ops = context.getSystemService(AppOpsManager::class.java) ?: return null      // Check this app's permission.
            val mode = ops.checkOpNoThrow(                                                    // Reading the current setting never opens a permission prompt.
                AppOpsManager.OPSTR_GET_USAGE_STATS,                                          // Check usage access only.
                context.applicationInfo.uid, context.packageName                              // Identify this app.
            )                                                                                 // Android returns the current usage access mode.
            if (mode == AppOpsManager.MODE_ALLOWED) readDays(context) else null               // Only query a permitted device.
        } catch (_: SecurityException) {                                                      // The user or device policy blocked access.
            null                                                                              // Let the caller offer usage settings.
        }                                                                                     // End permission check.
    }                                                                                         // End read.

    @RequiresApi(28)                                                                          // Interactive screen events are available from Android 9.
    private fun readDays(context: Context): List<Pair<String, Long?>>? {                      // Read seven local calendar days.
        val now = System.currentTimeMillis()                                                  // Use a common cutoff for the query and the chart.
        val zone = ZoneId.systemDefault()                                                     // Match the phone's date even when travelling.
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()                      // Find the current calendar day.
        val dates = (6L downTo 0L).map { today.minusDays(it) }                                // Build time boundaries from oldest to newest.
        val starts = dates.map { it.atStartOfDay(zone).toInstant().toEpochMilli() }           // Respect changes in day length.
        val log = ScreenTimeLog(starts + now)                                                 // Split sessions that cross midnight.
        val since = dates.first().minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()  // Include overnight use.
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return null    // Device usage service.
        val events = usage.queryEvents(since, now) ?: return null                             // Some devices withhold history while locked.
        val event = Event()                                                                   // Avoid allocating an object for every event.
        val boot = now - SystemClock.elapsedRealtime()                                        // Estimate the current boot time.
        var beforeBoot = true                                                                 // Discard any session left open across a restart.
        while (events.hasNextEvent()) {                                                       // Process events in time order.
            events.getNextEvent(event)                                                        // Read only the event type and timestamp below.
            if (beforeBoot && event.timeStamp >= boot) {                                      // Cross the most recent boot boundary once.
                log.restart()                                                                 // Forget unfinished sessions from the previous boot.
                beforeBoot = false                                                            // Subsequent events belong to this boot.
            }                                                                                 // End boot boundary check.
            when (event.eventType) {                                                          // Ignore app names and unrelated usage events.
                Event.SCREEN_INTERACTIVE -> log.screenOn(event.timeStamp)                     // Start an interactive interval.
                Event.SCREEN_NON_INTERACTIVE -> log.screenOff(event.timeStamp)                // Add the completed interval.
                else -> if (Build.VERSION.SDK_INT >= 29) {                                    // Android 10 also records device restarts.
                    if (event.eventType == Event.DEVICE_SHUTDOWN) {                           // The device powered off.
                        log.screenOff(event.timeStamp)                                        // Finish this screen interval.
                    }                                                                         // End shutdown handling.
                    if (event.eventType == Event.DEVICE_STARTUP) log.restart()                // Skip time spent powered off.
                }                                                                             // End restart handling.
            }                                                                                 // End event selection.
        }                                                                                     // End history scan.
        val power = context.getSystemService(PowerManager::class.java) ?: return null         // Check current screen state.
        if (!beforeBoot && power.isInteractive) log.screenOff(now)                            // Count the current session up to this instant.
        val format = DateTimeFormatter.ofPattern("EEE, d MMM")                                // The chart uses the weekday before the comma.
        return dates.mapIndexed { i, date ->                                                  // Pair the readings with their dates.
            date.format(format) to log.totals[i]                                              // Hold missing values as null.
        }.asReversed()                                                                        // Show today first.
    }                                                                                         // End readDays.
}                                                                                             // End UsageReport.
