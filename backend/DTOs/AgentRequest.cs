using System.ComponentModel.DataAnnotations;                           // Validate before asking Ollama to plan a step.
namespace WellnessApi.DTOs;                                            // Keep incoming data separate from database entities.

public class AgentRequest                                              // Author: ryan. One review of a chosen goal.
{                                                                      // Targets apply to this run only.
    [Required, RegularExpression("^(sleep|exercise|balance)$")]        // No arbitrary instructions or tool names.
    public string Goal { get; set; } = "";                             // Balance reviews both daily targets.
    [Range(1.0, 24.0)] public double SleepTarget { get; set; } = 8;    // Hours of sleep per night.
    [Range(1, 1440)] public int ExerciseTarget { get; set; } = 30;     // Minutes of activity per day.
    public bool AllowSave { get; set; }                                // Default to a read-only preview.
}                                                                      // There is deliberately no profile ID in this request.

