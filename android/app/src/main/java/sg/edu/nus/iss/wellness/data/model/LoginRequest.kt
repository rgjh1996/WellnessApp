package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class LoginRequest(                     // Author: ryan. login payload.
    val username: String,                    // Account name entered on the login screen.
    val password: String                     // Sent only when signing in.
)                                            // End LoginRequest.
