package us.snakepit.hylo.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import us.snakepit.hylo.core.database.dao.AgentProfileDao
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.database.entity.MachineEntity
import kotlin.coroutines.CoroutineContext

@Database(
    entities = [
        MachineEntity::class,
        AgentProfileEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class HyloDatabase : RoomDatabase() {

    abstract fun machineDao(): MachineDao

    abstract fun agentProfileDao(): AgentProfileDao

    companion object {
        const val DATABASE_NAME: String = "hylo.db"

        private val isBundledSqliteJniLoadable: Boolean by lazy {
            try {
                System.loadLibrary("sqliteJni")
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            }
        }

        /**
         * Returns [BundledSQLiteDriver] on Android devices/emulators (where `libsqliteJni.so` is packaged
         * from `sqlite-bundled-android`), falling back to [AndroidSQLiteDriver] under host-JVM Robolectric
         * unit tests where Bionic `.so` binaries are not on the Linux JVM `java.library.path`.
         */
        fun defaultDriver(): SQLiteDriver =
            if (isBundledSqliteJniLoadable) BundledSQLiteDriver() else AndroidSQLiteDriver()

        fun build(
            context: Context,
            databaseName: String = DATABASE_NAME,
            driver: SQLiteDriver = defaultDriver(),
            queryCoroutineContext: CoroutineContext = Dispatchers.IO,
        ): HyloDatabase = Room.databaseBuilder(
            context.applicationContext,
            HyloDatabase::class.java,
            databaseName,
        )
            .setDriver(driver)
            .setQueryCoroutineContext(queryCoroutineContext)
            .build()

        fun buildInMemory(
            context: Context,
            driver: SQLiteDriver = defaultDriver(),
            queryCoroutineContext: CoroutineContext = Dispatchers.IO,
        ): HyloDatabase = Room.inMemoryDatabaseBuilder(
            context.applicationContext,
            HyloDatabase::class.java,
        )
            .setDriver(driver)
            .setQueryCoroutineContext(queryCoroutineContext)
            .build()
    }
}
