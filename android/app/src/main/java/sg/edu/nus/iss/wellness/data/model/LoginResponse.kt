package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class LoginResponse(                    // Author: ryan. signed JWT from the backend.
    val token: String                        // Signed JWT returned by the backend.
)                                            // End LoginResponse.
