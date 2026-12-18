using Microsoft.AspNetCore.Mvc;                                                         // Map HTTP requests and responses.
using Microsoft.EntityFrameworkCore;                                                    // Read the latest saved conversations.
using WellnessApi.Data;                                                                 // Access the application's MySQL context.
using WellnessApi.DTOs;                                                                 // Bind the question and return the public chat fields.
using WellnessApi.Models;                                                               // Store a completed conversation turn.
using WellnessApi.Services;                                                             // Generate replies and identify the signed-in user.

namespace WellnessApi.Controllers;                                                      // Mobile chat routes.

[ApiController, Route("api/chat")]                                                      // Authorisation is handled by the JWT middleware.
public class ChatController : ControllerBase                                            // Author: ryan. Handle the wellness chatbot.
{                                                                                       // Separate model requests from the HTTP endpoints.
    private readonly WellnessDbContext _db;                                             // Read and write chat messages.
    private readonly ChatService _chatService;                                          // Call the configured Ollama model.

    public ChatController(WellnessDbContext db, ChatService chatService)                // Constructor injection.
    {                                                                                   // Receive the database context and chat service.
        _db = db;                                                                       // Keep the current request's context.
        _chatService = chatService;                                                     // Delegate message generation.
    }                                                                                   // End constructor.

    [HttpGet]                                                                           // GET /api/chat.
    public async Task<ActionResult<List<ChatResponse>>> History()                       // Load recent chat turns.
    {                                                                                   // Only return messages owned by this profile.
        var user = User.ProfileId();                                                    // Read the verified JWT subject.
        var messages = await _db.Messages.AsNoTracking()                                // No chat rows are being changed.
            .Where(m => m.ProfileId == user)                                            // Filter by owner before taking the latest 50.
            .OrderByDescending(m => m.Id).Take(50).ToListAsync();                       // Return newest first.
        return Ok(messages.Select(ChatResponse.From).ToList());                         // Exclude internal profile IDs.
    }                                                                                   // End history.

    [HttpPost]                                                                          // POST /api/chat.
    public async Task<ActionResult<ChatResponse>> Ask(                                  // Submit one question.
        ChatRequest dto, CancellationToken cancellationToken)                           // Stop if the client disconnects.
    {                                                                                   // Save only completed conversations.
        var user = User.ProfileId();                                                    // Always take the owner from the authenticated request.
        if (string.IsNullOrWhiteSpace(dto.Message))                                     // Require a question.
            return BadRequest("Enter a question.");                                     // Return 400 before calling Ollama.
        var question = dto.Message.Trim();                                              // Send and store the same text.
        string reply;                                                                   // Hold the model's answer until the call succeeds.
        try                                                                             // Ollama can be offline or return an invalid answer.
        {                                                                               // Use the wellness prompt configured in ChatService.
            reply = await _chatService.GenerateReply(question, cancellationToken);      // Wait for the response.
        }                                                                               // A failure skips the database insert.
        catch (Exception ex) when (ex is HttpRequestException or TaskCanceledException  // Connection or timeout.
            or System.Text.Json.JsonException                                           // Ollama sent malformed JSON.
            or InvalidOperationException or KeyNotFoundException)                       // Check for missing response fields.
        {                                                                               // Keep internal errors off the phone.
            return StatusCode(503,                                                      // The model is unavailable.
                "Chatbot unavailable. Check Ollama and the configured model, " +        // Identify the service.
                "then retry.");                                                         // Suggest a retry.
        }                                                                               // End model failure handling.

        var item = new ChatMessage                                                      // Store one exchange.
        { ProfileId = user, Question = question, Reply = reply };                       // Link both messages to this profile.
        _db.Messages.Add(item);                                                         // Queue the new chat turn.
        await _db.SaveChangesAsync(cancellationToken);                                  // Obtain the message ID and persist the answer.
        return Ok(ChatResponse.From(item));                                             // Match the history response fields.
    }                                                                                   // End question.
}                                                                                       // End chat routes.
