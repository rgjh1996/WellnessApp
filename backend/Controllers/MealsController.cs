using Microsoft.AspNetCore.Mvc;                                                        // Bind meal requests and return HTTP results.
using Microsoft.EntityFrameworkCore;                                                   // Query and save meals asynchronously.
using WellnessApi.Data;                                                                // Read and write meals through the shared database context.
using WellnessApi.DTOs;                                                                // Keep photo uploads separate from confirmed entries.
using WellnessApi.Models;                                                              // Store the meal fields reviewed on the phone.
using WellnessApi.Services;                                                            // Resolve sessions and estimate calories.

namespace WellnessApi.Controllers;                                                     // Keep meal endpoints with the other controllers.

[ApiController, Route("api/meals")]                                                    // Check field limits before running each action.
public class MealsController(WellnessDbContext db, MealPhotoService photos)            // Author: ryan. Manage meals.
    : ControllerBase                                                                   // Support estimates and confirmed entries.
{                                                                                      // All four actions require a valid session.
    [HttpGet]                                                                          // GET /api/meals?from=2026-12-14.
    public async Task<IActionResult> Week([FromQuery(Name = "from")] DateOnly start)   // The phone supplies the first day.
    {                                                                                  // Use calendar dates to avoid time zone shifts.
        var user = User.ProfileId();                                                   // Take the owner from the authenticated JWT.
        if (start.Year < 1000 || start > DateOnly.MaxValue.AddDays(-6))                // MySQL starts at year 1000. Leave room for six more days.
            return BadRequest("Enter the first day of the week as yyyy-MM-dd.");       // Reject missing and out-of-range dates.
        var end = start.AddDays(6);                                                    // The first day counts, so add six to include the seventh.
        var meals = await db.Meals                                                     // Keep filtering and ordering in MySQL.
            .Where(m => m.ProfileId == user && m.Date >= start && m.Date <= end)       // Filter by both profile and the inclusive date range.
            .OrderByDescending(m => m.Date).ThenByDescending(m => m.Id)                // Newer entries appear first within each day.
            .Select(m => new { m.Id, m.Date, m.Name, m.Calories })                     // Return only the four fields Android displays.
            .ToListAsync();                                                            // An empty week returns an empty list.
        return Ok(meals);                                                              // Android adds the kcal for each day and the week.
    }                                                                                  // End weekly query.

    [HttpPost]                                                                         // POST /api/meals.
    public async Task<IActionResult> Create(MealRequest dto)                           // Save the values the user confirmed on the phone.
    {                                                                                  // Photo suggestions and manual entries follow the same path.
        var user = User.ProfileId();                                                   // Take the owner from the authenticated JWT.
        if (dto.Date.Year < 1000 || dto.Date > DateOnly.FromDateTime(DateTime.Today))  // Check the database range and reject future meals.
            return BadRequest("Choose today or an earlier meal date.");                // Let the user correct the date.
        var meal = new Meal                                                            // Use the reviewed values.
        {                                                                              // A photo is optional.
            ProfileId = user,                                                          // Identify the signed-in user.
            Date = dto.Date,                                                           // Keep the selected day.
            Name = dto.Name.Trim(),                                                    // Discard extra spaces.
            Calories = dto.Calories                                                    // Store the whole portion's kcal.
        };                                                                             // Leave the photo out of MySQL.
        db.Meals.Add(meal);                                                            // Track the confirmed entry.
        await db.SaveChangesAsync();                                                   // Save the entry and obtain its generated ID.
        return StatusCode(201, new { meal.Id, meal.Date, meal.Name, meal.Calories });  // Return the same fields as the weekly list.
    }                                                                                  // End save.

    [HttpDelete("{id:int}")]                                                           // DELETE /api/meals/42.
    public async Task<IActionResult> Delete(int id)                                    // Remove a meal logged by mistake.
    {                                                                                  // Meals are removed permanently.
        var user = User.ProfileId();                                                   // Take the owner from the authenticated JWT.
        var count = await db.Meals                                                     // Delete in one database call.
            .Where(m => m.Id == id && m.ProfileId == user)                             // Match both ID and owner.
            .ExecuteDeleteAsync();                                                     // Count rows removed.
        return count == 0 ? NotFound() : NoContent();                                  // Use 404 for missing meals and other users' meals alike.
    }                                                                                  // End delete.

    [HttpPost("estimate"), RequestSizeLimit(3_000_000)]                                // Limit the full request to 3 MB, including Base64 overhead.
    public async Task<IActionResult> Estimate(                                         // POST /api/meals/estimate.
        MealPhotoRequest dto, CancellationToken cancellationToken)                     // Accept a cancellable photo request.
    {                                                                                  // The photo stays in memory. Saving requires a separate POST.
        if (dto.ImageBase64 is not [0xff, 0xd8, 0xff, .., 0xff, 0xd9])                 // Check the start and end markers before calling Ollama.
            return BadRequest("Choose a JPEG photo of a meal.");                       // The phone sends a resized JPEG.
        try                                                                            // Manual logging still works if the vision model fails.
        {                                                                              // Ask for a suggestion without creating a database row.
            var result = await photos.Estimate(dto.ImageBase64, cancellationToken);    // Cancel inference if the phone disconnects.
            if (result == null)                                                        // No usable estimate.
                return UnprocessableEntity(                                            // The photo could be read but not identified.
                    "No clear meal found. Try another photo or enter it manually.");   // Offer another way to log.
            return Ok(new { result.Name, result.Calories });                           // The user can edit both fields before saving.
        }                                                                              // End photo processing.
        catch (Exception ex) when (ex is HttpRequestException                          // Ollama is unreachable.
            or TaskCanceledException or System.Text.Json.JsonException)                // Handle timeouts and invalid JSON.
        {                                                                              // Avoid sending model errors or photo details back to Android.
            return StatusCode(503,                                                     // The vision service failed.
                "Check Ollama and the vision model, or enter the meal manually.");     // Manual entry still works.
        }                                                                              // End service error.
    }                                                                                  // End estimate.
}                                                                                      // End meal endpoints.
