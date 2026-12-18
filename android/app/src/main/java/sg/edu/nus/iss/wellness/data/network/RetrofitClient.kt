package sg.edu.nus.iss.wellness.data.network                                                   // Retrofit and HTTP endpoints.

import java.io.IOException                                                                     // Handle lost connections.
import java.util.concurrent.TimeUnit                                                           // Express timeouts in seconds.
import kotlinx.coroutines.CancellationException                                                // Let a closed screen cancel its requests.
import kotlinx.coroutines.Dispatchers                                                          // Use the IO dispatcher for network work.
import kotlinx.coroutines.withContext                                                          // Return to the caller after a request.
import okhttp3.OkHttpClient                                                                    // Connect to the chosen server.
import org.json.JSONObject                                                                     // Read a short API error.
import retrofit2.HttpException                                                                 // Inspect unsuccessful HTTP responses.
import retrofit2.Retrofit                                                                      // Create typed API services.
import retrofit2.converter.gson.GsonConverterFactory                                           // Convert JSON into Kotlin data classes.

class RetrofitClient(private val host: String) {                                               // Author: ryan. One configuration for the selected connection.
    private val okHttpClient: OkHttpClient by lazy {                                           // Create the client on the first request.
        val builder = OkHttpClient.Builder()                                                   // Keep passwords and wellness data out of HTTP logs.
            .connectTimeout(5, TimeUnit.SECONDS)                                               // Report an offline PC promptly.
            .readTimeout(130, TimeUnit.SECONDS)                                                // A local model may need time to load.
            .followRedirects(false)                                                            // Keep the JWT on the selected endpoint.
        if (host != "usb" && host != "emulator") {                                             // Wi-Fi uses the PC's private address.
            builder.dns { name ->                                                              // Keep the certificate name stable when the IP changes.
                require(name == "wellness.home.arpa")                                          // Only resolve the trusted name.
                listOf(java.net.InetAddress.getByName(host))                                   // The connection form validates the address.
            }                                                                                  // End Wi-Fi setup.
        }                                                                                      // USB and emulator use their default routes.
        builder.build()                                                                        // Share the connection across all services in this client.
    }                                                                                          // End OkHttp client.

    private val retrofit: Retrofit by lazy {                                                   // Match the walkthrough's lazy Retrofit builder.
        val baseUrl = when (host) {                                                            // Allow physical phones and emulators.
            "usb" -> "http://127.0.0.1:5211/"                                                  // adb reverse forwards this local port.
            "emulator" -> "http://10.0.2.2:5211/"                                              // Android Studio emulator host.
            else -> "https://wellness.home.arpa:5212/"                                         // Verify the paired PC over Wi-Fi.
        }                                                                                      // End address selection.
        Retrofit.Builder()                                                                     // Configure Retrofit once.
            .baseUrl(baseUrl)                                                                  // Each service adds its own route.
            .client(okHttpClient)                                                              // Use the connection settings above.
            .addConverterFactory(GsonConverterFactory.create())                                // Read and write JSON.
            .build()                                                                           // Ready for the service interfaces.
    }                                                                                          // End Retrofit setup.

    val authApi: AuthApiService by lazy { retrofit.create(AuthApiService::class.java) }        // Auth endpoints.
    val recordApi: RecordApiService by lazy { retrofit.create(RecordApiService::class.java) }  // Record endpoints.
    val chatApi: ChatApiService by lazy { retrofit.create(ChatApiService::class.java) }        // Chat endpoints.
    val agentApi: AgentApiService by lazy { retrofit.create(AgentApiService::class.java) }     // Agent endpoints.
    val mealApi: MealApiService by lazy { retrofit.create(MealApiService::class.java) }        // Meal endpoints.
}                                                                                              // End RetrofitClient.

class ApiException(val status: Int, message: String) : Exception(message)                      // Author: ryan. Preserve HTTP status for login.

suspend fun <T> apiCall(block: suspend () -> T): Result<T> = withContext(Dispatchers.IO) {     // Course helper for all repositories.
    try {                                                                                      // Turn each response into one success or failure.
        Result.success(block())                                                                // Return the converted body or Unit.
    } catch (e: CancellationException) {                                                       // The activity was closed.
        throw e                                                                                // Cancellation should stop the request.
    } catch (e: HttpException) {                                                               // The server returned an error.
        Result.failure(ApiException(e.code(), httpMessage(e)))                                 // Allow the screen to handle a revoked session.
    } catch (e: IOException) {                                                                 // A connection can fail or time out.
        val message = "Cannot reach the PC. Check the backend and connection."                 // Connection hint.
        Result.failure(IOException(message, e))                                                // Preserve the original cause.
    } catch (e: Exception) {                                                                   // Includes invalid response formats.
        Result.failure(e)                                                                      // Let the caller show its fallback message.
    }                                                                                          // End failure handling.
}                                                                                              // End apiCall.

private fun httpMessage(e: HttpException): String {                                            // Handle plain text and ASP.NET validation errors.
    val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull().orEmpty()       // Read once.
    if (body.isNotBlank() && !body.trimStart().startsWith("{")) return body.take(250)          // Plain text from the controller.
    val json = runCatching { JSONObject(body) }.getOrNull()                                    // Parse a JSON error when present.
    val detail = json?.optString("detail").orEmpty()                                           // Read a detailed API error.
        .ifBlank { json?.optString("message").orEmpty() }                                      // Try the shorter error message.
    return detail.ifBlank { json?.optString("title").orEmpty() }                               // Try the error title.
        .ifBlank { "Server error (HTTP ${e.code()})." }                                        // Fall back to the HTTP status.
}                                                                                              // End error text.
