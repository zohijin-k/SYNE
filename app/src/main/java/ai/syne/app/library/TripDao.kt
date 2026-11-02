package ai.syne.app.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface TripDao {
    @Insert suspend fun insertTrip(trip: TripEntity): Long
    @Insert suspend fun insertSamples(rows: List<TripSampleEntity>)
    @Insert suspend fun insertNotes(rows: List<NoteEntity>)

    @Transaction
    suspend fun insertFull(trip: TripEntity, samples: List<TripSampleEntity>, notes: List<NoteEntity>): Long {
        val id = insertTrip(trip)
        insertSamples(samples.map { it.copy(tripId = id) })
        insertNotes(notes.map { it.copy(tripId = id) })
        return id
    }

    @Query("SELECT * FROM trips WHERE id = :id") suspend fun trip(id: Long): TripEntity?
    @Query("SELECT * FROM trips ORDER BY id DESC") suspend fun all(): List<TripEntity>
    @Query("SELECT COUNT(*) FROM trip_samples WHERE tripId = :id") suspend fun sampleCount(id: Long): Int
    @Query("SELECT COUNT(*) FROM trip_notes WHERE tripId = :id") suspend fun noteCount(id: Long): Int
    @Query("SELECT AVG(smoothness) FROM trip_samples WHERE tripId = :id") suspend fun avgSmoothness(id: Long): Float?
}
