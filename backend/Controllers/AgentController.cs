using Microsoft.AspNetCore.Authentication;                                                // Read the token for the final session check.
using System.Text.Json;                                                                   // Recognise invalid model replies.
using Microsoft.AspNetCore.Mvc;                                                           // Map the two mobile endpoints.
using Microsoft.EntityFrameworkCore;                                                      // Query saved recommendations asynchronously.
using WellnessApi.Data;                                                                   // Access the application database.
using WellnessApi.DTOs;                                                                   // Validate the review request.
using WellnessApi.Services;                                                               // Use the agent and authenticated profile.
namespace WellnessApi.Controllers;                                                        // The global JWT policy protects both routes.

[ApiController, Route("api/agent")]                                                       // Android launches the agent by tapping Analyse.
public class AgentController(                                                             // Author: ryan. Run wellness reviews.
    WellnessDbContext db, WellnessAgent agent, SessionService sessions)                   // Use this request's services.
    : ControllerBase                                                                      // Return HTTP responses to Android.
{                                                                                         // Never accept an account number from the request.
    [HttpPost("analyse")]                                                                 // POST /api/agent/analyse.
    public async Task<IActionResult> Analyse(AgentRequest goal, CancellationToken ct)     // One review per tap.
    {                                                                                     // Check the goal before running any tool.
        if (goal.Goal is not ("sleep" or "exercise" or "balance") ||                      // Allow only the three review options.
            !double.IsFinite(goal.SleepTarget))                                           // Reject invalid hours.
            return BadRequest("Choose a goal and a valid target.");                       // Keep arbitrary instructions out of the plan.

        var token = await HttpContext.GetTokenAsync("access_token");                      // The JWT middleware has validated this login.
        if (token == null) return Unauthorized();                                         // No anonymous review.
        int owner = User.ProfileId();                                                     // Never send this value to Ollama.
        var tools = new WellnessTools(db, owner, DateOnly.FromDateTime(DateTime.Today),   // Fix the review date once.
            check => sessions.IsActive(token, owner, check));                             // Bound to this user.

        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(ct);          // Cancel when the app disconnects.
        timeout.CancelAfter(TimeSpan.FromSeconds(110));                                   // Bound the entire run below Android's read timeout.

        try                                                                               // Handle model errors within this request.
        {                                                                                 // Return the measured result and the actual tool trace.
            return Ok(await agent.Analyse(goal, tools, timeout.Token));                   // The agent alone chooses the next tool.
        }                                                                                 // No write occurs until the final authorised decision.
        catch (UnauthorizedAccessException) { return Unauthorized(); }                    // Logout cancels pending write permission.
        catch (Exception ex) when (ex is HttpRequestException                             // Ollama could be offline.
            or OperationCanceledException or JsonException                                // Handle timeouts and invalid JSON.
            or KeyNotFoundException or InvalidOperationException)                         // Unexpected model response structure.
        {                                                                                 // Keep internal details off the phone.
            return StatusCode(503,                                                        // The review could not finish.
                "Review unavailable. Check Ollama and the chat model, then try again.");  // Suggest a retry.
        }                                                                                 // End review failure handling.
    }                                                                                     // End analysis.

    [HttpGet("recommendations")]                                                          // GET /api/agent/recommendations.
    public async Task<IActionResult> Recommendations(CancellationToken ct)                // Load the user's saved suggestions.
    {                                                                                     // This endpoint also works while Ollama is offline.
        var owner = User.ProfileId();                                                     // Obtain the owner from the verified JWT.
        var rows = await db.Recommendations.Where(r => r.ProfileId == owner)              // No cross-account suggestions.
            .OrderByDescending(r => r.Id).Take(20)                                        // Limit each response to recent results.
            .Select(r => new { r.Id, r.Goal, r.Summary, r.CreatedAt }).ToListAsync(ct);   // Exclude internal tip keys.
        return Ok(rows);                                                                  // Empty accounts get an empty list.
    }                                                                                     // End history.
}                                                                                         // End agent controller.
