package app.postbuddy.data.settings

import android.content.Context
import android.content.res.Resources
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import java.util.Locale

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = SETTINGS_STORE_NAME)

/** Android: derselbe DataStore wie bisher (files/datastore/settings.preferences_pb). */
fun SettingsRepository(context: Context): SettingsRepository =
    SettingsRepository(context.applicationContext.settingsDataStore)

actual fun systemLanguage(): String {
    val system = Resources.getSystem().configuration.locales
    return if (system.isEmpty) Locale.getDefault().language else system[0].language
}
