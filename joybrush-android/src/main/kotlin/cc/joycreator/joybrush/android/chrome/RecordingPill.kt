package cc.joycreator.joybrush.android.chrome

import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.TextView
import cc.joycreator.joybrush.android.JbScreenRecorder

/**
 * EVD-i: while the screen records, a small pill at the top centre says so: a red dot, how long, and "Stop". A tap
 * stops it. It shows only while a recording runs (started here, from Capture or from Joybot) and tells the person
 * where the video went when it ends.
 */
class RecordingPill(private val kit: ChromeKit) : TextView(kit.context) {

    /** DAY-11: the pill beside this one: pauses the recording, or goes on with it. */
    val pause = TextView(context).apply {
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(kit.p.drawerInk)
        kit.words(this)
        background = GradientDrawable().apply { cornerRadius = kit.dp(40f); setColor(kit.chrome()) }
        setPadding(kit.dpi(16f), 0, kit.dpi(16f), 0)
        minWidth = kit.dpi(84f)   // the row keeps still when the word changes
        visibility = View.GONE
        setOnClickListener { if (last == JbScreenRecorder.PAUSED) JbScreenRecorder.resume(context) else JbScreenRecorder.pause(context) }
    }

    private var watch: AutoCloseable? = null
    private var last = JbScreenRecorder.IDLE
    private val tick = object : Runnable {
        override fun run() { refresh(); if (last == JbScreenRecorder.RECORDING) postDelayed(this, 1000L) }
    }

    init {
        textSize = 14f
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(kit.p.drawerInk)
        kit.words(this)
        background = GradientDrawable().apply { cornerRadius = kit.dp(40f); setColor(kit.chrome()) }
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(kit.p.stateDestroy)
            setSize(kit.dpi(9f), kit.dpi(9f))
        }
        setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
        compoundDrawablePadding = kit.dpi(8f)
        setPadding(kit.dpi(14f), 0, kit.dpi(16f), 0)
        kit.label(this, "Stop recording the screen")
        visibility = View.GONE
        setOnClickListener { JbScreenRecorder.stop(context) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        last = JbScreenRecorder.state(context)
        watch = JbScreenRecorder.watch(context, Runnable { refresh() })
        removeCallbacks(tick); post(tick)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        try { watch?.close() } catch (_: Exception) { }
        watch = null
        super.onDetachedFromWindow()
    }

    private fun refresh() {
        val now = JbScreenRecorder.state(context)
        if (last != JbScreenRecorder.IDLE && now == JbScreenRecorder.IDLE) {
            JbPopups.note(context, "Recording saved in your Library.", JbNoteKind.DONE, long = true)
        }
        val wasTicking = last == JbScreenRecorder.RECORDING
        last = now
        visibility = if (now == JbScreenRecorder.IDLE) View.GONE else View.VISIBLE
        pause.visibility = visibility
        val paused = now == JbScreenRecorder.PAUSED
        pause.text = if (paused) "Go on" else "Pause"
        kit.label(pause, if (paused) "Go on recording, in the same video" else "Pause the recording; the same video goes on when you tap again")
        text = when (now) {
            JbScreenRecorder.PAUSED -> "Paused  ·  Stop"
            JbScreenRecorder.RECORDING -> "${clock()}  ·  Stop"
            else -> ""
        }
        if (now == JbScreenRecorder.RECORDING && !wasTicking) { removeCallbacks(tick); postDelayed(tick, 1000L) }
    }

    /** m:ss since the recording began (its pauses left out), or just "Recording" when the start is unknown. */
    private fun clock(): String {
        val at = JbScreenRecorder.startedAt()
        if (at <= 0L) return "Recording"
        val s = ((SystemClock.elapsedRealtime() - at) / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(s / 60, s % 60)
    }
}
