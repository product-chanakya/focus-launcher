package app.focushome.voice

/** The JNI functions in app/src/main/cpp/focusasr.c. Call them only through [Asr]. */
internal object AsrNative {
    init {
        System.loadLibrary("focusasr")
    }

    @JvmStatic external fun version(): Int
    @JvmStatic external fun load(asrPath: String, vadPath: String): Long
    @JvmStatic external fun sessionNew(models: Long, lang: String): Long
    @JvmStatic external fun push(session: Long, pcm: FloatArray, n: Int): String
    @JvmStatic external fun finish(session: Long): String
    @JvmStatic external fun sessionFree(session: Long)
    @JvmStatic external fun free(models: Long)
}
