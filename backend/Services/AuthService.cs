using Microsoft.AspNetCore.Identity;                                                  // Verify the hash format used to create the demo profiles.
using Microsoft.EntityFrameworkCore;                                                  // Query the profile table asynchronously.
using WellnessApi.Data;                                                               // Reuse the current request's MySQL context.
using WellnessApi.Models;                                                             // Use the same Profile type as the account seeder.

namespace WellnessApi.Services;                                                       // Separate credential checks from token signing.

public class AuthService                                                              // Author: ryan. Follow the secure-api AuthService login flow.
{                                                                                     // Only verified credentials can reach the JWT issuer.
    private readonly WellnessDbContext _db;                                           // Read the registered users.
    private readonly SessionService _sessions;                                        // Create a separate login for each device.

    public AuthService(WellnessDbContext db, SessionService sessions)                 // Receive the two scoped services.
    {                                                                                 // ASP.NET Core supplies these dependencies.
        _db = db;                                                                     // Keep the database context for this request.
        _sessions = sessions;                                                         // Delegate JWT creation and storage.
    }                                                                                 // End constructor.

    public async Task<string?> LoginAsync(string username, string password)           // Return a JWT or null.
    {                                                                                 // Use the same reply for both login failures.
        var name = username.Trim();                                                   // Remove spaces from the username only.
        var user = await _db.Profiles.SingleOrDefaultAsync(p => p.Username == name);  // Look up one profile.
        if (user == null) return null;                                                // The username is unknown.

        var hasher = new PasswordHasher<Profile>();                                   // Match the hasher in Program.cs.
        var result = hasher.VerifyHashedPassword(user, user.PasswordHash, password);  // Check the submitted password.
        if (result == PasswordVerificationResult.Failed) return null;                 // Reject incorrect credentials.

        return await _sessions.GenerateTokenAsync(user.Id);                           // Issue a signed JWT for the verified account.
    }                                                                                 // End credential validation.
}                                                                                     // End authentication service.
