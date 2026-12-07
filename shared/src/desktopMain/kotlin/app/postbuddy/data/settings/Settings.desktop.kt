package app.postbuddy.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import java.util.Locale

/** Mac: Einstellungen als Datei im App-Datenordner. */
fun SettingsRepository(dataDir: File): SettingsRepository {
    dataDir.mkdirs()
    return SettingsRepository(
        PreferenceDataStoreFactory.create(produceFile = { File(dataDir, "$SETTINGS_STORE_NAME.preferences_pb") }),
    )
}

actual fun systemLanguage(): String = Locale.getDefault().language
