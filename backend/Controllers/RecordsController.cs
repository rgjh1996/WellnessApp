using Microsoft.AspNetCore.Mvc;                                                        // Define REST routes and HTTP responses.
using WellnessApi.DTOs;                                                                // Receive RecordRequest and return RecordResponse.
using WellnessApi.Services;                                                            // Access the record service and the authenticated profile.

namespace WellnessApi.Controllers;                                                     // Mobile wellness routes.

[ApiController, Route("api/records")]                                                  // Validate the request fields before calling an action.
public class RecordsController : ControllerBase                                        // Author: ryan. Manage sleep and exercise logs.
{                                                                                      // Keep database operations in RecordService.
    private readonly RecordService _recordService;                                     // Handle the signed-in user's wellness data.

    public RecordsController(RecordService recordService)                              // Match the lecturer's constructor injection.
    {                                                                                  // ASP.NET Core creates the service once per request.
        _recordService = recordService;                                                // Reuse the service in all five endpoints.
    }                                                                                  // End constructor.

    [HttpGet]                                                                          // GET /api/records.
    public async Task<ActionResult<List<RecordResponse>>> GetAll()                     // List the user's wellness history.
    {                                                                                  // Read the owner from the JWT.
        var items = await _recordService.FindAllAsync(User.ProfileId());               // Load visible entries.
        return Ok(items.Select(RecordResponse.From).ToList());                         // Send only Android's display fields.
    }                                                                                  // End list.

    [HttpGet("{id:int}")]                                                              // GET /api/records/{id}.
    public async Task<ActionResult<RecordResponse>> GetById(int id)                    // Retrieve one record.
    {                                                                                  // The ID comes from the URL.
        var item = await _recordService.FindByIdAsync(User.ProfileId(), id);           // Check ownership.
        if (item == null) return NotFound();                                           // Hide absent, deleted and other users' rows.
        return Ok(RecordResponse.From(item));                                          // Return the requested record.
    }                                                                                  // End detail view.

    [HttpPost]                                                                         // POST /api/records.
    public async Task<ActionResult<RecordResponse>> Create(RecordRequest dto)          // Save a new record.
    {                                                                                  // An invalid form never reaches the insert.
        if (!RecordService.IsValid(dto))                                               // Check the date, hours and activity.
            return BadRequest("Use a valid date and enter sleep, " +                   // The same form supports either measurement.
                "an activity with minutes, or 0 minutes for rest.");                   // Explain what counts as a complete entry.
        var item = await _recordService.CreateAsync(User.ProfileId(), dto);            // Set the owner on the server.
        return CreatedAtAction(nameof(GetById),                                        // Return 201 and a link to this record.
            new { id = item.Id }, RecordResponse.From(item));                          // Use the new ID and public fields.
    }                                                                                  // End create.

    [HttpPut("{id:int}")]                                                              // PUT /api/records/{id}.
    public async Task<ActionResult<RecordResponse>> Update(int id, RecordRequest dto)  // Edit a log.
    {                                                                                  // Verify the form before looking up the selected row.
        if (!RecordService.IsValid(dto))                                               // Use the same rules as creation.
            return BadRequest("Use a valid date and enter sleep, " +                   // The same form supports either measurement.
                "an activity with minutes, or 0 minutes for rest.");                   // Explain what counts as a complete entry.
        var item = await _recordService.UpdateAsync(User.ProfileId(), id, dto);        // Update only this profile.
        if (item == null) return NotFound();                                           // No matching visible record.
        return Ok(RecordResponse.From(item));                                          // Return the edited fields.
    }                                                                                  // End update.

    [HttpDelete("{id:int}")]                                                           // DELETE /api/records/{id}.
    public async Task<IActionResult> Delete(int id)                                    // Remove one selected row from view.
    {                                                                                  // The service applies soft deletion.
        var deleted = await _recordService.DeleteAsync(User.ProfileId(), id);          // Check ownership first.
        if (!deleted) return NotFound();                                               // Nothing was changed.
        return NoContent();                                                            // Return 204 after a successful deletion.
    }                                                                                  // End delete.
}                                                                                      // End wellness routes.
