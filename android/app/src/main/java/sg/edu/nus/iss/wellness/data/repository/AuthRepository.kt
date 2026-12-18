package sg.edu.nus.iss.wellness.data.repository                         // Operations used by the activities.

import sg.edu.nus.iss.wellness.data.model.LoginRequest                  // LoginRequest data.
import sg.edu.nus.iss.wellness.data.model.LoginResponse                 // LoginResponse data.
import sg.edu.nus.iss.wellness.data.network.AuthApiService              // Calls to the backend.
import sg.edu.nus.iss.wellness.data.network.apiCall                     // Return a Result for the screen.

class AuthRepository(private val api: AuthApiService) {                 // Author: ryan. Follow the course repository pattern.

    suspend fun login(request: LoginRequest): Result<LoginResponse> =   // Validate login through backend.
        apiCall { api.login(request) }                                  // Use the shared error handling.

    suspend fun logout(token: String): Result<Unit> =                   // Revoke session.
        apiCall { api.logout(token) }                                   // Use the shared error handling.
}                                                                       // End AuthRepository.
