using System.Text.Json;                                                                   // Read the structured selection returned by Ollama.
using WellnessApi.DTOs;                                                                   // Use the validated goal, targets and permission.
namespace WellnessApi.Services;                                                           // Keep planning separate from the database tools.

public record Review(string Summary, List<string> Steps, bool Saved);                     // Author: ryan. Explain the outcome in Android.

public class WellnessAgent(HttpClient client, IConfiguration config)                      // Author: ryan. Ask the model for one step at a time.
{                                                                                         // The model selects from approved tools and tips.
    private static readonly Dictionary<string, string> Advice = new()                     // General wellness guidance only.
    {                                                                                     // Keep the suggestions practical and non-medical.
        ["WindDown"] =                                                                    // An evening suggestion for a sleep shortfall.
            "Try a short, quiet wind-down before bed and see how it feels tomorrow.",     // Offer a simple change.
        ["WakeTime"] =                                                                    // An alternative sleep suggestion.
            "Choose a steady wake-up time and plan your evening " +                       // Encourage a regular routine.
            "around your sleep goal.",                                                    // Refer to the selected goal.
        ["WalkBreak"] =                                                                   // A suggestion for an exercise shortfall.
            "If comfortable, try a short walk during a break and log the minutes.",       // Keep activity optional.
        ["PlanActivity"] =                                                                // An alternative exercise suggestion.
            "Choose an activity you enjoy and set aside a convenient time for it.",       // Leave the activity to the user.
        ["KeepRoutine"] =                                                                 // The measured goals were met.
            "Your logged average meets your goal. Keep the routine that works for you.",  // No change needed.
        ["LogData"] =                                                                     // At least one requested measurement is missing.
            "Log the missing measurement and try again. " +                               // Ask for data before reviewing progress.
            "Missing days are left out of the average."                                   // Explain the rule for absent values.
    };                                                                                    // Never display an arbitrary model response.

    public async Task<Review> Analyse(                                                    // Review a user-selected goal.
        AgentRequest goal, WellnessTools tools, CancellationToken ct)                     // Limit the run to permitted tools.
    {                                                                                     // Keep all observations local to this request.
        Reading? sleep = null;                                                            // No sleep data has been requested yet.
        Reading? exercise = null;                                                         // The agent may choose to start with activity.
        string? previous = null;                                                          // The agent can ask for earlier advice when useful.
        var steps = new List<string>();                                                   // Show actual calls, without private reasoning.

        for (int turn = 0; turn < 4; turn++)                                              // At most three different reads and a final decision.
        {                                                                                 // Recalculate the allowed choices after each result.
            var choices = new List<string>();                                             // Only expose tools relevant to the selected goal.
            if (sleep == null && goal.Goal != "exercise")                                 // Check sleep only when requested.
                choices.Add("GetSleepHistory");                                           // Offer a single sleep lookup.
            if (exercise == null && goal.Goal != "sleep")                                 // The combined goal needs both metrics.
                choices.Add("GetExerciseHistory");                                        // Offer a single exercise lookup.
            bool measured = choices.Count == 0;                                           // Require all requested measurements.
            bool gap = sleep?.Below == true || exercise?.Below == true;                   // A missing day is never a shortfall.
            bool maySave = measured && gap && goal.AllowSave;                             // Consent alone cannot authorise an ungrounded suggestion.
            if (previous == null && (!measured || gap))                                   // Earlier advice may help with a shortfall.
                choices.Add("GetPreviousSuggestion");                                     // Offer this lookup only once.
            if (measured)                                                                 // Offer actions allowed by the evidence.
            {                                                                             // Offer advice for observed gaps only.
                var tips = new List<string>();                                            // Safe options for this review.
                if (sleep?.Below == true)                                                 // Sleep falls below the goal.
                    tips.AddRange(["WindDown", "WakeTime"]);                              // Offer sleep suggestions.
                if (exercise?.Below == true)                                              // Exercise falls below the goal.
                    tips.AddRange(["WalkBreak", "PlanActivity"]);                         // Offer activity suggestions.
                bool missing = sleep?.Days.Length == 0 || exercise?.Days.Length == 0;     // Only a requested but empty history counts as missing.
                if (!gap) tips.Add(missing ? "LogData" : "KeepRoutine");                  // A combined goal requires both averages to report success.
                foreach (var tip in tips)                                                 // A choice binds the action to one approved suggestion.
                {                                                                         // The no-write alternative is always available.
                    if (maySave) choices.Add("SaveRecommendation:" + tip);                // Permit just this suggestion.
                    choices.Add("Finish:" + tip);                                         // End without writing anything.
                }                                                                         // End safe advice options.
            }                                                                             // End of decision boundaries.

            var facts = new[] { sleep?.Describe(), exercise?.Describe() }                 // Collect measured data.
                .OfType<string>();                                                        // Skip histories that have not been read.
            string evidence = string.Join("\n", facts);                                   // No names, notes, credentials or profile identifiers.
            var choice = await Decide(goal, evidence, previous, choices, ct);             // Re-plan using the latest result.
            switch (choice)                                                               // The server dispatches only a validated choice.
            {                                                                             // Each lookup informs the next decision.
                case "GetSleepHistory":                                                   // The agent requested sleep data.
                    sleep = await tools.GetSleepHistory(goal.SleepTarget, ct);            // Read the current account's week.
                    steps.Add(choice + " · " + sleep.Count);                              // Trace the actual lookup.
                    break;                                                                // Let the model decide again.
                case "GetExerciseHistory":                                                // The agent requested movement data.
                    exercise = await tools.GetExerciseHistory(goal.ExerciseTarget, ct);   // Sum activity by date.
                    steps.Add(choice + " · " + exercise.Count);                           // Trace the actual lookup.
                    break;                                                                // Re-plan with the additional information.
                case "GetPreviousSuggestion":                                             // An optional search for earlier advice.
                    previous = await tools.GetPreviousSuggestion(goal.Goal, ct);          // Only the same goal and owner.
                    steps.Add(choice + (previous == "none"                                // Record whether advice was found.
                        ? " · none found" : " · found"));                                 // Omit its text from the trace.
                    break;                                                                // Use it to avoid repetition.
                default:                                                                  // Finish or save an allowed suggestion.
                    var parts = choice.Split(':');                                        // Each final choice contains exactly one tip.
                    string tip = parts[1];                                                // The model selects from the approved advice dictionary.
                    string summary = evidence + "\n\n" + Advice[tip];                     // Attach measured results to the selected tip.
                    bool save = parts[0] == "SaveRecommendation" && maySave;              // Enforce permission at the write boundary.
                    if (save)                                                             // At most one write per review.
                        await tools.SaveRecommendation(goal.Goal, tip, summary, ct);      // Store the approved result.
                    steps.Add(save ? "SaveRecommendation" : "Finish · no changes");       // Report what actually happened.
                    return new Review(summary, steps, save);                              // Android receives a concise, verifiable result.
            }                                                                             // End tool dispatch.
        }                                                                                 // A completed lookup removes one more choice.
        throw new JsonException("Review exceeded the tool limit.");                       // Fail closed if the plan ever becomes inconsistent.
    }                                                                                     // End of agent loop.

    private async Task<string> Decide(AgentRequest goal, string facts, string? previous,  // Supply context after each tool.
        List<string> choices, CancellationToken ct)                                       // Accept only choices enabled in the current state.
    {                                                                                     // Require one structured decision per turn.

        const string rules =                                                              // Guide one decision at a time.
            "You plan wellness goals. Pick ONE available choice. " +                      // Use only enabled choices.
            "Start with the relevant history. " +                                         // Read the data first.
            "Balance needs both histories. When below target, " +                         // Read both for a combined goal.
            "consider previous advice to avoid repeating it. " +                          // Reuse earlier context when useful.
            "Prefer SaveRecommendation when permitted and helpful, otherwise Finish. " +  // The user controls writes.
            "Select a different tip from the previous suggestion when possible. " +       // Encourage variety.
            "Reply as JSON with just choice.";                                            // Require a single structured result.

        var task = $"Goal: {goal.Goal}. Sleep target: {goal.SleepTarget} h. " +           // Use the selected goal and hours.
            $"Activity target: {goal.ExerciseTarget} min.\n" +                            // Include the exercise target.
            $"Save allowed: {goal.AllowSave}. Results: {facts}\n" +                       // Pass the user's decision and measured facts.
            $"Previous tip: {previous ?? "not checked"}.\n" +                             // Preserve the lookup status.
            "Choices: " + string.Join(", ", choices);                                     // Tell Ollama exactly what this turn permits.

        var request = new                                                                 // Use the same Ollama chat model as the wellness chatbot.
        {                                                                                 // No cloud credentials or model-selected endpoints.
            model = config["OLLAMA_MODEL"] ?? "llama3.2:3b", stream = false,              // Return a single structured answer.
            options = new { temperature = 0, num_predict = 64 },                          // Keep the decision short and reproducible.
            messages = new[]                                                              // Give the planner two inputs.
            {                                                                             // Keep instructions separate from observations.
                new { role = "system", content = rules },                                 // Describe the selection rules.
                new { role = "user", content = task }                                     // Provide the current state.
            },                                                                            // One decision per call.
            format = new                                                                  // Require exactly one value from the current allowlist.
            {                                                                             // JSON Schema supported by local Ollama.
                type = "object",                                                          // Return one JSON object.
                additionalProperties = false,                                             // Reject extra fields.
                required = new[] { "choice" },                                            // Require a choice.
                properties = new { choice = new { type = "string", @enum = choices } }    // Restrict tool names and arguments.
            }                                                                             // End output schema.
        };                                                                                // End Ollama request.

        using var response = await client.PostAsJsonAsync("api/chat", request, ct);       // Use the configured local endpoint.
        response.EnsureSuccessStatusCode();                                               // Stop if the model is unavailable.
        using var body = JsonDocument.Parse(                                              // Read the outer Ollama response.
            await response.Content.ReadAsStringAsync(ct));                                // Wait for the complete body.
        var json = body.RootElement.GetProperty("message")                                // Select the generated message.
            .GetProperty("content").GetString();                                          // Extract the decision as JSON text.
        using var decision = JsonDocument.Parse(json ?? "");                              // Reject empty and malformed JSON.
        var next = decision.RootElement.GetProperty("choice").GetString();                // Read one selected action.
        if (next == null || !choices.Contains(next))                                      // Verify the choice on the server.
            throw new JsonException("Unavailable tool.");                                 // Stop before executing an invalid step.
        return next;                                                                      // The caller can now dispatch one authorised tool.
    }                                                                                     // End planning request.
}                                                                                         // End agent.
