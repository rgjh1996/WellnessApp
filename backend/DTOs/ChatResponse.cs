using WellnessApi.Models;                                                               // Read the stored conversation turn.

namespace WellnessApi.DTOs;                                                             // Mobile chat responses.

public record ChatResponse(int Id, string Question, string Reply, DateTime CreatedAt)   // Author: ryan. One chat turn.
{                                                                                       // Keep the internal profile ID on the server.
    public static ChatResponse From(ChatMessage item)                                   // Follow the walkthrough's UserResponse.From pattern.
    {                                                                                   // Use the same response for new answers and chat history.
        return new ChatResponse(item.Id, item.Question, item.Reply, item.CreatedAt);    // Preserve the saved time.
    }                                                                                   // End mapping.
}                                                                                       // End chat response.
