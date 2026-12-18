using System.Globalization;                                                              // Parse profile IDs consistently across locales.
using System.Security.Claims;                                                            // Read the identity approved by the bearer middleware.
using System.Security.Cryptography;                                                      // Create the signing key only on the backend PC.
using Microsoft.AspNetCore.Authentication.JwtBearer;                                     // Validate bearer tokens before protected actions.
using Microsoft.AspNetCore.Authorization;                                                // Require login unless a route is public.
using Microsoft.IdentityModel.JsonWebTokens;                                             // Use the JWT subject and token ID claim names.
using Microsoft.IdentityModel.Tokens;                                                    // Limit accepted algorithms, issuers and audiences.

namespace WellnessApi.Services;                                                          // Keep token validation together with session management.

public static class JwtAuthentication                                                    // Author: ryan. Adapt the course JWT filter.
{                                                                                        // Login supplies a signed token to the phone.
    public const string Issuer = "WellnessCA";                                           // Agree on the issuer for creation and validation.
    public const string Audience = "WellnessCA.Android";                                 // Reject tokens issued for other clients.

    public static void AddWellnessJwt(                                                   // Register JWT authentication at startup.
        this IServiceCollection services, IConfiguration config)                         // Use the host's service collection.
    {                                                                                    // All API controllers share these rules.
        var key = LoadKey(config["JWT_SIGNING_KEY"]);                                    // Load the private key before accepting requests.
        services.AddSingleton(key);                                                      // The login service signs with the same key.
        services.AddScoped<SessionService>();                                            // Use the request's MySQL context for revocation checks.
        services.AddAuthentication(JwtBearerDefaults.AuthenticationScheme)               // Use bearer tokens.
            .AddJwtBearer(options =>                                                     // Apply the token checks below.
        {                                                                                // Verify the JWT before querying MySQL.
            options.MapInboundClaims = false;                                            // Keep the original sub and jti names.
            options.IncludeErrorDetails = false;                                         // Give callers a simple 401 on failure.
            options.SaveToken = true;                                                    // Let logout retrieve the authenticated token.
            options.TokenValidationParameters = new TokenValidationParameters            // Define the accepted token format.
            {                                                                            // Require valid tokens from this API.
                RequireSignedTokens = true,                                              // Reject unsigned tokens.
                ValidateIssuerSigningKey = true,                                         // Verify the key used to sign the JWT.
                IssuerSigningKey = key,                                                  // Use only the key loaded by this application.
                ValidAlgorithms = [SecurityAlgorithms.HmacSha256],                       // Accept HS256 only.
                ValidateIssuer = true,                                                   // Check the issuer claim.
                ValidIssuer = Issuer,                                                    // Accept this service.
                ValidateAudience = true,                                                 // Check which client the token belongs to.
                ValidAudience = Audience,                                                // Accept the Android audience.
                IgnoreTrailingSlashWhenValidatingAudience = false,                       // Match the audience exactly.
                RequireExpirationTime = true,                                            // A login must have an expiry.
                ValidateLifetime = true,                                                 // Check the start and expiry times.
                ClockSkew = TimeSpan.Zero                                                // The same PC issues and verifies the token.
            };                                                                           // Check the session after validating the JWT.
            options.Events.OnTokenValidated = CheckSession;                              // Honour logout before the JWT expires.
        });                                                                              // End bearer configuration.
        services.AddAuthorization(options =>                                             // Protect new routes by default.
        {                                                                                // Login and health are marked as anonymous.
            options.FallbackPolicy = new AuthorizationPolicyBuilder()                    // Set the default for new routes.
                .RequireAuthenticatedUser().Build();                                     // Allow only signed-in users.
        });                                                                              // End authorization configuration.
    }                                                                                    // All API routes use this configuration.

    private static async Task CheckSession(TokenValidatedContext context)                // Reject revoked or unrecognised sessions.
    {                                                                                    // Only the validated subject may select an owner's data.
        if (context.SecurityToken is not JsonWebToken jwt ||                             // Verify the token type.
            !Guid.TryParseExact(jwt.Id, "N", out _) ||                                   // Require the expected login ID format.
            !int.TryParse(jwt.Subject, NumberStyles.None,                                // Read a numeric profile ID.
                CultureInfo.InvariantCulture, out var id) || id < 1)                     // Reject invalid or non-positive IDs.
        {                                                                                // The app always issues a positive numeric profile ID.
            context.Fail("Invalid session claims.");                                     // Deny the request before controller code runs.
            return;                                                                      // Avoid a database query for invalid claims.
        }                                                                                // The token has a usable profile ID.
        var sessions = context.HttpContext.RequestServices                               // Use this request's service scope.
            .GetRequiredService<SessionService>();                                       // Use the database session check.
        if (!await sessions.IsActive(jwt.EncodedToken, id,                               // Require the original token and owner.
            context.HttpContext.RequestAborted))                                         // Cancel when the caller disconnects.
            context.Fail("Session expired or revoked.");                                 // A signed JWT alone cannot restore a logged-out session.
    }                                                                                    // The middleware sets HttpContext.User only after success.

    public static int ProfileId(this ClaimsPrincipal user) =>                            // Read the owner from the authenticated identity.
        int.Parse(user.FindFirstValue(JwtRegisteredClaimNames.Sub)!,                     // Read the verified subject.
            CultureInfo.InvariantCulture);                                               // Match the format used at login.

    private static SymmetricSecurityKey LoadKey(string? configured)                      // Support a deployment secret or a local demo key.
    {                                                                                    // The APK and project files never need the signing key.
        if (string.IsNullOrWhiteSpace(configured))                                       // Generate a private key on the first run of the demo.
        {                                                                                // Reuse the same key across backend restarts.
            var home = Environment.GetFolderPath(                                        // Use this user's local settings.
                Environment.SpecialFolder.LocalApplicationData);                         // Store the key outside the project.
            if (home.Length == 0)                                                        // No local settings folder is available.
                throw new InvalidOperationException("Set JWT_SIGNING_KEY.");             // Require an explicit key.
            var folder = Directory.CreateDirectory(Path.Combine(home, "WellnessCA"));    // Keep keys outside the source tree.
            var path = Path.Combine(folder.FullName, "jwt.key");                         // Separate the JWT key from the Wi-Fi certificate.
            if (!File.Exists(path))                                                      // Preserve a key already in use.
            {                                                                            // Another startup cannot overwrite the key.
                var settings = new FileStreamOptions                                     // Write a fresh key file.
                {                                                                        // Keep an existing key intact.
                    Mode = FileMode.CreateNew,                                           // Refuse to overwrite an existing key.
                    Access = FileAccess.Write                                            // Only write during creation.
                };                                                                       // Set platform permissions next.
                if (!OperatingSystem.IsWindows())                                        // Windows inherits the user's application data permissions.
                    settings.UnixCreateMode =                                            // Restrict the Unix key file to its owner.
                        UnixFileMode.UserRead | UnixFileMode.UserWrite;                  // Allow reading and writing.
                using var file = new StreamWriter(path, settings);                       // Close the file before reading it back.
                file.Write(Convert.ToBase64String(RandomNumberGenerator.GetBytes(32)));  // Generate 256 random bits.
            }                                                                            // Retain the key across application builds.
            configured = File.ReadAllText(path);                                         // Treat a damaged key as a startup error.
        }                                                                                // Explicit configuration bypasses the file entirely.
        var bytes = Convert.FromBase64String(configured);                                // Reject invalid Base64.
        if (bytes.Length < 32)                                                           // Require at least 256 key bits.
            throw new InvalidOperationException(                                         // Fail during startup.
                "JWT_SIGNING_KEY requires 32 or more bytes.");                           // Report the HS256 key requirement.
        return new SymmetricSecurityKey(bytes);                                          // Keep this key inside the .NET process.
    }                                                                                    // End signing key setup.
}                                                                                        // End JWT middleware.
