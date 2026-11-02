package ai.syne.app.library

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TripEntity::class, TripSampleEntity::class, NoteEntity::class,
        PlaceEntity::class, AlbumEntity::class, TagEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class SyneDatabase : RoomDatabase() {
    abstract fun trips(): TripDao

    companion object {
        fun create(context: Context): SyneDatabase =
            Room.databaseBuilder(context.applicationContext, SyneDatabase::class.java, "syne.db").build()
    }
}
