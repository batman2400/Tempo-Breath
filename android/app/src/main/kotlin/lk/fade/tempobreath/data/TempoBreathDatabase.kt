package lk.fade.tempobreath.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [SessionEntity::class, WindowEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class TempoBreathDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao

    companion object {
        const val DATABASE_NAME = "tempobreath.db"

        /** Registered explicit migrations for future schema versions (no destructive fallback). */
        val MIGRATIONS: Array<Migration> = emptyArray()

        fun create(context: Context): TempoBreathDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                TempoBreathDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(*MIGRATIONS)
                .build()

        fun createInMemory(context: Context): TempoBreathDatabase =
            Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                TempoBreathDatabase::class.java,
            ).build()
    }
}
