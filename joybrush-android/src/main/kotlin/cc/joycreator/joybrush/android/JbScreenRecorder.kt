package cc.joycreator.joybrush.android

import android.content.Context

/**
 * EVD-i: record a lecture from inside JoyBrush. The screen recorder lives in the app (Capture's), which this module
 * cannot see, so the app installs a [Host] at start-up and JoyBrush only asks it to start, stop and say what it is
 * doing. With no host (JoyBrush alone) the Files menu has no record row. Never throws into JoyBrush.
 */
object JbScreenRecorder {

    const val IDLE = 0
    const val RECORDING = 1
    const val PAUSED = 2

    interface Host {
        /** [IDLE], [RECORDING] or [PAUSED]. */
        fun state(context: Context): Int

        /** `SystemClock.elapsedRealtime()` the running recording would have begun at without its pauses; 0 if unknown. */
        fun startedAt(): Long

        /** Android asks to allow it (the person's own tap, never a script's), then the recording begins. */
        fun start(context: Context, withSound: Boolean)

        fun stop(context: Context)

        /** DAY-11: the same video goes on after [resume]. */
        fun pause(context: Context) {}
        fun resume(context: Context) {}

        /** [onChange] runs on the main thread whenever a recording starts, pauses, resumes or stops, until closed. */
        fun watch(context: Context, onChange: Runnable): AutoCloseable
    }

    @Volatile private var host: Host? = null

    /** The app's recorder; null takes it away (tests). */
    @JvmStatic fun install(h: Host?) { host = h }

    @JvmStatic fun installed(): Boolean = host != null

    fun state(context: Context): Int = try { host?.state(context) ?: IDLE } catch (_: RuntimeException) { IDLE }

    fun startedAt(): Long = try { host?.startedAt() ?: 0L } catch (_: RuntimeException) { 0L }

    fun start(context: Context, withSound: Boolean) { try { host?.start(context, withSound) } catch (_: RuntimeException) { } }

    fun stop(context: Context) { try { host?.stop(context) } catch (_: RuntimeException) { } }

    fun pause(context: Context) { try { host?.pause(context) } catch (_: RuntimeException) { } }

    fun resume(context: Context) { try { host?.resume(context) } catch (_: RuntimeException) { } }

    fun watch(context: Context, onChange: Runnable): AutoCloseable =
        try { host?.watch(context, onChange) } catch (_: RuntimeException) { null } ?: AutoCloseable { }
}
