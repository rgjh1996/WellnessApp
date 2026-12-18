using Microsoft.AspNetCore.Authentication;                                       // Retrieve the JWT accepted by the bearer handler.
using Microsoft.AspNetCore.Authorization;                                        // Permit login before a token has been issued.
using Microsoft.AspNetCore.Mvc;                                                  // Receive login and logout requests.
using WellnessApi.DTOs;                                                          // Bind the username and password from Android.
using WellnessApi.Services;                                                      // Verify credentials and revoke a login.

namespace WellnessApi.Controllers;                                               // Keep the mobile routes together.

[ApiController, Route("api/auth")]                                               // Share the login and logout route prefix.
public class AuthController : ControllerBase                                     // Author: ryan. Handle authentication requests.
{                                                                                // Separate HTTP responses from the login service.
    private readonly AuthService _authService;                                   // Validate the username and password.
    private readonly SessionService _sessions;                                   // End a specific login.

    public AuthController(AuthService authService, SessionService sessions)      // Constructor injection.
    {                                                                            // The services share the current request's database context.
        _authService = authService;                                              // Keep the login service.
        _sessions = sessions;                                                    // Keep the session service.
    }                                                                            // End constructor.

    [AllowAnonymous, HttpPost("login")]                                          // POST /api/auth/login.
    public async Task<IActionResult> Login(LoginRequest dto)                     // Read the Android login form.
    {                                                                            // Return a generic failure for incorrect credentials.
        var token = await _authService.LoginAsync(dto.Username, dto.Password);   // Verify and issue a JWT.
        if (token == null) return Unauthorized();                                // The credentials were rejected.
        Response.Headers.CacheControl = "no-store";                              // Keep tokens out of HTTP caches.
        return Ok(new { token });                                                // Android reads the token field.
    }                                                                            // End login.

    [HttpPost("logout")]                                                         // POST /api/auth/logout requires a valid bearer JWT.
    public async Task<IActionResult> Logout()                                    // End the current login only.
    {                                                                            // Use the authenticated token from this request.
        var token = await HttpContext.GetTokenAsync("access_token");             // Retrieve the validated JWT.
        if (token == null) return Unauthorized();                                // Do not proceed without a token.
        await _sessions.Logout(token);                                           // Revoke this login in MySQL.
        return NoContent();                                                      // Android clears its saved token after success.
    }                                                                            // End logout.
}                                                                                // End authentication routes.
