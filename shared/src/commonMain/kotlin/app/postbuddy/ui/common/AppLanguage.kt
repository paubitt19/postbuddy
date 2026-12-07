package app.postbuddy.ui.common

import app.postbuddy.ui.platform.PlatformUi

/** App-Sprache unabhängig von der Systemsprache (Android 13+ und Mac). "" = wie das System. */
object AppLanguage {
    val choices = listOf("", "de", "en")

    fun isSupported(context: PlatformUi): Boolean = context.languageSwitchSupported

    fun current(context: PlatformUi): String = context.currentLanguage()

    fun set(context: PlatformUi, tag: String) = context.setLanguage(tag)
}
