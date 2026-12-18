using System.ComponentModel.DataAnnotations;                        // Define primary keys and column lengths for EF Core.
namespace WellnessApi.Models;                                       // These classes describe the rows stored in MySQL.
public class Profile                                                // Author: ryan. One profile per account.
{                                                                   // Other tables use this profile's ID as their owner key.
    public int Id { get; set; }                                     // MySQL generates the profile ID.
    [MaxLength(80)] public string Username { get; set; } = "";      // The context enforces a unique login name.
    public string PasswordHash { get; set; } = "";                  // PasswordHasher stores the salt with the password hash.
}                                                                   // End account.
public class LoginSession                                           // Author: ryan. A user can sign in from more than one device.
{                                                                   // Each login has its own revocable session.
    [Key] public string TokenHash { get; set; } = "";               // Use SHA-256 of the bearer token as the lookup key.
    public int ProfileId { get; set; }                              // Identify the profile for protected requests.
    public DateTime ExpiresAt { get; set; }                         // Reject the session at or after this UTC time.
}                                                                   // End session.
public class WellnessRecord                                         // Author: ryan. One entry on the sleep and exercise screen.
{                                                                   // Several entries may share the same calendar date.
    public int Id { get; set; }                                     // Use the ID to select the correct entry for edits.
    public int ProfileId { get; set; }                              // Limit queries and edits to this profile.
    public DateOnly Date { get; set; }                              // Keep the day selected on the phone.
    public double? SleepHours { get; set; }                         // Only logged nights contribute to the sleep average.
    [MaxLength(100)] public string? Activity { get; set; }          // Null on sleep-only entries.
    public int? ExerciseMinutes { get; set; }                       // Preserve zero for an explicit rest day.
    [MaxLength(500)] public string Notes { get; set; } = "";        // Allow a brief optional note.
    public bool Deleted { get; set; }                               // A soft delete hides this row from reads and edits.
}                                                                   // End record.
public class ChatMessage                                            // Author: ryan. Store a completed conversation turn in one row.
{                                                                   // Chat history is private to the owning profile.
    public int Id { get; set; }                                     // Sort by this ID to fetch the latest 50 exchanges.
    public int ProfileId { get; set; }                              // Show the answer only to the profile that asked.
    [MaxLength(2000)] public string Question { get; set; } = "";    // Match the question limit on ChatRequest.
    public string Reply { get; set; } = "";                         // Keep the complete answer returned by the model.
    public DateTime CreatedAt { get; set; } = DateTime.UtcNow;      // Timestamp the exchange in UTC for consistent storage.
}                                                                   // End exchange.

public class Meal                                                   // Author: ryan. A meal confirmed by the user.
{                                                                   // Track meals independently of exercise logs.
    public int Id { get; set; }                                     // Use this ID to remove one mistaken entry.
    public int ProfileId { get; set; }                              // Set the owner from the validated session.
    public DateOnly Date { get; set; }                              // Group entries by their selected calendar day.
    [MaxLength(100)] public string Name { get; set; } = "";         // Keep the name reviewed on the phone.
    public int Calories { get; set; }                               // Count the whole serving in kcal toward the daily total.
}                                                                   // The database stores no photo data.
