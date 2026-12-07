package app.postbuddy.platform

actual object Log {
    private fun print(level: Char, tag: String, message: String, error: Throwable?): Int {
        System.err.println("$level/$tag: $message")
        error?.printStackTrace()
        return 0
    }

    actual fun i(tag: String, message: String): Int = print('I', tag, message, null)
    actual fun w(tag: String, message: String, error: Throwable?): Int = print('W', tag, message, error)
    actual fun e(tag: String, message: String, error: Throwable?): Int = print('E', tag, message, error)
}
