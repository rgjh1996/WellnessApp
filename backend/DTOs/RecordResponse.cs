using WellnessApi.Models;                                                // Map a stored WellnessRecord to Android's public fields.

namespace WellnessApi.DTOs;                                              // Response records follow the walkthrough's UserResponse example.

public record RecordResponse(                                            // Author: ryan. Describe one row in the records screen.
    int Id, DateOnly Date, double? SleepHours,                           // Android uses the ID for edits and deletion.
    string? Activity, int? ExerciseMinutes, string Notes)                // Keep unlogged values null in JSON.
{                                                                        // The owner and soft-delete flag remain on the server.
    public static RecordResponse From(WellnessRecord item)               // Map one saved entity into a response.
    {                                                                    // Share one mapping across list, detail, create and update.
        return new RecordResponse(item.Id, item.Date, item.SleepHours,   // Use the database ID and date.
            item.Activity, item.ExerciseMinutes, item.Notes);            // Return the saved activity and notes.
    }                                                                    // End mapping.
}                                                                        // End record response.
