package app.postbuddy.platform

/** Protokoll (Android: Logcat, Mac: Standardfehler). Gleiche Form wie android.util.Log. */
expect object Log {
    fun i(tag: String, message: String): Int
    fun w(tag: String, message: String, error: Throwable? = null): Int
    fun e(tag: String, message: String, error: Throwable? = null): Int
}
