package sg.edu.nus.iss.wellness.data.repository                                                // Operations used by the activities.

import sg.edu.nus.iss.wellness.data.model.RecordRequest                                        // RecordRequest data.
import sg.edu.nus.iss.wellness.data.model.WellnessRecord                                       // WellnessRecord data.
import sg.edu.nus.iss.wellness.data.network.RecordApiService                                   // Calls to the backend.
import sg.edu.nus.iss.wellness.data.network.apiCall                                            // Return a Result for the screen.

class RecordRepository(private val api: RecordApiService) {                                    // Author: ryan. Follow the course repository pattern.

    suspend fun getRecords(token: String): Result<List<WellnessRecord>> =                      // Load saved wellness records.
        apiCall { api.getRecords(token) }                                                      // Use the shared error handling.

    suspend fun createRecord(token: String, request: RecordRequest): Result<WellnessRecord> =  // Create record.
        apiCall { api.createRecord(token, request) }                                           // Use the shared error handling.

    suspend fun updateRecord(                                                                  // Update an existing record.
        token: String, id: Int, request: RecordRequest                                         // Session, record and new values.
    ): Result<WellnessRecord> =                                                                // Return the updated record.
        apiCall { api.updateRecord(token, id, request) }                                       // Use the shared error handling.

    suspend fun deleteRecord(token: String, id: Int): Result<Unit> =                           // Delete selected record.
        apiCall { api.deleteRecord(token, id) }                                                // Use the shared error handling.
}                                                                                              // End RecordRepository.
