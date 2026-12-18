using Microsoft.AspNetCore.Identity;                                                     // Hash the initial demo passwords.
using Microsoft.EntityFrameworkCore;                                                     // Use EF Core for MySQL queries and schema setup.
using MySqlConnector;                                                                    // Escape special characters in connection settings.
using WellnessApi.Data;                                                                  // Open a WellnessDbContext for each request.
using WellnessApi.Models;                                                                // Create the demo profiles at startup.
using WellnessApi.Services;                                                              // Register session checks and Ollama clients.

var builder = WebApplication.CreateBuilder(args);                                        // Author: ryan. Read configuration and host settings.
var connection = new MySqlConnectionStringBuilder                                        // Read MySQL settings from the launch environment.
{                                                                                        // Defaults support a local MySQL installation.
    Server = builder.Configuration["MYSQL_HOST"] ?? "127.0.0.1",                         // Connect to this computer unless a host is supplied.
    Port = uint.Parse(builder.Configuration["MYSQL_PORT"] ?? "3306"),                    // The course instance overrides this with port 3307.
    Database = builder.Configuration["MYSQL_DATABASE"] ?? "wellness_ca",                 // Keep the assignment data in its own database.
    UserID = builder.Configuration["MYSQL_USERNAME"]                                     // Read the app's database user.
        ?? throw new InvalidOperationException("Set MYSQL_USERNAME."),                   // Reject missing account settings.
    Password = builder.Configuration["MYSQL_PASSWORD"]                                   // Read the private database password.
        ?? throw new InvalidOperationException("Set MYSQL_PASSWORD.")                    // Fail before the first request.
};                                                                                       // MySqlConnector assembles the connection string.

builder.Services.AddDbContext<WellnessDbContext>(options =>                              // Use a context per request.
    options.UseMySql(connection.ConnectionString,                                        // Give Pomelo the connection settings.
        new MySqlServerVersion(new Version(8, 0, 0))));                                  // Target MySQL 8.
builder.Services.AddWellnessJwt(builder.Configuration);                                  // Configure token creation and validation.
builder.Services.AddScoped<AuthService>();                                               // Verify credentials before creating a JWT.
builder.Services.AddScoped<RecordService>();                                             // Share one record service within each request.

void ConfigureOllama(HttpClient client)                                                  // Use the same Ollama server for text and image requests.
{                                                                                        // Configure each typed client when it is created.
    client.BaseAddress = new Uri(                                                        // Resolve the local model server.
        (builder.Configuration["OLLAMA_URL"] ?? "http://127.0.0.1:11434")                // Use localhost by default.
            .TrimEnd('/') + "/");                                                        // Keep one slash before relative paths.
    client.Timeout = TimeSpan.FromSeconds(120);                                          // Finish before the app times out after 130 seconds.
}                                                                                        // Each typed client uses this timeout.

builder.Services.AddHttpClient<ChatService>(ConfigureOllama);                            // Answer text questions with the configured chat model.
builder.Services.AddHttpClient<MealPhotoService>(ConfigureOllama);                       // Use a separate vision model for meal photos.
builder.Services.AddHttpClient<WellnessAgent>(ConfigureOllama);                          // Use the local chat model for agent planning.
builder.Services.AddControllers();                                                       // Enable controller routes and request validation.
builder.Services.AddEndpointsApiExplorer();                                              // Include the health endpoint in API discovery.
builder.Services.AddSwaggerGen();                                                        // Generate the API contract used by Swagger UI.

var app = builder.Build();                                                               // Build the application once before database setup.
using (var scope = app.Services.CreateScope())                                           // Startup runs outside a request, so it needs its own scope.
{                                                                                        // Finish database setup before accepting traffic.
    var db = scope.ServiceProvider.GetRequiredService<WellnessDbContext>();              // Use the same MySQL configuration as the controllers.
    await db.Database.EnsureCreatedAsync();                                              // Create the schema when the database is empty.
    await db.EnsureOptionalRecordFieldsAsync();                                          // Allow independent sleep and exercise on older installations.
    await db.EnsureMealsTableAsync();                                                    // Add Meals without dropping any tables.
    await db.EnsureRecommendationsTableAsync();                                          // Keep records while upgrading the schema.

    foreach (var name in new[] { "student1", "student2" })                               // Two accounts make it easy to test data isolation.
    {                                                                                    // Check each demo account independently.
        if (await db.Profiles.AnyAsync(p => p.Username == name)) continue;               // Keep existing passwords when the API restarts.
        var password = builder.Configuration["DEMO_PASSWORD"]                            // Read only when an account is missing.
            ?? throw new InvalidOperationException(                                      // Existing users keep their hashes.
                "Set DEMO_PASSWORD for initial account creation.");                      // Explain how to complete setup.
        if (password.Length < 8)                                                         // Require at least eight characters.
            throw new InvalidOperationException(                                         // Stop before creating the demo accounts.
                "DEMO_PASSWORD must have at least eight characters.");                   // Show the required length.
        var user = new Profile { Username = name };                                      // Create a profile for this missing username.
        user.PasswordHash = new PasswordHasher<Profile>().HashPassword(user, password);  // Save a salted password hash.
        db.Profiles.Add(user);                                                           // Queue the new account for insertion.
    }                                                                                    // Both accounts can be saved together.
    await db.SaveChangesAsync();                                                         // Commit only the profiles created above.
}                                                                                        // Release the startup database context.

app.UseExceptionHandler(handler => handler.Run(async context =>                          // Catch unhandled failures before they reach the phone.
{                                                                                        // Use the same JSON error shape for unexpected failures.
    context.Response.StatusCode = 500;                                                   // Signal an unexpected server error.
    await context.Response.WriteAsJsonAsync(                                             // Keep exception details in server logs.
        new { message = "Server error. Check the backend terminal." });                  // Tell the user where to look.
}));                                                                                     // Normal controller responses bypass this handler.

app.UseSwagger();                                                                        // Publish the generated OpenAPI document.
app.UseSwaggerUI();                                                                      // Open /swagger to try the routes.
app.UseAuthentication();                                                                 // Check the bearer token and active session.
app.UseAuthorization();                                                                  // Require a valid login except on explicitly public routes.
app.MapGet("/api/health", () => Results.Ok(new { service = "WellnessCA" }))              // Identify this API.
    .AllowAnonymous();                                                                   // Check connectivity before login.
app.MapControllers();                                                                    // Use the routes declared on each controller.
app.Run();                                                                               // Listen on the address supplied at launch.
