package app.postbuddy.data.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import kotlinx.coroutines.Dispatchers

/** Android: dieselbe Datei wie bisher (postbuddy.db), System-SQLite über den Android-Treiber. */
fun PostBuddyDatabase.Companion.create(context: Context): PostBuddyDatabase {
    val app = context.applicationContext
    return Room.databaseBuilder<PostBuddyDatabase>(app, app.getDatabasePath(FILE_NAME).absolutePath)
        .setDriver(AndroidSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
}
