using Microsoft.EntityFrameworkCore;                                                   // Map C# entities to MySQL with EF Core.
using WellnessApi.Models;                                                              // Use the six entity types defined in Models.
namespace WellnessApi.Data;                                                            // Keep database configuration in one place.

public class WellnessDbContext(DbContextOptions<WellnessDbContext> options)            // Author: ryan. Share one context per request.
    : DbContext(options)                                                               // Use the database configured in Program.cs.
{                                                                                      // Each DbSet maps to a table with the same name.

    public DbSet<Profile> Profiles { get; set; }                                       // Profiles contain login names and password hashes.
    public DbSet<LoginSession> Sessions { get; set; }                                  // Sessions link a token hash to its owner and expiry.
    public DbSet<WellnessRecord> Records { get; set; }                                 // Wellness logs include rows hidden by soft deletion.
    public DbSet<ChatMessage> Messages { get; set; }                                   // Each row contains one question and its reply.
    public DbSet<Meal> Meals { get; set; }                                             // Only confirmed entries count toward meal totals.
    public DbSet<Recommendation> Recommendations { get; set; }                         // Only suggestions the user authorised.

    protected override void OnModelCreating(ModelBuilder model)                        // Define keys, relationships and lookup indexes.
    {                                                                                  // One profile can own many rows in each child table.
        model.Entity<Profile>().HasIndex(p => p.Username).IsUnique();                  // Login must identify at most one profile.
        model.Entity<LoginSession>().HasOne<Profile>()                                 // Track each login separately.
            .WithMany().HasForeignKey(p => p.ProfileId);                               // A profile can own many sessions.
        model.Entity<WellnessRecord>().HasOne<Profile>()                               // Require an owner for each record.
            .WithMany().HasForeignKey(p => p.ProfileId);                               // A profile can own many records.
        model.Entity<ChatMessage>().HasOne<Profile>()                                  // Link each reply to the person who asked.
            .WithMany().HasForeignKey(p => p.ProfileId);                               // A profile can own many messages.
        model.Entity<Meal>().HasOne<Profile>()                                         // Associate meals with their owner.
            .WithMany().HasForeignKey(m => m.ProfileId);                               // A profile can own many meals.
        model.Entity<Recommendation>().HasOne<Profile>()                               // Keep suggestions per profile.
            .WithMany().HasForeignKey(r => r.ProfileId);                               // A profile can own many suggestions.
        model.Entity<Recommendation>().HasIndex(r => new { r.ProfileId, r.Goal });     // Find the last suggestion for a goal.
        model.Entity<Meal>().HasIndex(m => new { m.ProfileId, m.Date });               // Index the two fields used to load a user's week.
    }                                                                                  // EF applies this model when creating a fresh database.

    public async Task EnsureOptionalRecordFieldsAsync()                                // Upgrade the original combined records table once.
    {                                                                                  // EnsureCreated already makes the new columns nullable on fresh databases.
        const string check = "SELECT 1 AS `Value` FROM information_schema.COLUMNS " +  // Ask the current database about its schema.
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'Records' " +            // Limit the check to the wellness log.
            "AND COLUMN_NAME IN ('SleepHours', 'Activity', 'ExerciseMinutes') " +      // Only these three fields are optional.
            "AND IS_NULLABLE = 'NO'";                                                  // The old table required all three.
        if (!await Database.SqlQueryRaw<int>(check).AnyAsync()) return;                // Avoid repeating the ALTER on later starts.

        const string upgrade = "ALTER TABLE `Records` " +                              // A single change keeps IDs, owners and historical readings intact.
            "MODIFY COLUMN SleepHours DOUBLE NULL, " +                                 // Existing zero hours remain measured zero hours.
            "MODIFY COLUMN Activity VARCHAR(100) NULL, " +                             // No rest label is needed when only sleep was recorded.
            "MODIFY COLUMN ExerciseMinutes INT NULL";                                  // A missing duration must differ from zero.
        await Database.ExecuteSqlRawAsync(upgrade);                                    // Keep every old row, including soft-deleted records.
    }                                                                                  // The app starts accepting requests after this completes.

    public Task EnsureMealsTableAsync()                                                // EnsureCreated skips databases that already contain tables.
    {                                                                                  // Add Meals without changing older rows.
        const string sql = "CREATE TABLE IF NOT EXISTS Meals (" +                      // Repeated startups leave an existing Meals table intact.
            "Id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, " +                           // Let MySQL assign unique IDs.
            "ProfileId INT NOT NULL, `Date` DATE NOT NULL, " +                         // Use a date without a time or UTC conversion.
            "Name VARCHAR(100) NOT NULL, Calories INT NOT NULL, " +                    // Store the reviewed name and whole kcal.
            "INDEX IX_Meals_ProfileId_Date (ProfileId, `Date`), " +                    // Match the weekly lookup index defined above.
            "FOREIGN KEY (ProfileId) REFERENCES Profiles(Id) ON DELETE CASCADE" +      // Mirror EF's required relationship when a profile is removed.
            ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";                                 // Support Unicode meal names.
        return Database.ExecuteSqlRawAsync(sql);                                       // Run the fixed SQL without interpolating request data.
    }                                                                                  // Existing profiles and wellness logs are preserved.

    public Task EnsureRecommendationsTableAsync()                                      // Upgrade existing installs that already have Meals.
    {                                                                                  // EnsureCreated only initialises a new database.
        const string sql = "CREATE TABLE IF NOT EXISTS Recommendations (" +            // Never replace a user's table.
            "Id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, ProfileId INT NOT NULL, " +   // Each suggestion belongs to a user.
            "Goal VARCHAR(12) NOT NULL, Tip VARCHAR(32) NOT NULL, " +                  // Record the focus and selected advice.
            "Summary LONGTEXT NOT NULL, CreatedAt DATETIME(6) NOT NULL, " +            // Preserve the original result and timestamp.
            "INDEX IX_Recommendations_ProfileId_Goal (ProfileId, Goal), " +            // Speed up the optional history tool.
            "FOREIGN KEY (ProfileId) REFERENCES Profiles(Id) ON DELETE CASCADE" +      // Match the profile relationship in EF.
            ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";                                 // Support multilingual text.
        return Database.ExecuteSqlRawAsync(sql);                                       // Fixed SQL without user input.
    }                                                                                  // Existing accounts, records and chat messages stay intact.
}                                                                                      // End context.
