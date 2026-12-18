using System.Globalization;                                                      // Serialize the numeric profile ID consistently.
using System.Security.Claims;                                                    // Associate each login with its profile and unique token ID.
using System.Security.Cryptography;                                              // Hash tokens before saving them.
using System.Text;                                                               // Convert the encoded JWT to bytes.
using Microsoft.EntityFrameworkCore;                                             // Check and revoke sessions through MySQL.
using Microsoft.IdentityModel.JsonWebTokens;                                     // Generate the compact JWT returned to Android.
using Microsoft.IdentityModel.Tokens;                                            // Configure token lifetime and signing credentials.
using WellnessApi.Data;                                                          // Use the same database as the controllers.
using WellnessApi.Models;                                                        // Store active logins in the existing session table.

namespace WellnessApi.Services;                                                  // Share session management across the API.

public class SessionService(WellnessDbContext db, SymmetricSecurityKey key)      // Author: ryan. Issue and revoke signed JWTs.
{                                                                                // Each independent login gets its own session.
    private static string Hash(string token) =>                                  // Keep the bearer credential out of MySQL.
        Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(token)));     // Match the existing 64-character key.

    public async Task<string> GenerateTokenAsync(int profileId)                  // Called only after AuthService verifies the password.
    {                                                                            // Limit the JWT to identity and session information.
        var now = DateTime.UtcNow;                                               // Both validation and database expiry use UTC.
        var expiry = now.AddHours(8);                                            // Require another login after eight hours.
        var claims = new ClaimsIdentity();                                       // Start with no user-supplied claims.
        var subject = profileId.ToString(CultureInfo.InvariantCulture);          // Use the profile's database ID.
        claims.AddClaim(new Claim(JwtRegisteredClaimNames.Sub, subject));        // Identify the owner of this session.
        claims.AddClaim(new Claim(JwtRegisteredClaimNames.Jti,                   // Give this login its own ID.
            Guid.NewGuid().ToString("N")));                                      // Use the expected 32-digit format.

        var descriptor = new SecurityTokenDescriptor                             // Supply the claims and lifetime to the standard JWT handler.
        {                                                                        // Login and validation use the same application settings.
            Issuer = JwtAuthentication.Issuer,                                   // Identify the API that signed the token.
            Audience = JwtAuthentication.Audience,                               // Identify the intended client.
            Subject = claims,                                                    // Include the owner and login ID only.
            IssuedAt = now,                                                      // Record the time of this login.
            NotBefore = now,                                                     // Allow the phone to use it immediately.
            Expires = expiry,                                                    // Set the signed expiry.
            SigningCredentials = new SigningCredentials(                         // Sign with the API's private key.
                key, SecurityAlgorithms.HmacSha256)                              // Use the expected HS256 algorithm.
        };                                                                       // The key stays on the server.

        var token = new JsonWebTokenHandler().CreateToken(descriptor);           // Produce the signed bearer token.
        db.Sessions.Add(new LoginSession                                         // Register the login.
        {                                                                        // Store only the data needed to verify it.
            TokenHash = Hash(token),                                             // Keep the bearer token out of MySQL.
            ProfileId = profileId,                                               // Associate this login with its owner.
            ExpiresAt = expiry                                                   // Match the token's expiry.
        });                                                                      // Commit before returning the JWT.
        await db.SaveChangesAsync();                                             // Commit the session before the phone receives its JWT.
        return token;                                                            // Keep the existing login response format.
    }                                                                            // End JWT creation.

    public Task<bool> IsActive(                                                  // Check the database after token validation.
        string token, int profileId, CancellationToken cancellationToken)        // Use this login and profile.
    {                                                                            // The session must belong to the profile named in the JWT.
        var hash = Hash(token);                                                  // Match the entire token that was issued.
        var now = DateTime.UtcNow;                                               // Compare stored expiry with the API clock.
        return db.Sessions.AnyAsync(s => s.TokenHash == hash &&                  // Find this exact session.
            s.ProfileId == profileId && s.ExpiresAt > now,                       // Check the owner and expiry.
            cancellationToken);                                                  // Stop the query if the client disconnects.
    }                                                                            // Removed sessions fail this check even with a valid signature.

    public async Task Logout(string token)                                       // Revoke just the authenticated login.
    {                                                                            // Other logins stay active.
        var hash = Hash(token);                                                  // Compute the exact session key.
        await db.Sessions.Where(s => s.TokenHash == hash).ExecuteDeleteAsync();  // Remove it in one database operation.
    }                                                                            // End logout.
}                                                                                // End session service.
