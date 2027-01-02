package cc.joycreator.joybrush.android.timelapse

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.gl.CanvasPicture
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * JB-TIMELAPSE: while a person paints, a small picture of the board in hand is kept after each change; [open] lets them look back
 * through those and save them as a film. Pictures are taken between strokes only and dropped rather than waited for; they are
 * packed and written on a thread of their own. Looking back shows pictures: the drawing, its Undo and its file are never touched.
 */
class TimeLapse(
    private val activity: Activity,
    private val kit: ChromeKit,
    private val canvas: JbCanvasView,
    private val host: Host,
) {
    interface Host {
        /** The drawing's working file, or null for one that is not the person's (a test bench). */
        fun file(): File?
        fun boardInHand(): String?
        /** The person's choice in the settings. */
        fun keeps(): Boolean
        /** A finished film, on the main thread. It may come after the time-lapse was closed. */
        fun film(made: File, seconds: Int)
        fun say(words: String)
        /** The time-lapse came up or went. */
        fun openChanged()
        /** Where a film called [title] is written. */
        fun stage(title: String): File
        fun title(): String
    }

    private val ui = Handler(Looper.getMainLooper())
    private val rhythm = TimeLapseRhythm()
    private val fire = Runnable { take() }
    private var lastTop: WeakReference<Any>? = null
    private var lastRedo: List<WeakReference<Any>> = emptyList()
    private var busySince = 0L
    private var refused = 0
    private var closed = false
    @Volatile private var every = 1

    /** [io] only. */
    private var drawing: File? = null
    private val stores = HashMap<File, TimeLapseStore>()

    private var view: TimeLapseView? = null
    private var opening = false
    val isOpen: Boolean get() = view != null

    init {
        canvas.onStepsChanged = { undo, redo -> steps(undo, redo) }
        val app = activity.applicationContext
        io.execute { TimeLapses.tidy(app, System.currentTimeMillis()) }
    }

    fun close() {
        closed = true
        ui.removeCallbacksAndMessages(null)
        canvas.onStepsChanged = null
        shut()
    }

    private fun home(): File? = host.file()?.let { TimeLapses.of(activity, canvas.boardDocument?.id, it.name) }

    /** [io]: the pictures of [board] of the drawing at [home]. */
    private fun store(home: File, board: String?): TimeLapseStore {
        if (drawing != home) { stores.clear(); drawing = home; TimeLapses.opened(home) }
        val dir = TimeLapses.board(home, board)
        return stores.getOrPut(dir) { TimeLapseStore(dir) }
    }

    // ── while painting ──

    private fun steps(undo: List<Any>, redo: List<Any>) {
        if (closed) return
        val top = undo.lastOrNull()
        val isNew = top != null && redo.isEmpty() && top !== lastTop?.get() && lastRedo.none { it.get() === top }
        lastTop = top?.let { WeakReference(it) }
        lastRedo = redo.map { WeakReference(it) }
        if (isNew) shut()   // the drawing went on under it
        val home = home() ?: return
        io.execute { if (drawing == home) stores.values.forEach { it.steps(undo, redo) } }
        if (!host.keeps() || !isNew) { rhythm.forget(); ui.removeCallbacks(fire); return }
        refused = 0
        rhythm.changed(SystemClock.uptimeMillis())
        soon()
    }

    /** A stroke ended, with or without a change. */
    fun strokeEnded() { if (rhythm.owed > 0) soon() }

    private fun soon() {
        ui.removeCallbacks(fire)
        val wait = rhythm.wait(SystemClock.uptimeMillis(), every) ?: return
        if (wait == 0L) take() else ui.postDelayed(fire, wait)
    }

    private fun take() {
        val now = SystemClock.uptimeMillis()
        if (closed || !host.keeps() || canvas.strokeInProgress) return   // the stroke's end asks again
        if (busySince != 0L && now - busySince < LOST_MS) return
        val home = home() ?: return
        val shows = rhythm.owed
        val top = lastTop
        busySince = now
        canvas.takePicture(host.boardInHand(), LONG_SIDE) { p ->
            busySince = 0L
            if (closed) return@takePicture
            if (p == null) {
                if (refused++ < REFUSALS) ui.postDelayed(fire, TimeLapseRhythm.REST_MS) else rhythm.forget()
                return@takePicture
            }
            rhythm.taken(shows)
            io.execute { keep(home, p, top) }
            if (rhythm.owed > 0) soon()
        }
    }

    /** [top]: the newest step, for a store that its first picture opens and that has heard of none. */
    private fun keep(home: File, p: CanvasPicture, top: WeakReference<Any>?) {
        val started = SystemClock.uptimeMillis()
        try {
            val s = store(home, p.board)
            val out = ByteArrayOutputStream(64 * 1024)
            bitmapOf(p).run { compress(Bitmap.CompressFormat.JPEG, QUALITY, out); recycle() }
            if (!s.knowsSteps) top?.get()?.let { s.steps(listOf(it), emptyList()) }
            val kept = s.add(out.toByteArray(), p.rect.x, p.rect.y, p.rect.w, p.rect.h, p.step)
            every = s.every
            Log.i(TAG, "picture ${p.w}x${p.h} ${out.size() / 1024} KB, drawing thread %.1f + %.1f ms, packed in %d ms%s; %d kept, %d KB"
                .format(java.util.Locale.ROOT, p.drawMs, p.fetchMs, SystemClock.uptimeMillis() - started, if (kept) "" else ", NOT kept", s.shown().size, s.bytes() / 1024))
        } catch (e: RuntimeException) { Log.w(TAG, "a picture was not kept", e) } catch (e: OutOfMemoryError) { Log.w(TAG, "no memory for a picture", e) }
    }

    /** As it shows on white: a film has no see-through. (A page has paper; only a screen drawing has none.) */
    private fun bitmapOf(p: CanvasPicture): Bitmap {
        val raw = Bitmap.createBitmap(p.w, p.h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(ByteBuffer.wrap(p.rgba)) }
        val out = Bitmap.createBitmap(p.w, p.h, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(raw, 0f, 0f, null) }
        raw.recycle()
        return out
    }

    // ── looking back ──

    /** One picture of the time-lapse: a kept one, or the drawing as it is now. */
    internal class Seen(val file: File?, val now: Bitmap?, val page: IntArray) {
        fun bitmap(): Bitmap? = now ?: BitmapFactory.decodeFile(file!!.path)
    }

    /** Opens it over [root]. */
    fun open(root: ViewGroup) {
        if (closed || opening || view != null) return
        opening = true
        ui.removeCallbacks(fire)
        val home = home()
        val board = host.boardInHand()
        var answered = false
        fun withNow(p: CanvasPicture?) {
            if (answered || closed) return
            answered = true
            io.execute {
                val seen = ArrayList<Seen>()
                try {
                    if (home != null) {
                        val s = store(home, p?.board ?: board)
                        s.shown().mapTo(seen) { Seen(s.file(it), null, intArrayOf(it.x, it.y, it.w, it.h)) }
                        if (p != null && seen.isNotEmpty()) {
                            if (s.showsNow()) seen.removeAt(seen.lastIndex)
                            seen += Seen(null, bitmapOf(p), intArrayOf(p.rect.x, p.rect.y, p.rect.w, p.rect.h))
                        }
                    }
                } catch (e: RuntimeException) { Log.w(TAG, "not read", e) }
                ui.post { opening = false; if (!closed && view == null) show(root, seen) }
            }
        }
        if (home == null) { withNow(null); return }
        canvas.takePicture(board, LONG_SIDE) { withNow(it) }
        ui.postDelayed({ withNow(null) }, NOW_MS)
    }

    private fun show(root: ViewGroup, seen: List<Seen>) {
        val paper = if (canvas.seeThrough) Color.WHITE else canvas.paperArgb
        val v = TimeLapseView(activity, kit, seen, paper, if (host.keeps()) NOTHING_YET else NOTHING_KEPT,
            canSave = JbFilmMaker.installed() != null, onClose = ::shut) { seconds, progress -> film(seen, paper, seconds, progress) }
        view = v
        root.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        host.openChanged()
    }

    /** Back to the drawing. False when it was not open. */
    fun shut(): Boolean {
        val v = view ?: return false
        view = null
        v.stop()
        (v.parent as? ViewGroup)?.removeView(v)
        if (!closed) { host.openChanged(); if (rhythm.owed > 0) soon() }
        return true
    }

    /** Back: what stands over the picture first. */
    fun back(): Boolean = view?.let { it.back() || shut() } ?: false

    fun paused() { view?.stop() }

    // ── the film ──

    private fun film(seen: List<Seen>, paper: Int, seconds: Int?, progress: (Float?) -> Unit): () -> Unit {
        val stop = AtomicBoolean()
        val maker = JbFilmMaker.installed() ?: return {}
        val out = host.stage(host.title() + " time-lapse.mp4")
        Thread({
            val frame = TimeLapseFrame(seen.map { it.page })
            val plan = TimeLapseFilm.plan(seen.size, seconds)
            val (w, h) = frame.filmSize()
            val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val on = Canvas(picture)
            val px = IntArray(w * h)
            val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
            val whole = fitted(frame, w.toFloat(), h.toFloat())
            val problem = try {
                maker.film(out, w, h, TimeLapseFilm.FPS, IntArray(plan.size) { plan[it][1] }, object : JbFilmMaker.Pictures {
                    override fun at(i: Int): IntArray {
                        // One that was thinned out meanwhile: the one before it stands a little longer.
                        seen[plan[i][0]].bitmap()?.let { b ->
                            on.drawColor(paper)
                            on.drawBitmap(b, null, placed(frame, plan[i][0], whole), smooth)
                            if (seen[plan[i][0]].now == null) b.recycle()
                            picture.getPixels(px, 0, w, 0, 0, w, h)
                        }
                        return px
                    }
                    override fun goOn(done: Float): Boolean { ui.post { progress(done) }; return !stop.get() }
                })
                null
            } catch (e: Exception) { e } catch (e: OutOfMemoryError) { e }
            picture.recycle()
            if (problem != null) {
                cc.joycreator.joybrush.android.board.FolderExport.discard(out)
                if (!stop.get()) Log.w(TAG, "no film", problem)
            }
            Handler(Looper.getMainLooper()).post {
                progress(null)
                when {
                    problem == null -> host.film(out, plan.sumOf { it[1] } / TimeLapseFilm.FPS)
                    !stop.get() -> host.say("The video couldn't be made on this phone. Your drawing and its time-lapse are safe.")
                }
            }
        }, "jb-lapse-film").start()
        return { stop.set(true) }
    }

    internal companion object {
        private const val TAG = "JoyBrushLapse"
        private const val LONG_SIDE = 960
        private const val QUALITY = 85
        /** An answer that has not come by then never will: the graphics were lost under it. */
        private const val LOST_MS = 10_000L
        private const val NOW_MS = 2_500L
        /** How often in a row a picture may be refused (running water) before its change goes without one. */
        private const val REFUSALS = 60

        private const val NOTHING_YET = "Nothing to look back on yet. From now on JoyBrush keeps a small picture after each change you make here. " +
            "What was painted earlier has none."
        private const val NOTHING_KEPT = "The time-lapse is switched off, so nothing was kept. Turn on \"Keep a time-lapse\" in Joybot's Screen menu, then paint."

        private val io = Executors.newSingleThreadExecutor { r ->
            Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "jb-lapse")
        }

        /** The frame as large as it goes in the middle of [w] x [h]. */
        fun fitted(f: TimeLapseFrame, w: Float, h: Float): RectF {
            val by = minOf(w / f.w, h / f.h)
            return RectF((w - f.w * by) / 2, (h - f.h * by) / 2, (w + f.w * by) / 2, (h + f.h * by) / 2)
        }

        fun placed(f: TimeLapseFrame, i: Int, whole: RectF): RectF = f.place(i).let { p ->
            RectF(whole.left + p[0] * whole.width(), whole.top + p[1] * whole.height(), whole.left + p[2] * whole.width(), whole.top + p[3] * whole.height())
        }
    }
}
