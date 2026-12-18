using System.ComponentModel.DataAnnotations;                                        // Validate incoming fields before the controller action runs.
namespace WellnessApi.DTOs;                                                         // Keep Android request shapes separate from database entities.
public class LoginRequest                                                           // Author: ryan. Credentials submitted to the login endpoint.
{                                                                                   // The server creates the session after verification.
    [Required, MaxLength(80)] public string Username { get; set; } = "";            // Match the username length allowed by Profiles.
    [Required, MaxLength(200)] public string Password { get; set; } = "";           // Limit input length while preserving spaces in the password.
}                                                                                   // Only login accepts a password.
public class RecordRequest                                                          // Author: ryan. Use the same fields for create and update.
{                                                                                   // The route and session determine the record ID and owner.
    public DateOnly Date { get; set; }                                              // The controller rejects missing and future dates.
    [Range(0.0, 24.0)] public double? SleepHours { get; set; }                      // Allow unlogged sleep and keep a measured zero.
    [MaxLength(100)] public string? Activity { get; set; }                          // Sleep alone needs no activity.
    [Range(0, 1440)] public int? ExerciseMinutes { get; set; }                      // A rest day is zero minutes. Missing means unknown.
    [MaxLength(500)] public string Notes { get; set; } = "";                        // Keep optional notes within the database limit.
}                                                                                   // The deletion flag is controlled by the server.
public class ChatRequest                                                            // Author: ryan. Send one question at a time.
{                                                                                   // Saved chat history stays out of this request.
    [Required, MaxLength(2000)] public string Message { get; set; } = "";           // Reject blank questions and cap the prompt length.
}                                                                                   // End chat DTO.

public class MealRequest                                                            // Author: ryan. Save a typed or reviewed meal.
{                                                                                   // The session supplies the owner.
    public DateOnly Date { get; set; }                                              // The controller checks that the meal occurred by today.
    [Required, MaxLength(100)] public string Name { get; set; } = "";               // Match the 100-character name column.
    [Range(1, 10000)] public int Calories { get; set; }                             // Use whole kcal for the entire serving.
}                                                                                   // End meal input.

public class MealPhotoRequest                                                       // Author: ryan. A photo upload requests an estimate only.
{                                                                                   // System.Text.Json decodes the Base64 string into bytes.
    [Required, MaxLength(2_100_000)] public byte[] ImageBase64 { get; set; } = [];  // Limit the decoded JPEG to 2.1 MB.
}                                                                                   // No image field is needed when saving the meal.
