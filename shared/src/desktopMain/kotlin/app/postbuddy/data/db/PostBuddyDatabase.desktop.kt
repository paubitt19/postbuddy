package app.postbuddy.data.db

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import java.io.File

/** Mac: Datenbank im App-Datenordner, SQLite mitgeliefert (BundledSQLiteDriver). */
fun PostBuddyDatabase.Companion.create(dataDir: File): PostBuddyDatabase {
    dataDir.mkdirs()
    return Room.databaseBuilder<PostBuddyDatabase>(File(dataDir, FILE_NAME).absolutePath)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
}
