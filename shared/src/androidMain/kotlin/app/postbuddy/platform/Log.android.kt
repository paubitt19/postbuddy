package app.postbuddy.platform

actual object Log {
    actual fun i(tag: String, message: String): Int = android.util.Log.i(tag, message)
    actual fun w(tag: String, message: String, error: Throwable?): Int = android.util.Log.w(tag, message, error)
    actual fun e(tag: String, message: String, error: Throwable?): Int = android.util.Log.e(tag, message, error)
}
