using Microsoft.EntityFrameworkCore;                                                    // Group the signed-in user's records in MySQL.
using WellnessApi.Data;                                                                 // Share the request's database context.
using WellnessApi.Models;                                                               // Save recommendations separately from wellness logs.
namespace WellnessApi.Services;                                                         // Only this tool set can access data on the agent's behalf.

public record Reading(string Name, string Unit, double Target, double[] Days)           // Author: ryan. One value per logged day.
{                                                                                       // Compare recorded days with the chosen target.
    public string Count => Days.Length == 1                                             // Use this label in the tool trace.
        ? "1 logged day" : $"{Days.Length} logged days";                                // Handle singular and plural.
    public bool Below => Days.Length > 0 && Days.Average() < Target;                    // Missing dates never count as zero.
    public string Describe()                                                            // Share the same measurements with the app and AI.
    {                                                                                   // Format with a consistent unit and a visible sample size.
        if (Days.Length == 0) return $"{Name}: no records in the last seven days.";     // The average is unknown.
        var status = Below ? "below target" : "target met";                             // Compare the average, not a single record.
        return $"{Name}: {Days.Average():0.##} {Unit}/day over {Count}. " +             // Daily mean.
            $"Goal {Target:0.##} {Unit}/day, {status}.";                                // Keep the comparison grounded in the user's choice.
    }                                                                                   // No model-generated numbers.
}                                                                                       // End of the daily reading.

public class WellnessTools(WellnessDbContext db, int owner, DateOnly today,             // Keep all reads scoped to the current profile.
    Func<CancellationToken, Task<bool>> stillSignedIn)                                  // Author: ryan. One review, one account.
{                                                                                       // The controller supplies the verified owner.
    private IQueryable<WellnessRecord> Week()                                           // Use the same calendar window for both measurements.
    {                                                                                   // Six preceding dates plus today.
        var start = today.AddDays(-6);                                                  // Date boundaries follow the backend's local clock.
        return db.Records.Where(r => r.ProfileId == owner && !r.Deleted &&              // Only visible records.
            r.Date >= start && r.Date <= today);                                        // Use the inclusive seven-day window.
    }                                                                                   // This query runs only when a history tool is selected.

    public async Task<Reading> GetSleepHistory(double target, CancellationToken ct)     // Retrieve daily sleep hours.
    {                                                                                   // Exercise entries may repeat the same night's sleep.
        var days = await Week().Where(r => r.SleepHours != null)                        // Skip exercise-only entries before grouping.
            .GroupBy(r => r.Date)                                                       // Count only dates with a sleep reading.
            .Select(g => g.Max(r => r.SleepHours!.Value))                               // Count the longest sleep entry once.
            .ToArrayAsync(ct);                                                          // Load one value for each logged day.
        return new Reading("Sleep", "h", target, days);                                 // Return only measured values.
    }                                                                                   // End sleep tool.

    public async Task<Reading> GetExerciseHistory(int target, CancellationToken ct)     // Retrieve active minutes.
    {                                                                                   // Several activities can be recorded on the same day.
        var days = await Week().Where(r => r.ExerciseMinutes != null)                   // Include logged rest days but skip sleep-only entries.
            .GroupBy(r => r.Date)                                                       // Keep the exercise sample independent of sleep.
            .Select(g => g.Sum(r => (double)r.ExerciseMinutes!.Value))                  // Add every activity on that date.
            .ToArrayAsync(ct);                                                          // One value per day with exercise data.
        return new Reading("Exercise", "min", target, days);                            // Exclude days without entries.
    }                                                                                   // End exercise tool.

    public async Task<string> GetPreviousSuggestion(string goal, CancellationToken ct)  // Help avoid repeated suggestions.
    {                                                                                   // Retrieve only the safe tip key for this account and goal.
        return await db.Recommendations                                                 // Look up earlier advice.
            .Where(r => r.ProfileId == owner && r.Goal == goal)                         // Match the profile and goal.
            .OrderByDescending(r => r.Id).Select(r => r.Tip)                            // Read only the latest tip key.
            .FirstOrDefaultAsync(ct) ?? "none";                                         // Report an empty history to the planner.
    }                                                                                   // End previous suggestion tool.

    public async Task SaveRecommendation(                                               // The only tool that writes a row.
        string goal, string tip, string summary, CancellationToken ct)                  // Use the selected advice and facts.
    {                                                                                   // Only an authorised decision reaches this tool.
        if (!await stillSignedIn(ct)) throw new UnauthorizedAccessException();          // Stop if the session ended while Ollama ran.
        var item = new Recommendation                                                   // Keep the approved result.
        {                                                                               // Only the backend sets the owner.
            ProfileId = owner,                                                          // Use the authenticated profile.
            Goal = goal,                                                                // Keep the review's focus.
            Tip = tip,                                                                  // Save the key to help avoid repetition.
            Summary = summary                                                           // Include the measured averages and advice.
        };                                                                              // The profile's goals stay unchanged.
        db.Recommendations.Add(item);                                                   // Leave goals, settings and reminders unchanged.
        await db.SaveChangesAsync(ct);                                                  // Return success only after MySQL commits.
    }                                                                                   // End save tool.
}                                                                                       // End of the available tools.
