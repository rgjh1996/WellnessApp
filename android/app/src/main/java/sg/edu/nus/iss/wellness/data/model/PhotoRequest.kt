package sg.edu.nus.iss.wellness.data.model   // Kotlin data shared with the API.

data class PhotoRequest(                     // Author: ryan. A small JPEG for local vision processing.
    val imageBase64: String                  // Resized JPEG encoded for JSON.
)                                            // End PhotoRequest.
