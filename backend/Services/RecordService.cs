using Microsoft.EntityFrameworkCore;                                                      // Run record queries and save changes asynchronously.
using WellnessApi.Data;                                                                   // Access the scoped MySQL context.
using WellnessApi.DTOs;                                                                   // Accept only the fields editable on the phone.
using WellnessApi.Models;                                                                 // Work with one WellnessRecord entity per log.

namespace WellnessApi.Services;                                                           // Keep record logic separate from HTTP responses.

public class RecordService                                                                // Author: ryan. Follow the UserService example.
{                                                                                         // The verified JWT supplies the profile ID.
    private readonly WellnessDbContext _db;                                               // Use the application's existing EF Core context.

    public RecordService(WellnessDbContext db)                                            // Receive the context through dependency injection.
    {                                                                                     // Each request has its own context.
        _db = db;                                                                         // All reads and writes in this service use that context.
    }                                                                                     // End constructor.

    private IQueryable<WellnessRecord> VisibleRecords(int owner)                          // Apply one filter to every lookup.
    {                                                                                     // Exclude deleted rows and other profiles.
        return _db.Records.Where(r => r.ProfileId == owner && !r.Deleted);                // Filter in MySQL.
    }                                                                                     // The caller adds ordering or an ID before the query runs.

    public Task<List<WellnessRecord>> FindAllAsync(int owner)                             // Retrieve this user's history.
    {                                                                                     // A list is read-only, so EF need not track changes.
        return VisibleRecords(owner).AsNoTracking()                                       // Match the signed-in profile.
            .OrderByDescending(r => r.Date)                                               // Most recent date first.
            .ThenByDescending(r => r.Id)                                                  // Show newer entries first on the same date.
            .ToListAsync();                                                               // Return an empty list for a new user.
    }                                                                                     // End list query.

    public Task<WellnessRecord?> FindByIdAsync(int owner, int id)                         // Find a visible row for this user.
    {                                                                                     // Updates and deletion reuse this tracked lookup.
        return VisibleRecords(owner).SingleOrDefaultAsync(r => r.Id == id);               // Null means unavailable.
    }                                                                                     // End single-record query.

    public static bool IsValid(RecordRequest dto)                                         // Supplement the range checks in RecordRequest.
    {                                                                                     // Share the same checks between create and update.
        if (dto.Date.Year < 1000 || dto.Date > DateOnly.FromDateTime(DateTime.Today))     // MySQL DATE begins in year 1000.
            return false;                                                                 // Reject missing, unsupported and future dates.
        if (dto.SleepHours is double hours && !double.IsFinite(hours)) return false;      // A supplied reading must be finite.

        var hasActivity = !string.IsNullOrWhiteSpace(dto.Activity);                       // Ignore spaces around optional fields.
        if (dto.ExerciseMinutes == null)                                                  // No duration was entered.
            return dto.SleepHours != null && !hasActivity;                                // Allow sleep alone, but reject an unfinished activity.
        return hasActivity || dto.ExerciseMinutes == 0;                                   // Zero minutes can stand for rest without a label.
    }                                                                                     // End validation.

    public async Task<WellnessRecord> CreateAsync(int owner, RecordRequest dto)           // Add a wellness log.
    {                                                                                     // Only the server can assign the owner.
        var item = new WellnessRecord { ProfileId = owner };                              // Link the new entry to this profile.
        CopyDetails(dto, item);                                                           // Transfer the validated form values.
        _db.Records.Add(item);                                                            // Queue the insert.
        await _db.SaveChangesAsync();                                                     // MySQL assigns the ID.
        return item;                                                                      // The controller uses the generated ID in its response.
    }                                                                                     // End create.

    public async Task<WellnessRecord?> UpdateAsync(int owner, int id, RecordRequest dto)  // Edit an existing log.
    {                                                                                     // Use the same ownership check as the detail view.
        var item = await FindByIdAsync(owner, id);                                        // Track the selected row.
        if (item == null) return null;                                                    // An unavailable record cannot be changed.
        CopyDetails(dto, item);                                                           // Leave the owner and record ID intact.
        await _db.SaveChangesAsync();                                                     // Persist the changes.
        return item;                                                                      // Show the saved values on the phone.
    }                                                                                     // End update.

    public async Task<bool> DeleteAsync(int owner, int id)                                // Hide one entry from subsequent reads.
    {                                                                                     // A deleted row cannot be deleted twice.
        var item = await FindByIdAsync(owner, id);                                        // Only a visible row can be removed.
        if (item == null) return false;                                                   // Let the controller return 404.
        item.Deleted = true;                                                              // Retain the original log for soft deletion.
        await _db.SaveChangesAsync();                                                     // Persist the flag.
        return true;                                                                      // Confirm that the record was hidden.
    }                                                                                     // End delete.

    private static void CopyDetails(RecordRequest dto, WellnessRecord item)               // Map the editable fields.
    {                                                                                     // Use identical normalisation for creating and editing.
        item.Date = dto.Date;                                                             // Day the log describes.
        item.SleepHours = dto.SleepHours;                                                 // Hours of sleep that night.
        item.Activity = dto.Activity?.Trim();                                             // Keep the name supplied with a duration.
        if (string.IsNullOrEmpty(item.Activity))                                          // Preserve an explicit rest day even if the name was omitted.
            item.Activity = dto.ExerciseMinutes == 0 ? "Rest" : null;                     // Sleep alone carries no exercise details.
        item.ExerciseMinutes = dto.ExerciseMinutes;                                       // Recorded activity duration.
        item.Notes = dto.Notes?.Trim() ?? "";                                             // Store empty notes as an empty string.
    }                                                                                     // End form mapping.
}                                                                                         // End record service.
