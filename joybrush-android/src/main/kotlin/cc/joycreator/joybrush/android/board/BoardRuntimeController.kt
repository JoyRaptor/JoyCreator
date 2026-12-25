package cc.joycreator.joybrush.android.board

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.LruCache
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import cc.joycreator.joybrush.androidkit.gl.TileLimits
import cc.joycreator.joybrush.core.anim.ClipPlaybackScheduler
import cc.joycreator.joybrush.core.anim.PlaybackClock
import cc.joycreator.joybrush.core.anim.PlayMode
import cc.joycreator.joybrush.core.anim.FilmStrip
import cc.joycreator.joybrush.core.anim.FrameTweenToggle
import cc.joycreator.joybrush.core.anim.TweenFrameSample
import cc.joycreator.joybrush.core.anim.TweenPlayback
import cc.joycreator.joybrush.core.chrome.FrameStripScroll
import cc.joycreator.joybrush.core.chrome.BoardChromeIdentity
import cc.joycreator.joybrush.core.chrome.BoardChromePenFade
import cc.joycreator.joybrush.core.chrome.IconContrast
import cc.joycreator.joybrush.core.chrome.BoardChromeLayout as Chrome
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.view.ViewTransform
import cc.joycreator.joybrush.core.sprite.SpriteBoard
import cc.joycreator.joybrush.core.sprite.SpriteGridMath
import cc.joycreator.joybrush.core.sprite.CellRoll
import java.util.UUID
import kotlin.math.*

/** UI-only board selection and transient previews. Content transactions belong to the canvas. */
class BoardRuntimeController(private val context: Context, private val parent: FrameLayout, private val host: Host) {
    interface Host {
        fun ensureDocument(ready: (JbDocument) -> Unit)
        fun edit(change: (JbDocument) -> RegionChange)
        fun selectFrame(boardId: String, frameId: String)
        fun previewClipMove(boardId: String?, rect: RectPx?) {}
        fun preview(frames: Map<String, String>)
        /** A gesture that began on a board's control is the page's after all; [event] is in the board layer's coordinates. */
        fun passToPage(event: MotionEvent): Boolean = false
        /**
         * TWEEN-LIVE: the frames plus the boards showing an in-between right now (each on its sample's source frame).
         * Hosts that cannot draw in-betweens keep showing the plain frames.
         */
        fun previewTweens(frames: Map<String, String>, tweens: Map<String, TweenFrameSample>) = preview(frames)
        fun tile(boardId: String?, ready: (String?) -> Unit) { ready(boardId) }
        fun onion(boardId: String?) {}
        /** Shows [rect] as the armed tile board's repeating tile while it is dragged; null returns to the saved one. */
        fun tilePreviewRect(boardId: String, rect: RectPx?) {}
        fun transform(): ViewTransform
        fun contentRevision(): Long = 0L
        fun sampleScreen(points: FloatArray, ready: (IntArray) -> Unit) { ready(intArrayOf()) }
        fun refreshBackdrop(changed: () -> Unit) {}
        fun frost(canvas: Canvas, view: View) {}
        fun refusal(message: String)
        fun export(boardId: String) {}
        /** DOC-1w: the links on a document board's page (words, target), and following one. */
        fun documentLinks(boardId: String): List<Pair<String, String>> = emptyList()
        fun followLink(board: Board, link: String) {}
        fun exportScene() {}
        fun selectionChanged(bounds: RectPx?)
        fun thumbnails(boardId: String, frames: List<String>, width: Int, height: Int, ready: (Map<String, IntArray>) -> Unit)
        fun spriteThumbnails(boardId: String, cells: List<Int>, width: Int, height: Int, ready: (Map<Int, IntArray>) -> Unit) { ready(emptyMap()) }
        /** DOC-1h: a saved view change (a document board's scroll, collapse): no undo step. Without one, an ordinary edit. */
        fun boardView(change: (JbDocument) -> JbDocument) { edit { RegionChange(change(it)) } }
    }
    private val panels = BoardPanels(context)
    private var inkSignature = ""
    private var inkPending = false
    private var inkEpoch = 0L
    private var doc: JbDocument? = null
    private var session = BoardSession()
    private val views = linkedMapOf<String, BoardChromeView>()
    private val scroll = mutableMapOf<String, Int>()
    /** How many frames each strip last showed: a new count brings the current frame and the + back on screen. */
    private val stripFrames = mutableMapOf<String, Int>()
    private val fpsPanels = mutableSetOf<String>()
    private val onionBoards = mutableSetOf<String>()
    private var pendingTile: String? = null
    private var tileEpoch = 0L
    private var tileHintShown = false
    private val spritePixels = mutableMapOf<String, Boolean>()
    private val spriteSubGrids = mutableMapOf<String, Int>()
    private val spriteRolls = mutableMapOf<String, CellRoll>()
    private var spritePlaying: String? = null
    private var spriteClock: PlaybackClock? = null
    private var spriteStarted = 0L
    private var spritePlayingCell: Int? = null
    private data class GeometryDrag(val documentId: String, val board: Board, val handle: Int, val zoom: Float) {
        /** Tile boards only: the newest dragged rectangle this phone can preview and paint into, and whether the latest one was held back to it. */
        var lastFit: RectPx? = null
        var clamped = false
        var refused = false
    }
    private var geometryDrag: GeometryDrag? = null
    private var geometryPreview: Board? = null
    /** The tile board whose live preview rectangle the engine is showing; null when none is, so clearing is never spurious. */
    private var tilePreviewShown: String? = null
    private data class SpriteDrag(val documentId: String, val board: Board, val cell: Int, val from: Chrome.Point)
    private var spriteDrag: SpriteDrag? = null
    private var spriteTarget: Int? = null
    private var spriteLiftOffset = Chrome.Point(0f,0f)
    private val armedTick = Runnable { refreshTransform() }
    private val reducedMotion: Boolean get() = android.os.Build.VERSION.SDK_INT >= 26 && !android.animation.ValueAnimator.areAnimatorsEnabled()
    private var epoch = 0L
    private var artEpoch = 0L
    private var spriteArtEpoch = 0L
    private var contentRevision = Long.MIN_VALUE
    private var pendingSelection: String? = null
    private var pendingClipHint = false
    private val art = object : LruCache<Pair<String, String>, Bitmap>(THUMB_CACHE_BYTES) {
        override fun sizeOf(key: Pair<String, String>, value: Bitmap) = value.allocationByteCount
    }
    private val requested = mutableSetOf<Pair<String, String>>()
    private var capture: View? = null
    private var placementEpoch = 0L
    private var playingBoard: String? = null
    private var clock: PlaybackClock? = null
    private var allClips: ClipPlaybackScheduler? = null
    private var previewFrames: Map<String, String> = emptyMap()
    private var previewTweens: Map<String, TweenFrameSample> = emptyMap()
    private var started = 0L
    private var previewFrame: String? = null
    private var overlapTapPoint: Chrome.Point? = null
    private var overlapTapOrder: List<String> = emptyList()
    private var overlapTapIndex = 0
    private var pen: Pair<Float, Float>? = null
    private var penDown = false
    private var penChanged = SystemClock.uptimeMillis() - 1000
    private var holdPreview: Triple<String, String, Int>? = null
    private var lifted: Int? = null
    private var gap: Int? = null
    private var liftScene: BoardChromeIdentity? = null
    private var active = true
    private var refreshingTransform = false
    private var refreshAgainNeeded = false
    private val refreshAgain = Runnable { refreshTransform() }
    private val penFades = mutableMapOf<String, BoardChromePenFade>()
    private val nearBoards = mutableSetOf<String>()
    private val approachExit = mutableMapOf<String, Long>()
    val selectedBounds: RectPx? get() = doc?.boards?.firstOrNull { it.id == session.selectedBoardId }?.rect
    val selectedBoardId: String? get() = session.selectedBoardId
    val playing: Boolean get() = playingBoard != null || allClips != null
    val onionShown: Boolean get() = session.selectedBoardId in onionBoards

    init {
        parent.clipChildren = false
        parent.clipToPadding = false
        parent.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> refreshTransform() }
    }

    fun documentChanged(value: JbDocument) {
        overlapTapPoint=null; overlapTapOrder=emptyList()
        // The engine already owns the new document. Never restore onion on a removed clip while stopping playback.
        onionBoards.retainAll(value.boards.filter {it.kind==BoardKind.ANIMATION}.map {it.id}.toSet())
        if(doc?.id != value.id) { inkEpoch++; inkPending=false; inkSignature="" }
        stopPreview()
        if (geometryDrag != null || spriteDrag != null) views.values.forEach { it.stopInteractions() }
        geometryDrag = null; geometryPreview = null; spriteDrag = null; spriteTarget = null
        clearTilePreview()
        host.previewClipMove(null,null)
        val previous = doc
        val newDocument = previous != null && previous.id != value.id
        val revision = host.contentRevision()
        // Cursor navigation changes the displayed scene, but not the stable frame artwork.
        val ownershipChanged = previous == null || previous.id != value.id ||
            previous.boards.map { it.copy(currentFrameId = null) } != value.boards.map { it.copy(currentFrameId = null) } ||
            previous.layers.map { it.id to it.regions } != value.layers.map { it.id to it.regions }
        if (newDocument) {
            cancelInteractions()
            session = BoardSession(); pendingSelection = null; pendingClipHint=false
            scroll.clear(); stripFrames.clear(); fpsPanels.clear(); lifted = null; gap = null
            spritePixels.clear(); spriteSubGrids.clear()
            spriteRolls.clear()
            onionBoards.clear(); pendingTile=null; tileEpoch++; host.tile(null) {}; host.onion(null)
            penFades.clear(); nearBoards.clear(); approachExit.clear()
            views.values.forEach { parent.removeView(it) }; views.clear()
        }
        doc = value
        value.boards.forEach { b ->
            if (previous?.boards?.firstOrNull { it.id == b.id }?.grid != b.grid) spriteRolls.remove(b.id)
            if (session.armedBoardId == b.id && !b.locked && b.kind == BoardKind.SPRITE) session = session.copy(armedBoardId = null)
        }
        epoch++
        if (revision != contentRevision || ownershipChanged) {
            artEpoch++; spriteArtEpoch++; art.evictAll(); requested.clear()
        } else if(previous?.boards?.map { it.id to it.currentFrameId } != value.boards.map { it.id to it.currentFrameId }) {
            // A Sprite crop can cross a neighboring Animation board's saved current frame.
            spriteArtEpoch++
            art.snapshot().keys.filter { it.second.startsWith("sprite-") }.forEach { art.remove(it) }
            requested.removeAll { it.second.startsWith("sprite-") }
        }
        contentRevision = revision
        session = session.reconcile(value)
        pendingSelection?.takeIf { id -> value.boards.any { it.id == id } }?.let {
            session = session.select(value, it); pendingSelection = null
            if(pendingClipHint && value.boards.first { b -> b.id == it }.kind == BoardKind.ANIMATION) {
                val prefs=context.getSharedPreferences("joybrush-clips",Context.MODE_PRIVATE)
                if(!prefs.getBoolean("active-layer-hint",false)) {
                    val name=value.layers.firstOrNull { l -> l.id == value.activeLayerId }?.name ?: "the active layer"
                    host.refusal("Only $name animates here. Tap the runner on a layer to add it.")
                    prefs.edit().putBoolean("active-layer-hint",true).apply()
                }
            }
            pendingClipHint=false
        }
        views.keys.filter { id -> value.boards.none { it.id == id } }.toList().forEach {
            spritePixels.remove(it); spriteSubGrids.remove(it)
            spriteRolls.remove(it)
            views.remove(it)?.let { view -> view.stopInteractions(); parent.removeView(view) }
        }
        value.boards.forEach { board ->
            views.getOrPut(board.id) { BoardChromeView(context).also { view ->
                view.host = adapter(board.id)
                parent.addView(view, FrameLayout.LayoutParams(1, 1))
            } }
        }
        host.selectionChanged(selectedBounds)
        pendingTile?.takeIf { id -> value.boards.any { it.id == id } }?.let { pendingTile=null; armTile(it) }
        refreshOnion()
        refreshTransform()
    }

    fun select(id: String?) {
        val current = doc ?: return
        overlapTapPoint=null; overlapTapOrder=emptyList()
        stopPreview()
        session = session.select(current, id)
        host.selectionChanged(selectedBounds)
        refreshOnion()
        refreshTransform()
    }
    private fun refreshOnion() = host.onion(session.selectedBoardId?.takeIf { active && it in onionBoards && playingBoard == null && allClips == null })

    /** Keep one stable stack across repeated taps, even though each selection comes to the front. */
    private fun selectOverlappingClip(point: Chrome.Point) {
        if(!active) return
        val current=doc ?: return
        val t=host.transform()
        val margin=ceil(hypot(parent.width.toDouble(),parent.height.toDouble())).toInt()
        val x=(point.x-t.panX-margin)/t.zoom; val y=(point.y-t.panY-margin)/t.zoom
        val ids=current.boards.filter { it.kind==BoardKind.ANIMATION && x>=it.rect.x && y>=it.rect.y &&
            x<it.rect.x.toLong()+it.rect.w && y<it.rect.y.toLong()+it.rect.h }.map { it.id }.toSet()
        if(ids.size<2) return
        val same=overlapTapPoint?.let { hypot(point.x-it.x,point.y-it.y)<=12*context.resources.displayMetrics.density }==true && overlapTapOrder.toSet()==ids
        val order=if(same) overlapTapOrder else (parent.childCount-1 downTo 0).mapNotNull {
            (parent.getChildAt(it) as? BoardChromeView)?.sceneIdentity?.boardId?.takeIf { id -> id in ids }
        }
        if(order.isEmpty()) return
        val index=if(same)(overlapTapIndex+1)%order.size else 0
        select(order[index])
        overlapTapPoint=point; overlapTapOrder=order; overlapTapIndex=index
    }
    fun tileChanged(id: String?) {
        if(id != null) {
            val current=doc ?: return
            session=session.arm(current,id)
            if(active && !tileHintShown && current.boards.any { it.id == id && it.kind == BoardKind.CANVAS }) {
                tileHintShown=true
                host.refusal("Realistic pencil, watercolour and oil do not wrap yet.")
            }
        }
        else if(doc?.boards?.any { it.id == session.armedBoardId && it.kind == BoardKind.CANVAS } == true)
            session=session.copy(armedBoardId=null)
        refreshTransform()
    }
    private fun armTile(id: String?) {
        stopPreview()
        val token=++tileEpoch; val drawingId=doc?.id
        host.tile(id) { actual -> if(active && token == tileEpoch && doc?.id == drawingId) tileChanged(actual) }
    }

    fun stopPreview(cancelHover: Boolean = true) {
        parent.removeCallbacks(tick)
        parent.removeCallbacks(spriteTick)
        spritePlaying?.let { id -> spriteClock?.let { c -> spriteRolls[id]?.let { roll ->
            if(!roll.isEmpty) spriteRolls[id]=roll.focused(c.frameIndexAt((SystemClock.uptimeMillis()-spriteStarted).toDouble()))
        } } }
        spritePlaying = null; spriteClock = null; spritePlayingCell = null
        val hadPreview = playingBoard != null || allClips != null || previewFrames.isNotEmpty()
        playingBoard = null; clock = null; allClips = null; previewFrame = null; previewFrames = emptyMap(); previewTweens = emptyMap()
        if (hadPreview) host.preview(emptyMap())
        if (cancelHover) views.values.forEach { it.cancelHoverPreview() }
        refreshOnion()
    }

    fun stop() {
        panels.close()
        inkEpoch++; inkPending=false; inkSignature=""
        active = false
        tileEpoch++; host.tile(null) {}; host.onion(null)
        if(doc?.boards?.any { it.id == session.armedBoardId && it.kind == BoardKind.CANVAS } == true) session=session.copy(armedBoardId=null)
        artEpoch++; spriteArtEpoch++; requested.clear()
        cancelInteractions()
    }

    /**
     * DOC-1i: the four-finger hide. Everything [stop] does, and then a finger tap on the drawing (once a pen has been seen,
     * G1) plays or stops an animation clip (E1) and turns a tiling image board's tile on or off (F2: not an undo step).
     */
    fun hide() {
        tilingWhenHidden = session.armedBoardId?.takeIf { id -> doc?.boards?.any { it.id == id && it.kind == BoardKind.CANVAS } == true }
        stop(); uiHidden = true; android.util.Log.i(HIDDEN_TAG, "UI hidden: board taps on")
    }
    private var uiHidden = false
    /** The Image board that was tiling when the UI hid ([stop] turns its repeat off): a tiling board to a hidden tap
     *  even before a stroke has wrapped into it and set its saved flag (emulator 12-16). */
    private var tilingWhenHidden: String? = null

    /** The board under screen ([x], [y]): the top one, a collapsed document's page left out. */
    private fun boardAtScreen(x: Float, y: Float): Board? {
        val (dx, dy) = host.transform().screenToDoc(x, y)
        return doc?.boards.orEmpty().lastOrNull { b -> val r = b.rect
            b.doc?.collapsed != true && dx >= r.x && dy >= r.y && dx < r.x.toLong() + r.w && dy < r.y.toLong() + r.h }
    }

    /** DOC-1i (E1): a finger down while the UI is hidden: a play-while-held clip starts and plays until [hiddenRelease]. */
    private var holding: String? = null
    fun hiddenPress(x: Float, y: Float) {
        if (!uiHidden) return
        val b = boardAtScreen(x, y)?.takeIf { it.kind == BoardKind.ANIMATION && it.holdToPlay && it.frames.isNotEmpty() } ?: return
        holding = b.id
        startPlay(b.id)
        android.util.Log.i(HIDDEN_TAG, "hidden hold: playing ${b.name} while held")
    }
    fun hiddenRelease() {
        val id = holding ?: return
        holding = null
        if (playingBoard == id) { stopPreview(); refreshTransform() }
        android.util.Log.i(HIDDEN_TAG, "hidden hold: lifted, stopped")
    }

    /** DOC-1i: a finger tap at screen ([x], [y]) while the UI is hidden; true when a board took it. */
    fun hiddenTap(x: Float, y: Float): Boolean {
        if (!uiHidden) return false
        val b = boardAtScreen(x, y) ?: return false.also { android.util.Log.i(HIDDEN_TAG, "hidden tap: no board under the finger") }
        val playing = playingBoard == b.id
        val armed = session.armedBoardId == b.id
        return when {
            b.kind == BoardKind.ANIMATION && b.holdToPlay -> true      // the press played it; the release stopped it
            b.kind == BoardKind.ANIMATION && b.frames.isNotEmpty() -> {
                if (playing) stopPreview() else startPlay(b.id)
                android.util.Log.i(HIDDEN_TAG, "hidden tap: ${if (playing) "stopped" else "playing"} ${b.name}"); true
            }
            b.kind == BoardKind.CANVAS && (b.tiled || armed || b.id == tilingWhenHidden) -> {
                host.tile(if (armed) null else b.id) {}   // the canvas reports the change back through tileChanged
                android.util.Log.i(HIDDEN_TAG, "hidden tap: tile ${if (armed) "off" else "on"} ${b.name}")
                true
            }
            else -> false.also { android.util.Log.i(HIDDEN_TAG, "hidden tap: ${b.kind} board ${b.name} takes no tap") }
        }
    }

    fun resume() {
        uiHidden = false
        active = true
        refreshOnion()
        refreshTransform()
    }

    private fun cancelInteractions() {
        stopPreview()
        views.values.forEach { it.stopInteractions() }
        holdPreview = null; lifted = null; gap = null; liftScene = null
        geometryDrag = null; geometryPreview = null; spriteDrag = null; spriteTarget = null
        clearTilePreview()
        host.previewClipMove(null,null)
        parent.removeCallbacks(fade)
        parent.removeCallbacks(refreshAgain)
        parent.removeCallbacks(armedTick)
        refreshAgainNeeded = false
        placementEpoch++
        val placement = capture
        capture = null
        // Removing a current touch target can dispatch CANCEL synchronously. Finish dispatch first.
        placement?.let { parent.post { if (it.parent === parent) parent.removeView(it) } }
        penDown = false; pen = null
        penFades.values.forEach { it.reset() }
        nearBoards.clear(); approachExit.clear()
    }

    fun penEvent(event: MotionEvent) {
        if (!active) return
        if (event.pointerCount == 0) return
        val stylus = event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS || event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
        if (!stylus) return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { stopPreview(); penDown = true; penChanged = SystemClock.uptimeMillis() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { penDown = false; penChanged = SystemClock.uptimeMillis() }
            MotionEvent.ACTION_HOVER_EXIT -> pen = null
        }
        if (event.actionMasked != MotionEvent.ACTION_HOVER_EXIT) pen = host.transform().screenToDoc(event.x, event.y)
        refreshTransform()
        parent.removeCallbacks(fade)
        parent.postOnAnimation(fade)
    }
    private val fade = object : Runnable {
        override fun run() {
            if (!active) return
            refreshTransform()
            val now = SystemClock.uptimeMillis()
            if (now - penChanged < 320 || approachExit.values.any { now - it < 300 }) parent.postOnAnimation(this)
        }
    }

    fun refreshTransform() {
        if (!active) return
        // Scene cancellation may synchronously call stripGap/holdCancelled and refresh again.
        // Finish this timestamp's complete pass before applying a newer one to any pen fade.
        if (refreshingTransform) { refreshAgainNeeded = true; return }
        parent.removeCallbacks(refreshAgain)
        refreshAgainNeeded = false
        refreshingTransform = true
        try { refreshTransformNow() }
        finally {
            refreshingTransform = false
            if (active && refreshAgainNeeded) parent.postOnAnimation(refreshAgain)
        }
    }

    private fun refreshTransformNow() {
        val current = doc ?: return
        if (parent.width == 0 || parent.height == 0) return
        val t = host.transform()
        // Oversize the transformed native hit surface: inverse-rotated viewport corners must
        // remain inside the view even at 45 degrees. Artwork itself still uses bounded patches.
        val margin = ceil(hypot(parent.width.toDouble(), parent.height.toDouble())).toInt()
        val sizeW = parent.width + margin * 2; val sizeH = parent.height + margin * 2
        val density = context.resources.displayMetrics.density
        val now = SystemClock.uptimeMillis()
        // Turned pages keep their icons: the view that holds the boards trims those under the strip.
        val covers = if (t.rotation != 0f) emptyList() else (parent as? BoardUnderChrome)?.holes.orEmpty().map {
            Chrome.Rect((it.left + margin).toFloat(), (it.top + margin).toFloat(), (it.right + margin).toFloat(), (it.bottom + margin).toFloat()) }
        current.boards.forEach { saved ->
            val b = geometryPreview?.takeIf { it.id == saved.id && geometryDrag?.board == saved } ?: saved
            val v = views[b.id] ?: return@forEach
            val params = v.layoutParams as FrameLayout.LayoutParams
            if (params.width != sizeW || params.height != sizeH || params.leftMargin != -margin || params.topMargin != -margin)
                v.layoutParams = FrameLayout.LayoutParams(sizeW, sizeH).apply { leftMargin = -margin; topMargin = -margin }
            v.pivotX = t.panX + margin; v.pivotY = t.panY + margin
            v.rotation = Math.toDegrees(t.rotation.toDouble()).toFloat()
            val left = t.panX + margin + b.rect.x * t.zoom
            val top = t.panY + margin + b.rect.y * t.zoom
            val rect = Chrome.Rect(left, top, left + b.rect.w * t.zoom, top + b.rect.h * t.zoom)
            val overlaps=if(b.kind!=BoardKind.ANIMATION) emptyList() else current.boards.filter { it.kind==BoardKind.ANIMATION && it.id!=b.id }.mapNotNull { other ->
                val r=Chrome.Rect(t.panX+margin+other.rect.x*t.zoom,t.panY+margin+other.rect.y*t.zoom,
                    t.panX+margin+(other.rect.x.toLong()+other.rect.w)*t.zoom,t.panY+margin+(other.rect.y.toLong()+other.rect.h)*t.zoom)
                Chrome.Rect(maxOf(rect.left,r.left),maxOf(rect.top,r.top),minOf(rect.right,r.right),minOf(rect.bottom,r.bottom))
                    .takeIf { it.width>0 && it.height>0 }
            }
            val cursor = previewFrames[b.id]?.takeIf { it.isNotEmpty() } ?: b.currentFrameId
            val index = b.frames.indexOfFirst { it.id == cursor }.coerceAtLeast(0)
            val holds = b.frames.map { f -> holdPreview?.takeIf { it.first == b.id && it.second == f.id }?.third ?: f.holdFrames }
            val p = pen?.let { Chrome.Point(t.panX + margin + it.first * t.zoom, t.panY + margin + it.second * t.zoom) }
            val near = p?.let { rect.distance(it) <= Chrome.APPROACH_DP * density } == true
            if (near) { nearBoards.add(b.id); approachExit.remove(b.id) }
            else if (nearBoards.remove(b.id)) approachExit[b.id] = now
            v.sceneIdentity = BoardChromeIdentity(b.id, b.frames.map { it.id })
            val input = Chrome.Input(board = rect, density = density, kind = b.kind, name = b.name,
                selected = session.selectedBoardId == b.id, locked = b.locked, tiled = b.tiled, armed = session.armedBoardId == b.id,
                otherTileArmed = current.boards.any { it.id == session.armedBoardId && it.kind == BoardKind.CANVAS },
                onion = b.id in onionBoards,
                currentFrame = index + 1, holds = holds.ifEmpty { listOf(1) }, tweens = b.frames.map { it.tween }, pixelWidth = b.rect.w, pixelHeight = b.rect.h,
                pen = p, penDown = penDown, penDownElapsedMs = SystemClock.uptimeMillis() - penChanged,
                penLiftElapsedMs = SystemClock.uptimeMillis() - penChanged,
                approachWasNear = b.id in approachExit, approachExitElapsedMs = now - (approachExit[b.id] ?: (now - 300)),
                screen = Chrome.Rect(margin.toFloat(), margin.toFloat(), (margin + parent.width).toFloat(), (margin + parent.height).toFloat()),
                stripScrollPx = stripScroll(b, index), liftedFrame = lifted?.takeIf { session.selectedBoardId == b.id },
                insertionIndex = gap?.takeIf { session.selectedBoardId == b.id }, playing = playingBoard == b.id || spritePlaying == b.id,
                loopGlyph = when (PlayMode.of(b.end)) { PlayMode.LOOP -> "loop"; PlayMode.PING_PONG -> "ping-pong"; PlayMode.ONCE, PlayMode.HOLD -> "once"; PlayMode.BLANK -> "blank" },
                showFps = b.id in fpsPanels, fps = b.fps.roundToInt(), columns = b.grid?.cols ?: 1,
                rows = b.grid?.rows ?: 1, cellWidth = b.grid?.cellW ?: b.rect.w, cellHeight = b.grid?.cellH ?: b.rect.h,
                gridByPixels = spritePixels[b.id] == true, subGrid = spriteSubGrids[b.id] ?: 2,
                spriteOrder = if(b.locked) spriteRolls[b.id]?.entries?.map { it.cell }.orEmpty() else emptyList(),
                playingCell = if(spritePlaying == b.id) spritePlayingCell else spriteRolls[b.id]?.let { it.entries.getOrNull(it.cursor)?.cell },
                liftedCell = spriteDrag?.takeIf { it.board.id == b.id }?.cell, targetCell = spriteTarget?.takeIf { spriteDrag?.board?.id == b.id },
                liftedCellOffset = spriteLiftOffset, reducedMotion = reducedMotion, wiggleElapsedMs = now,
                end=b.end,playingAll=allClips!=null,overlaps=overlaps,covers=covers,collapsed=b.doc?.collapsed == true)
            v.show(penFades.getOrPut(b.id) { BoardChromePenFade() }.apply(input, now))
            if (b.kind == BoardKind.ANIMATION && session.selectedBoardId == b.id)
                requestArt(b, rect, input.screen, t.panX + margin, t.panY + margin, t.rotation, density)
            if (b.kind == BoardKind.SPRITE && session.selectedBoardId == b.id && geometryPreview == null) requestSpriteArt(b)
        }
        session.selectedBoardId?.let { views[it]?.bringToFront() }
        requestPaperInk()
        if(session.selectedBoardId != null) host.refreshBackdrop { views.values.forEach { it.invalidate() } }
        parent.removeCallbacks(armedTick)
        if(!reducedMotion && session.selectedBoardId == session.armedBoardId && current.boards.any { it.id == session.armedBoardId && it.kind == BoardKind.SPRITE && it.locked })
            parent.postDelayed(armedTick,80)
    }

    /**
     * Thumbnails for the frames of [b]'s strip that are on screen (JB-ANIM-03): the strip's own width cut
     * to what the screen shows, turned with the canvas, plus a quarter screen each side. Never more than
     * half of what the cache holds, so a batch can never push out frames still wanted and start again.
     */
    private fun requestArt(b: Board, rect: Chrome.Rect, screen: Chrome.Rect, pivotX: Float, pivotY: Float, rotation: Float, density: Float) {
        if (penDown) return
        val window = cc.joycreator.joybrush.core.chrome.FrameStripWindow.visible(screen, pivotX, pivotY, rotation,
            prefetch = (screen.right - screen.left) / 4f)
        // The strip runs along the board's edge: a board above or below the screen shows none of it.
        if (rect.bottom + 80 * density < window.top || rect.top - 80 * density > window.bottom) return
        val from = maxOf(0f, window.left - rect.left)
        val until = minOf(rect.width, window.right - rect.left)
        var x = -(scroll[b.id] ?: 0).toFloat()
        val visible = b.frames.filter { f -> val start = x; x += f.holdFrames * 44 * density; start < until && x > from }
            .take(MAX_THUMB_DEMAND)
            .filter { art[b.id to it.id] == null && (b.id to it.id) !in requested }.take(16)
        if (visible.isEmpty()) return
        val stamp = artEpoch
        val sceneId = doc?.id
        visible.forEach { requested += b.id to it.id }
        host.thumbnails(b.id, visible.map { it.id }, 80, 80) { pixels ->
            if (stamp != artEpoch || sceneId != doc?.id || doc?.boards?.none { it.id == b.id } != false) return@thumbnails
            pixels.forEach { (frame, data) -> if (visible.any { it.id == frame } && data.size == 6400)
                {
                    art.put(b.id to frame, Bitmap.createBitmap(data, 80, 80, Bitmap.Config.ARGB_8888))
                    requested.remove(b.id to frame)
                } }
            views[b.id]?.invalidate()
            // A wide visible strip may need multiple bounded batches. Failed entries remain
            // requested until the next content revision, preventing an empty-response loop.
            refreshTransform()
        }
    }

    private fun board(id: String) = doc?.boards?.firstOrNull { it.id == id }
    private fun requestSpriteArt(b: Board) {
        if (penDown) return
        val count = b.grid?.let { it.cols * it.rows } ?: return
        val wanted = if (session.armedBoardId == b.id) listOfNotNull(spriteDrag?.takeIf { it.board.id == b.id }?.cell,spriteTarget).distinct()
            else spriteRolls[b.id]?.takeUnless { it.isEmpty }?.let { roll ->
                val cursor=if(spritePlaying == b.id) spriteClock?.frameIndexAt((SystemClock.uptimeMillis()-spriteStarted).toDouble()) ?: roll.cursor else roll.cursor
                (0 until min(16,roll.size)).map { roll.entries[(cursor+it)%roll.size].cell }.distinct()
            }.orEmpty()
        val cells = wanted.filter { art[b.id to "sprite-$it"] == null && (b.id to "sprite-$it") !in requested }.take(16)
        if (cells.isEmpty()) return
        val stamp = spriteArtEpoch; val scene = doc?.id
        cells.forEach { requested += b.id to "sprite-$it" }
        host.spriteThumbnails(b.id,cells,80,80) { pixels ->
            if (!active || stamp != spriteArtEpoch || scene != doc?.id || board(b.id) != b) return@spriteThumbnails
            pixels.forEach { (cell,data) -> if (cell in cells && data.size == 6400) {
                art.put(b.id to "sprite-$cell",Bitmap.createBitmap(data,80,80,Bitmap.Config.ARGB_8888))
                requested.remove(b.id to "sprite-$cell")
            } }
            views[b.id]?.invalidate(); refreshTransform()
        }
    }
    private fun spriteAction(b: Board, control: String, held: Boolean) {
        if (!b.locked) return
        if (control == "preview-clear") { stopPreview(); spriteRolls.remove(b.id); refreshTransform(); return }
        if (control == "preview-play") {
            if (spritePlaying == b.id) { stopPreview(); refreshTransform(); return }
            val roll = spriteRolls[b.id]?.takeUnless { it.isEmpty } ?: return
            stopPreview(); spritePlaying = b.id
            spriteClock = PlaybackClock(roll.asBoard(b.fps,b.rect)); spriteStarted = SystemClock.uptimeMillis()
            spriteTick.run(); return
        }
        if (session.armedBoardId == b.id) return
        val cell = control.removePrefix("sprite-cell-").toIntOrNull() ?: return
        val count = b.grid?.let { it.cols * it.rows } ?: return
        stopPreview()
        val roll = spriteRolls[b.id] ?: CellRoll()
        spriteRolls[b.id] = if (held) roll.untappedAll(cell).roll else if(roll.size < 4096) roll.tapped(cell,count) else roll
        refreshTransform()
    }
    private val spriteTick = object : Runnable {
        override fun run() {
            val id = spritePlaying ?: return
            if (!active) return
            val roll = spriteRolls[id]?.takeUnless { it.isEmpty } ?: return
            val c = spriteClock ?: return
            val elapsed = (SystemClock.uptimeMillis()-spriteStarted).toDouble()
            spritePlayingCell = roll.entries[c.frameIndexAt(elapsed)].cell
            refreshTransform()
            parent.postDelayed(this,(c.nextChangeMs(elapsed)-elapsed).toLong().coerceIn(16,250))
        }
    }
    /** [tilePreview] false keeps the live tile rectangle on screen: a finishing drag clears it only after its edit is queued. */
    private fun clearGeometry(tilePreview: Boolean = true, clipPreview: Boolean = true) {
        if(clipPreview) host.previewClipMove(null,null)
        geometryDrag = null; geometryPreview = null
        if(tilePreview) clearTilePreview()
        host.selectionChanged(selectedBounds); refreshTransform()
    }
    private fun clearTilePreview() { tilePreviewShown?.let { host.tilePreviewRect(it,null) }; tilePreviewShown = null }
    private fun boardSizeForm(b: Board) {
        val documentId = doc?.id ?: return
        textForm("Board size in pixels",listOf("Width" to "${b.rect.w}","Height" to "${b.rect.h}")) { values ->
            val w=values[0].toIntOrNull(); val h=values[1].toIntOrNull()
            if (w == null || h == null || w < 1 || h < 1) { host.refusal("Enter positive whole pixel dimensions"); return@textForm }
            edit { live ->
                if (live.id != documentId || live.boards.firstOrNull { it.id == b.id } != b) throw DocException("The board changed; choose its size again")
                resizeBoard(live,b.id,b.rect.copy(w=w,h=h))
            }
        }
    }
    private fun changeSpriteGrid(expected: Board, expectedDocumentId: String, grid: SpriteGrid) {
        if (!active || expected.kind != BoardKind.SPRITE) return
        edit { live ->
            if (live.id != expectedDocumentId || live.boards.firstOrNull { it.id == expected.id } != expected)
                throw DocException("The Sprite board changed; choose its grid again")
            RegionChange(BoardDocumentOps.setSpriteGrid(live, expected.id, grid))
        }
    }
    private fun spriteGridAction(b: Board, control: String) {
        if (!active || b.kind != BoardKind.SPRITE) return
        val documentId = doc?.id ?: return
        val pixels = spritePixels[b.id] == true
        when(control) {
            "grid-count", "grid-px" -> { spritePixels[b.id] = control == "grid-px"; refreshTransform() }
            "subgrid" -> { spriteSubGrids[b.id] = ((spriteSubGrids[b.id] ?: 2)-1)%7+2; refreshTransform() }
            "cols", "rows" -> {
                val grid = b.grid ?: return
                val horizontal = control == "cols"
                val current = if(pixels) { if(horizontal) grid.cellW else grid.cellH } else { if(horizontal) grid.cols else grid.rows }
                val title = if(pixels) { if(horizontal) "Cell width in pixels" else "Cell height in pixels" } else { if(horizontal) "Columns" else "Rows" }
                textForm(title,listOf(title to "$current")) { values ->
                    val value = values.single().toIntOrNull()
                    if(value == null || value < 1) { host.refusal("Enter a positive whole number"); return@textForm }
                    val model = SpriteBoard(b)
                    if(pixels && value > SpriteGridMath.MAX_CELL_PX) { host.refusal("Cell size must be 1–${SpriteGridMath.MAX_CELL_PX} pixels"); return@textForm }
                    val next = if(pixels) grid.copy(cellW=if(horizontal)value else grid.cellW,cellH=if(horizontal)grid.cellH else value)
                        else model.byCount(if(horizontal)value else grid.cols,if(horizontal)grid.rows else value)
                    changeSpriteGrid(b,documentId,next)
                }
            }
            else -> {
                val axis = if(control.startsWith("cols")) { if(pixels) SpriteBoard.Axis.CELL_W else SpriteBoard.Axis.COLS }
                    else { if(pixels) SpriteBoard.Axis.CELL_H else SpriteBoard.Axis.ROWS }
                val delta = if(control.endsWith("plus"))1 else -1
                // Each queued tap steps the live grid. Rapid taps must not collapse into one value.
                edit { live ->
                    if(live.id != documentId) throw DocException("The drawing changed; choose its grid again")
                    val target = live.boards.firstOrNull { it.id == b.id && it.kind == BoardKind.SPRITE }
                        ?: throw DocException("The Sprite board no longer exists")
                    val g = target.grid!!
                    val next = if(pixels) g.copy(cellW=if(axis == SpriteBoard.Axis.CELL_W)(g.cellW+delta).coerceIn(1,SpriteGridMath.MAX_CELL_PX) else g.cellW,
                        cellH=if(axis == SpriteBoard.Axis.CELL_H)(g.cellH+delta).coerceIn(1,SpriteGridMath.MAX_CELL_PX) else g.cellH)
                        else SpriteBoard(target).stepped(axis,delta)
                    RegionChange(BoardDocumentOps.setSpriteGrid(live,b.id,next))
                }
            }
        }
    }
    private fun edit(change: (JbDocument) -> RegionChange) { stopPreview(); host.edit(change) }
    private fun metadata(change: (JbDocument) -> JbDocument) = edit { RegionChange(change(it)) }
    private fun resizeBoard(d: JbDocument, id: String, rect: RectPx): RegionChange =
        if(d.boards.first { it.id == id }.kind == BoardKind.ANIMATION) AnimationBoardOps.resize(d,id,rect)
        else RegionChange(BoardDocumentOps.resize(d,id,rect))
    private fun chooseFrame(id: String, index: Int) { val b = board(id) ?: return; b.frames.getOrNull(index)?.let { stopPreview(); host.selectFrame(id, it.id) } }
    private fun adapter(id: String) = object : BoardChromeView.Host {
        override fun passToPage(event: MotionEvent): Boolean {
            val view = views[id] ?: return false
            val at = MotionEvent.obtain(event)          // the board's view is oversized and turns with the page
            at.transform(view.matrix)
            at.offsetLocation(view.left.toFloat(), view.top.toFloat())
            return host.passToPage(at).also { at.recycle() }
        }
        override fun acceptsPointer(control: String, event: MotionEvent): Boolean {
            if (!active) return false
            val tool=event.getToolType(0)
            val finger=tool == MotionEvent.TOOL_TYPE_FINGER ||
                (tool == MotionEvent.TOOL_TYPE_UNKNOWN && event.isFromSource(android.view.InputDevice.SOURCE_TOUCHSCREEN))
            if(control.startsWith("clip-overlap-")) return finger
            if (!control.startsWith("sprite-cell-")) return true
            val b = board(id) ?: return false
            // Unlocked fingers and every pen keep painting. Locked fingers build the roll/swap.
            return b.kind == BoardKind.SPRITE && b.locked && finger
        }
        override fun overlapTap(point: Chrome.Point) = selectOverlappingClip(point)
        override fun action(control: String, held: Boolean) {
            val b = board(id) ?: return
            when (control) {
                "kind" -> if (b.kind == BoardKind.DOCUMENT && b.doc?.collapsed == true && !held) setCollapsed(id, false)
                    else if (held) boardMenu(id) else select(if (session.selectedBoardId == id) null else id)
                "title" -> textForm("Board name", listOf("Name" to b.name)) { metadata { d -> BoardDocumentOps.rename(d, id, it[0]) } }
                "size" -> boardSizeForm(b)
                "cell-size" -> if(b.kind == BoardKind.SPRITE) {
                    val g=b.grid ?: return; val documentId=doc?.id ?: return
                    textForm("Cell size in pixels",listOf("Width" to "${g.cellW}","Height" to "${g.cellH}")) { values ->
                        val w=values[0].toIntOrNull(); val h=values[1].toIntOrNull()
                        if(w == null || h == null || w !in 1..SpriteGridMath.MAX_CELL_PX || h !in 1..SpriteGridMath.MAX_CELL_PX)
                            host.refusal("Cell size must be 1–${SpriteGridMath.MAX_CELL_PX} whole pixels")
                        else changeSpriteGrid(b,documentId,g.copy(cellW=w,cellH=h))
                    }
                }
                "lock" -> metadata { BoardDocumentOps.setLocked(it, id, !b.locked) }
                "add" -> if (held) frameMenu(id) else add(id, NewFrame.DUPLICATE)
                "play" -> if (held) { if (!fpsPanels.add(id)) fpsPanels.remove(id); refreshTransform() } else togglePlay(id)
                "play-all" -> if(allClips!=null) { stopPreview(); refreshTransform() } else playAll()
                "loop" -> endMenu(b)
                "end-loop", "end-pingpong", "end-hold", "end-blank" -> metadata { BoardDocumentOps.setEnd(it,id,control.removePrefix("end-")) }
                "fps-minus", "fps-plus" -> metadata { d -> d.copy(boards = d.boards.map { if (it.id == id) it.copy(fps = (it.fps + if (control == "fps-plus") 1 else -1).coerceIn(1f, 60f)) else it }) }
                "feature" -> if(b.kind == BoardKind.DOCUMENT) documentMenu(b) else if(b.kind == BoardKind.SPRITE) {
                    if(!b.locked) host.refusal("Lock the board to rearrange cells") else {
                        stopPreview(); session=session.arm(doc!!,if(session.armedBoardId == id)null else id); refreshTransform()
                    }
                } else if(b.kind == BoardKind.CANVAS) armTile(if(session.armedBoardId == id)null else id)
                "onion" -> { if(!onionBoards.add(id)) onionBoards.remove(id); refreshOnion(); refreshTransform() }
                "export" -> { stopPreview(); host.export(id) }
                "grid-count", "grid-px", "cols-minus", "cols-plus", "rows-minus", "rows-plus", "cols", "rows", "subgrid" -> spriteGridAction(b,control)
                "preview-play", "preview-clear" -> spriteAction(b,control,held)
                else -> if(control.startsWith("sprite-cell-")) spriteAction(b,control,held)
            }
        }
        override fun frame(frame: Int) = chooseFrame(id, frame - 1)
        override fun stripScrub(boardId: String, frameId: String) { if (boardId == id && board(id)?.frames?.any { it.id == frameId } == true) { stopPreview(); host.selectFrame(id, frameId) } }
        override fun stripScrollBy(pixels: Int) { val b = board(id) ?: return
            val end = FrameStripScroll.max(b.frames.sumOf { it.holdFrames.toLong() }, b.rect.w * host.transform().zoom, context.resources.displayMetrics.density)
            scroll[id] = ((scroll[id] ?: 0) + pixels).coerceIn(0, kotlin.math.ceil(end).toInt()); refreshTransform() }
        override fun stripLift(index: Int, dx: Float, dy: Float, removing: Boolean, active: Boolean) {
            if (active && lifted == null) liftScene = board(id)?.let { BoardChromeIdentity(it.id, it.frames.map { f -> f.id }) }
            lifted = if (active) index + 1 else null; refreshTransform()
        }
        override fun stripGap(index: Int) { gap = index; refreshTransform() }
        override fun stripDrop(from: Int, insertionGap: Int, remove: Boolean) {
            val b = board(id) ?: return
            val scene = liftScene ?: return
            val frame = scene.liftedFrame(from) ?: return
            lifted = null; gap = null; liftScene = null
            if (!scene.stillCurrent(b) || insertionGap !in 0..scene.frameIds.size) { host.refusal("The frame order changed; drag again"); return }
            val order = reordered(scene.frameIds, frame, insertionGap)
            edit { d ->
                val live = d.boards.firstOrNull { it.id == id } ?: throw DocException("The board no longer exists")
                if (!scene.stillCurrent(live)) throw DocException("The frame order changed; drag again")
                if (remove) RegionDocumentOps.deleteFrame(d, id, frame)
                else RegionChange(RegionDocumentOps.reorderFrames(d, id, order))
            }
        }
        override fun stripHold(boardId: String, frameId: String, holdAtDown: Int, dragPx: Float, density: Float, finished: Boolean) {
            if (boardId != id || board(id)?.frames?.none { it.id == frameId } != false) return
            val current = doc ?: return
            val preview = FilmStrip(requireNotNull(board(id)), density).setHoldByDrag(current, id, frameId, holdAtDown, dragPx)
            val ticks = preview.boards.first { it.id == id }.frames.first { it.id == frameId }.holdFrames
            holdPreview = if (finished) null else Triple(id, frameId, ticks)
            if (finished) metadata { d -> FilmStrip(d.boards.first { it.id == id }, density).setHoldByDrag(d, id, frameId, holdAtDown, dragPx) } else refreshTransform()
        }
        override fun stripHoldCancelled(boardId: String, frameId: String) { holdPreview = null; refreshTransform() }
        override fun hoverLoop(playing: Boolean, restoreFrame: Int?) {
            if (playing) startPlay(id, hover = true)
            else if(playingBoard == id) { stopPreview(cancelHover = false); refreshTransform() }
        }
        override fun drag(control: String, from: Chrome.Point, to: Chrome.Point, finished: Boolean) {
            val b = board(id) ?: return
            if(control.startsWith("sprite-cell-")) {
                if(!b.locked || session.armedBoardId != id) return
                val index=control.removePrefix("sprite-cell-").toIntOrNull() ?: return
                val gesture=spriteDrag ?: SpriteDrag(doc!!.id,b,index,from).also { spriteDrag=it; stopPreview() }
                if(gesture.board != b || gesture.documentId != doc?.id) { spriteDrag=null; spriteTarget=null; return }
                val t=host.transform()
                val margin=ceil(hypot(parent.width.toDouble(),parent.height.toDouble())).toInt()
                val target=SpriteGridMath.cellAt(b,(to.x-t.panX-margin)/t.zoom,(to.y-t.panY-margin)/t.zoom).takeIf { it >= 0 }
                spriteTarget=target
                spriteLiftOffset=Chrome.Point(to.x-from.x,to.y-from.y)
                if(finished) {
                    spriteDrag=null; spriteTarget=null; refreshTransform()
                    if(target != null && target != index) edit { live ->
                        if(live.id != gesture.documentId || live.boards.firstOrNull { it.id == id } != b) throw DocException("The Sprite grid changed; drag again")
                        SpriteCellOps.swap(live,id,index,target)
                    }
                } else refreshTransform()
                return
            }
            val moving = control.startsWith("clip-move")
            val handle = if(moving) 8 else control.removePrefix("handle-").toIntOrNull() ?: return
            if(b.locked) return
            if(b.kind == BoardKind.ANIMATION && b.frames.size > 1 && !control.startsWith("clip-move")) return
            val gesture=geometryDrag ?: GeometryDrag(doc!!.id,b,handle,host.transform().zoom).also { geometryDrag=it; stopPreview() }
            if(gesture.board != b || gesture.documentId != doc?.id) { clearGeometry(); return }
            // An armed tile board resizes live: the screen repeats the proposed rectangle while the edge moves.
            // Nothing here blocks a second finger or pen from painting mid-drag, and a stroke always paints into
            // the SAVED rectangle; so the engine drops the preview the moment a stroke begins (setTilePreviewRect).
            val tile = b.kind == BoardKind.CANVAS && session.armedBoardId == id
            try {
                val dx=((to.x-from.x)/gesture.zoom).roundToInt(); val dy=((to.y-from.y)/gesture.zoom).roundToInt()
                var rect=if(moving) b.rect.copy(x=Math.addExact(b.rect.x,dx),y=Math.addExact(b.rect.y,dy)) else resized(gesture.board.rect,handle,dx,dy)
                if(tile) {
                    // Never offer a rectangle arming would refuse (and so switch tiling off): hold the last one that fits.
                    gesture.clamped = !TileLimits.fits(rect)
                    if(gesture.clamped) rect = gesture.lastFit ?: gesture.board.rect else gesture.lastFit = rect
                }
                fun change(live: JbDocument) = if(moving && b.kind == BoardKind.ANIMATION) AnimationBoardOps.moveAll(live,id,rect.x,rect.y) else resizeBoard(live,id,rect)
                val preview=(if(moving && b.kind == BoardKind.ANIMATION) AnimationBoardOps.previewMove(doc!!,id,rect.x,rect.y) else change(doc!!).doc).boards.first { it.id == id }
                if(finished) {
                    clearGeometry(tilePreview=false,clipPreview=false)
                    if(preview != b) edit { live ->
                        if(live.id != gesture.documentId || live.boards.firstOrNull { it.id == id } != b) throw DocException("The board changed; resize again")
                        change(live)
                    }
                    // Clear live pixels after the edit is queued, so the drag goes straight to its committed picture.
                    host.previewClipMove(null,null)
                    clearTilePreview()
                    if(gesture.clamped) host.refusal("The tile can't be larger than this on this phone.")
                } else {
                    geometryPreview=preview; host.selectionChanged(preview.rect)
                    if(moving && b.kind == BoardKind.ANIMATION) host.previewClipMove(id,preview.rect)
                    if(tile) { tilePreviewShown=id; host.tilePreviewRect(id,rect) }
                    refreshTransform()
                }
            } catch(e:Exception) {
                geometryPreview=null; host.previewClipMove(null,null); host.selectionChanged(b.rect); refreshTransform()
                if(!gesture.refused) { gesture.refused=true; host.refusal(e.message ?: "Choose a smaller board size") }
                if(finished) clearGeometry()
            }
        }

        override fun cancel(control: String) {
            if(control.startsWith("handle-") || control.startsWith("clip-move")) clearGeometry()
            if(control.startsWith("sprite-cell-")) { spriteDrag=null; spriteTarget=null; refreshTransform() }
        }
        override fun frost(canvas: Canvas, element: Chrome.Element) { views[id]?.let { host.frost(canvas,it) } }
        override fun art(canvas: Canvas, element: Chrome.Element) {
            val b=board(id) ?: return
            if(b.kind == BoardKind.SPRITE) {
                val cell=when { element.id == "preview-art" -> if(spritePlaying == id)spritePlayingCell else spriteRolls[id]?.let { it.entries.getOrNull(it.cursor)?.cell }
                    element.id == "sprite-lift" -> spriteDrag?.cell
                    else -> element.id.removePrefix("sprite-cell-").toIntOrNull() } ?: return
                val bitmap=art[id to "sprite-$cell"] ?: return
                val r=element.rect; val g=b.grid ?: return
                val scale=min(r.width/g.cellW,r.height/g.cellH)
                val w=g.cellW*scale; val h=g.cellH*scale
                canvas.drawBitmap(bitmap,null,RectF(r.cx-w/2,r.cy-h/2,r.cx+w/2,r.cy+h/2),Paint(Paint.FILTER_BITMAP_FLAG)); return
            }
            val index = element.id.removePrefix("cell-").toIntOrNull() ?: return
            val frame = board(id)?.frames?.getOrNull(index)?.id ?: return
            val bitmap = art[id to frame] ?: return
            val r = element.rect
            canvas.drawBitmap(bitmap, null, RectF(r.left, r.top, r.right, r.bottom), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    private fun paperInkSignature(value: JbDocument): String {
        val t=host.transform()
        return "${value.id}:${host.contentRevision()}:${value.boards.map { it.id to it.rect }}:${t.zoom}:${t.rotation}:${t.panX}:${t.panY}"
    }
    /** Samples the actual composited surface, including paper, without reading GL from the UI thread. */
    private fun requestPaperInk() {
        val current=doc ?: return
        val t=host.transform()
        val signature=paperInkSignature(current)
        if(inkPending || signature == inkSignature) return
        val points=ArrayList<Float>(); val groups=ArrayList<Pair<String,Int>>()
        val density=context.resources.displayMetrics.density
        current.boards.forEach { b ->
            var count=0
            for(dy in listOf(-5f,0f,5f)) for(dx in listOf(-5f,0f,5f)) {
                val p=t.docToScreen(b.rect.x+(-27f+dx)*density/t.zoom,b.rect.y+(19f+dy)*density/t.zoom)
                if(p.first >= 0 && p.first < parent.width && p.second >= 0 && p.second < parent.height) {
                    points+=p.first; points+=p.second; count++
                }
            }
            if(count > 0) groups+=b.id to count
        }
        inkSignature=signature
        if(points.isEmpty()) return
        val request=inkEpoch
        inkPending=true
        host.sampleScreen(points.toFloatArray()) { colours ->
            if(!active || request != inkEpoch) return@sampleScreen
            inkPending=false
            if(doc?.let(::paperInkSignature) != signature) { requestPaperInk(); return@sampleScreen }
            var start=0
            groups.forEach { (id,count) ->
                if(start+count <= colours.size) views[id]?.let { view ->
                    view.paperInk=IconContrast.inkFor(colours.copyOfRange(start,start+count),view.paperInk)
                }
                start+=count
            }
            // A view or artwork change while the readback was pending gets a fresh request.
            requestPaperInk()
        }
    }

    private fun stripScroll(b: Board, current: Int): Float {
        if (b.kind == BoardKind.ANIMATION && stripFrames.put(b.id, b.frames.size) != b.frames.size) {
            scroll[b.id] = kotlin.math.ceil(FrameStripScroll.follow((scroll[b.id] ?: 0).toFloat(), b.frames.map { it.holdFrames },
                current, b.rect.w * host.transform().zoom, context.resources.displayMetrics.density)).toInt()
        }
        return (scroll[b.id] ?: 0).toFloat()
    }

    private fun add(id: String, mode: NewFrame) = edit { RegionDocumentOps.addFrame(it, id, mode) { UUID.randomUUID().toString() } }
    private fun frameMenu(id: String) {
        val b = board(id) ?: return
        val current = b.frames.firstOrNull { it.id == b.currentFrameId }
        val tweening = current?.tween == true
        panels.menu("Frame", listOf("Duplicate", "Link", "Blank", "Hold…", FrameTweenToggle.LABEL, "Delete"),
            listOf(null, null, null, null, tweening, null)) { n -> when(n) {
            0 -> add(id, NewFrame.DUPLICATE); 1 -> add(id, NewFrame.LINK); 2 -> add(id, NewFrame.BLANK)
            3 -> { val frame = current ?: return@menu
                textForm("Frame hold", listOf("Ticks" to "${frame.holdFrames}")) { values -> values[0].toIntOrNull()?.let { ticks -> metadata { RegionDocumentOps.setHold(it, id, frame.id, ticks) } } ?: host.refusal("Enter a whole tick count") } }
            4 -> current?.let { frame -> toggleTween(id, frame.id) }
            5 -> b.currentFrameId?.let { frame -> edit { RegionDocumentOps.deleteFrame(it, id, frame) } }
        } }
    }
    /** JB-5.40 T1: one undo step; a one-tick frame is held for two in the same step so it has room to slide. */
    internal fun toggleTween(id: String, frameId: String) {
        // The edit runs later on the paint thread; the sentence comes from the document as it stands now.
        val said = doc?.let { d -> runCatching { FrameTweenToggle.notice(FrameTweenToggle.toggle(d, id, frameId)) }.getOrNull() }
        metadata { d -> FrameTweenToggle.toggle(d, id, frameId).doc }
        said?.let(host::refusal)
    }
    fun offerCombine(a: String, b: String) {
        val first=board(a) ?: return; val second=board(b) ?: return
        panels.confirm("Combine ${first.name} and ${second.name}?", "The clips become one timeline. Drawings at the slower speed use the nearest whole number of ticks. Undo brings both clips back.", "Combine") {
            combineClips(a,b)
        }
    }
    private fun combineClips(a: String,b: String) {
        val newId=UUID.randomUUID().toString()
        pendingSelection=newId; pendingClipHint=false
        edit { d ->
            var first=true
            AnimationBoardOps.combine(d,a,b) { if(first) { first=false; newId } else UUID.randomUUID().toString() }
        }
    }
    private fun endMenu(b: Board) {
        panels.menu("When ${b.name} ends", listOf("Loop", "Ping-pong", "Hold", "Blank")) { n ->
            metadata { BoardDocumentOps.setEnd(it,b.id,BoardEnd.ALL[n]) }
        }
    }
    // ── DOC-1h / DOC-1r: document boards ─────────────────────────────────────────────────────────────

    /** The document board's options (its chrome's lines button): look, another file, read again, shape, collapse. */
    private fun documentMenu(b: Board) {
        val page = b.doc ?: return
        val looks = com.fadcam.markdoc.DocLooks.all()
        val lookName = looks.firstOrNull { it.id == page.look }?.name ?: page.look
        val links = host.documentLinks(b.id)
        val labels = listOf("Look: $lookName…", "Another document…", "Read the file again", "Shape…", "Collapse to an icon") +
            (if (links.isEmpty()) emptyList() else listOf("Links on this page…"))
        panels.menu(DocBoardFiles.title(page.path), labels) { n -> when (n) {
            0 -> panels.menu("Look", looks.map { it.name }, looks.map { it.id == page.look },
                pictures = { com.fadcam.doc.DocLookMark(context, looks[it]) }) { k ->
                metadata { d -> BoardDocumentOps.setDocLook(d, b.id, looks[k].id) } }
            1 -> chooseDocument("Show another document", current = page.path) { rel, text ->
                metadata { d -> BoardDocumentOps.setDocFile(d, b.id, rel, text) } }
            2 -> readAgain(b.id, page.path)
            3 -> shapeMenu(b)
            4 -> setCollapsed(b.id, true)
            5 -> panels.menu("Links", links.map { it.first }) { k -> host.followLink(b, links[k].second) }
        } }
    }

    /** DOC-1r: collapse to the small icon or open it again; a view change, not an undo step (as showing a layer, F2). */
    private fun setCollapsed(id: String, collapsed: Boolean) {
        stopPreview()
        if (collapsed && session.selectedBoardId == id) select(null)
        host.boardView { d -> BoardDocumentOps.setCollapsed(d, id, collapsed) }
    }

    /** The board's shape: the page keeps its width and the board's height follows the chosen aspect (one undo step). */
    private fun shapeMenu(b: Board) {
        val shapes = listOf("Phone, upright (9:16)" to (9 to 16), "Page (3:4)" to (3 to 4), "Square (1:1)" to (1 to 1),
            "A4 paper (1:1.41)" to (1000 to 1414), "Wide (16:9)" to (16 to 9))
        panels.menu("Shape", shapes.map { it.first }) { n ->
            if (b.locked) { host.refusal("Unlock the board to change its shape"); return@menu }
            val (aw, ah) = shapes[n].second
            val h = (b.rect.w.toLong() * ah / aw).toInt().coerceAtLeast(1)
            edit { d -> RegionChange(BoardDocumentOps.resize(d, b.id, RectPx(b.rect.x, b.rect.y, b.rect.w, h))) }
        }
    }

    private fun readAgain(id: String, rel: String) {
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute {
            val text = DocBoardFiles.read(context, rel)
            parent.post {
                if (!active) return@post
                if (text == null) host.refusal("That document is not in the Joy folder any more; the board keeps the words it had")
                else host.boardView { d -> BoardDocumentOps.setDocFile(d, id, rel, text) }
            }
        }
    }

    /** The Joy folder's documents, with "New document" first; [picked] gets the path and the words read from it. */
    private fun chooseDocument(title: String, current: String? = null, picked: (String, String) -> Unit) {
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute {
            val docs = try { DocBoardFiles.list(context, scan = true) } catch (e: Exception) { null }
            parent.post {
                if (!active) return@post
                if (docs == null) { host.refusal("Choose your Joy Creator folder first; documents live there"); return@post }
                val labels = listOf("New document") + docs.map { it.substringAfterLast('/') + if (it.contains('/')) "  ·  " + it.substringBeforeLast('/') else "" }
                // A tick only marks the board's current file ("Another document"); a new board's list has none (a row of
                // empty boxes read as a multi-select on the Note 9, 12-11).
                val ticks = if (current == null) null else listOf<Boolean?>(null) + docs.map { if (it == current) true else null }
                panels.menu(title, labels, ticks) { n ->
                    com.fadcam.joyfolder.android.JoyFolderHome.io().execute {
                        val rel = if (n == 0) DocBoardFiles.create(context) else docs[n - 1]
                        val text = rel?.let { DocBoardFiles.read(context, it) }
                        parent.post {
                            if (!active) return@post
                            if (rel == null || text == null) host.refusal("That document could not be read") else picked(rel, text)
                        }
                    }
                }
            }
        }
    }

    private fun createDocumentBoard(rect: RectPx, rel: String, text: String) {
        val id = UUID.randomUUID().toString(); pendingSelection = id
        edit { d -> var first = true; val ids = { if (first) { first = false; id } else UUID.randomUUID().toString() }
            BoardDocumentOps.createDocument(d, DocBoardFiles.title(rel), rect, rel, text, ids)
        }
    }

    private fun boardMenu(id: String) {
        val b=board(id) ?: return
        val candidates=doc?.boards.orEmpty().filter { b.kind == BoardKind.ANIMATION && it.kind == BoardKind.ANIMATION && it.id != id && AnimationBoardOps.touches(b.rect,it.rect) }
        val base=listOf("Select","Duplicate board","Remove board","Move…") +
            if(b.kind == BoardKind.ANIMATION) listOf("Frames…","Move all frames…","When it ends…",
                "Play only while held (UI hidden)") else emptyList()
        // DOC-1i (E1): the hold row carries a tick; every other row none.
        val ticks = base.indices.map { i -> if (i == 7) b.holdToPlay else null } + candidates.map { null }
        panels.menu(b.name,base + candidates.map { "Combine with ${it.name}" },ticks) { n -> when {
            n >= base.size -> {
                val other=candidates[n-base.size]
                val apply = { combineClips(id,other.id) }
                if(b.fps != other.fps) panels.confirm("Combine clips?", "Drawings at the slower speed are held for the nearest whole number of ticks at ${maxOf(b.fps,other.fps)} fps.", "Combine") { apply() } else apply()
            }
            n == 0 -> select(id)
            n == 1 -> if(b.kind == BoardKind.ANIMATION) moveBoardForm(b,duplicate=true) else edit { BoardDocumentOps.duplicatePassive(it,id) { UUID.randomUUID().toString() } }
            n == 2 -> if(b.kind == BoardKind.ANIMATION) panels.confirm("Remove ${b.name}?",
                "Keep the current frame on the page and remove the other frames. You can undo this.","Remove",danger = true) { edit { AnimationBoardOps.remove(it,id) } }
                else metadata { BoardDocumentOps.remove(it,id) }
            n == 3 -> moveBoardForm(b,allFrames=b.kind == BoardKind.ANIMATION)
            n == 4 -> frameMenu(id)
            n == 5 -> moveBoardForm(b,allFrames=true)
            n == 6 -> endMenu(b)
            n == 7 -> metadata { BoardDocumentOps.setHoldToPlay(it,id,!b.holdToPlay) }
        } }
    }
    private fun moveBoardForm(b: Board, allFrames: Boolean=false, duplicate: Boolean=false) {
        val documentId=doc?.id ?: return
        val suggestedX=if(duplicate) (b.rect.x.toLong()+b.rect.w+32).coerceAtMost(Int.MAX_VALUE.toLong()-b.rect.w).toInt() else b.rect.x
        textForm(if(duplicate) "Duplicate board at" else if(allFrames) "Move all frames to" else "Board position",
            listOf("X" to "$suggestedX","Y" to "${b.rect.y}")) { values ->
            val x=values[0].toIntOrNull(); val y=values[1].toIntOrNull()
            if(x == null || y == null) { host.refusal("Enter whole pixel coordinates"); return@textForm }
            val apply = {
                edit { live ->
                    if(live.id != documentId || live.boards.firstOrNull { it.id == b.id } != b) throw DocException("The board changed; choose its position again")
                    when {
                        duplicate -> AnimationBoardOps.duplicate(live,b.id,x,y) { UUID.randomUUID().toString() }
                        allFrames -> AnimationBoardOps.moveAll(live,b.id,x,y)
                        b.kind == BoardKind.ANIMATION -> AnimationBoardOps.resize(live,b.id,b.rect.copy(x=x,y=y))
                        else -> RegionChange(BoardDocumentOps.move(live,b.id,x,y))
                    }
                }
            }
            apply()
        }
    }
    fun showMenu() {
        host.ensureDocument { d ->
            if (doc == null || doc?.id != d.id) documentChanged(d)
            val labels = arrayOf("New Image board…", "New Animation board…", "New Sprite board…", "New Tile board…", "New Document board…", "Page (clear selection)") + listOf(if(allClips != null) "Stop all clips" else "Play all clips", "Export Play all…") + d.boards.map { it.name }
            panels.menu("Boards",labels.toList()) { n -> when {
                n < 3 -> beginPlacement(listOf(BoardKind.CANVAS, BoardKind.ANIMATION, BoardKind.SPRITE)[n])
                n == 3 -> beginPlacement(BoardKind.CANVAS,true)
                n == 4 -> beginPlacement(BoardKind.DOCUMENT)
                n == 5 -> { armTile(null); select(null) }; n == 6 -> if(allClips != null) { stopPreview(); refreshTransform() } else playAll(); n == 7 -> { stopPreview(); host.exportScene() }; else -> select(d.boards[n - 8].id)
            } }
        }
    }
    /** Tools → Boards (owner 11-15): drag out a new board of this kind, exactly as the Boards menu's New rows do. */
    fun startPlacing(kind: BoardKind, tile: Boolean = false) {
        host.ensureDocument { d ->
            if (doc == null || doc?.id != d.id) documentChanged(d)
            beginPlacement(kind, tile)
        }
    }

    /**
     * A board from a preset (BOT-7: Joybot opens JoyBrush with a board ready): no rectangle to drag, it is made in the
     * middle of the screen ([BoardPresetRect]) at [aspectW]:[aspectH] (each cell's shape for a sprite of [columns] x
     * [rows]), with [fps] for an animation and tiling on for [tile]. One Undo step, then selected like a dragged one.
     */
    fun createPreset(kind: BoardKind, name: String, aspectW: Int, aspectH: Int, fps: Float? = null,
                     columns: Int = 1, rows: Int = 1, tile: Boolean = false, exact: Pair<Int, Int>? = null) {
        host.ensureDocument { d ->
            if (doc == null || doc?.id != d.id) documentChanged(d)
            cancelInteractions()
            val t = host.transform()
            val a = t.screenToDoc(0f, 0f); val b = t.screenToDoc(parent.width.toFloat(), parent.height.toFloat())
            val l = minOf(a.first, b.first); val tp = minOf(a.second, b.second); val r = maxOf(a.first, b.first); val bt = maxOf(a.second, b.second)
            // Clear of the tool strip and the layer column, with room for the board's own bar beside it (BRD-chips).
            var fl = l; var fr = r
            if (t.rotation == 0f) {
                val covers = (parent as? BoardUnderChrome)?.apply { look() }?.holes.orEmpty().map { it.left to it.right }
                val free = BoardPresetRect.freeAcross(parent.width, covers, context.resources.displayMetrics.density)
                fl = t.screenToDoc(free.first, 0f).first; fr = t.screenToDoc(free.second, 0f).first
            }
            // An exact size when the caller chose one (a 512 px tile, 64 px sprite cells), else fitted to the screen.
            val rect = if (exact != null) BoardPresetRect.centred(l, tp, r, bt, exact.first, exact.second, fl, fr)
                else BoardPresetRect.fit(l, tp, r, bt, aspectW, aspectH, if (kind == BoardKind.SPRITE) columns else 1, if (kind == BoardKind.SPRITE) rows else 1, fl, fr)
            val id = UUID.randomUUID().toString(); pendingSelection = id; pendingClipHint = kind == BoardKind.ANIMATION
            if (tile) pendingTile = id
            edit { doc -> var first = true; val ids = { if (first) { first = false; id } else UUID.randomUUID().toString() }
                val made = when (kind) {
                    BoardKind.CANVAS -> BoardDocumentOps.createImage(doc, name, rect, ids)
                    BoardKind.ANIMATION -> BoardDocumentOps.createAnimation(doc, name, rect, ids)
                    BoardKind.SPRITE -> BoardDocumentOps.createSprite(doc, name, rect, SpriteGrid(columns, rows, rect.w / columns, rect.h / rows), ids)
                    else -> throw DocException("This board kind is not available for placement")
                }
                if (fps == null || kind != BoardKind.ANIMATION) made
                else made.copy(doc = made.doc.copy(boards = made.doc.boards.map { if (it.id == id) it.copy(fps = fps.coerceIn(1f, 60f)) else it }))
            }
        }
    }

    private fun beginPlacement(kind: BoardKind, tile: Boolean=false) {
        cancelInteractions()
        val placement = placementEpoch
        var start: Pair<Float, Float>? = null
        var end: Pair<Float, Float>? = null
        val overlay = object : View(context) {
            private var finished = false
            // Said on the page until the drag starts: as a banner it was gone before it was read, and nothing else showed.
            private val hint = cc.joycreator.joybrush.android.chrome.ValueHud(cc.joycreator.joybrush.android.chrome.ChromeKit(context)).also { it.showHint(PLACE_HINT) }
            init { contentDescription = PLACE_HINT }
            private fun finish(rect: RectPx? = null) {
                if (finished) return
                finished = true
                if (capture === this) capture = null
                val target = this
                this@BoardRuntimeController.parent.post {
                    if (target.parent === this@BoardRuntimeController.parent) this@BoardRuntimeController.parent.removeView(target)
                    if (rect != null && active && placement == placementEpoch) creationForm(kind, rect, tile)
                }
            }
<<<<<<< HEAD
            // JB-sel2: until the finger lands the page says what it waits for; a passing note left nothing to see.
            private val words = "Drag out the new board. Tap to cancel."
            init { contentDescription = words }
            private fun drawWaiting(canvas: Canvas) {
                val dp = resources.displayMetrics.density
                val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textAlign = Paint.Align.CENTER; textSize = 16 * dp * resources.configuration.fontScale }
                val room = width - 48 * dp
                if (text.measureText(words) > room && room > 0) text.textSize *= room / text.measureText(words)
                val x = width / 2f; val y = height / 2f; val w = text.measureText(words) / 2 + 16 * dp; val h = text.textSize / 2 + 12 * dp
                val pill = android.graphics.RectF(x - w, y - h, x + w, y + h)
                canvas.drawRoundRect(pill, h, h, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6101014.toInt() })
                canvas.drawRoundRect(pill, h, h, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff42c8ed.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.5f * dp })
                canvas.drawText(words, x, y - (text.ascent() + text.descent()) / 2, text)
            }
            override fun onDraw(canvas: Canvas) { val a = start ?: return drawWaiting(canvas); val b = end ?: a
=======
            override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) { hint.layout(0, 0, w, h) }
            override fun onDraw(canvas: Canvas) { val a = start ?: run { hint.draw(canvas); return }; val b = end ?: a
>>>>>>> 735655dca2 (JoyBrush: the brush comes back once a brought-in photo is let go, and a new board says what to do until it is dragged out (JB-sel2))
                val t = host.transform(); val p = t.screenToDoc(a.first,a.second); val q = t.screenToDoc(b.first,b.second)
                val path = Path(); listOf(p.first to p.second,q.first to p.second,q.first to q.second,p.first to q.second).forEachIndexed { n, point ->
                    val s = t.docToScreen(point.first,point.second); if (n == 0) path.moveTo(s.first,s.second) else path.lineTo(s.first,s.second)
                }; path.close()
                canvas.drawPath(path,Paint().apply { color = 0xff42c8ed.toInt(); style = Paint.Style.STROKE; strokeWidth = 2 * resources.displayMetrics.density }) }
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (finished) return true
                if (!active || placement != placementEpoch) { finish(); return true }
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { start = event.x to event.y; end = start; invalidate() }
                    MotionEvent.ACTION_MOVE -> { end = event.x to event.y; invalidate() }
                    MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> finish()
                    MotionEvent.ACTION_UP -> {
                        val a = start
<<<<<<< HEAD
                        // A tap is no board: it used to make one a single pixel big.
                        val least = 8 * resources.displayMetrics.density
                        if (a == null || abs(event.x - a.first) < least && abs(event.y - a.second) < least) { finish(); return true }
=======
                        if (a == null) { finish(); return true }
                        // A tap, or a slip of the finger, is no board (it made one 1 px wide): the words come back.
                        if (min(abs(event.x-a.first),abs(event.y-a.second)) < MIN_DRAG_DP * resources.displayMetrics.density) { start = null; end = null; invalidate(); return true }
>>>>>>> 735655dca2 (JoyBrush: the brush comes back once a brought-in photo is let go, and a new board says what to do until it is dragged out (JB-sel2))
                        val t = host.transform(); val p = t.screenToDoc(a.first,a.second); val q = t.screenToDoc(event.x,event.y)
                        val rect = RectPx(floor(min(p.first,q.first)).toInt(),floor(min(p.second,q.second)).toInt(),abs(q.first-p.first).roundToInt().coerceAtLeast(1),abs(q.second-p.second).roundToInt().coerceAtLeast(1))
                        finish(rect)
                    }
                }; return true
            }
        }
        capture = overlay; parent.addView(overlay, FrameLayout.LayoutParams(-1,-1))
<<<<<<< HEAD
=======
        overlay.announceForAccessibility(PLACE_HINT)
>>>>>>> 735655dca2 (JoyBrush: the brush comes back once a brought-in photo is let go, and a new board says what to do until it is dragged out (JB-sel2))
    }
    private fun creationForm(kind: BoardKind, rect: RectPx, tile: Boolean=false) {
        if (kind == BoardKind.DOCUMENT) { chooseDocument("New document board") { rel, text -> createDocumentBoard(rect, rel, text) }; return }
        val base = when(kind) { BoardKind.CANVAS -> "Image"; BoardKind.ANIMATION -> "Animation"; BoardKind.SPRITE -> "Sprite"; else -> "Board" }
        val fields = mutableListOf("Name" to cc.joycreator.joybrush.core.doc.BoardNames.free(base, doc?.boards.orEmpty().map { it.name }))
        if (kind == BoardKind.SPRITE) { fields += "Columns" to "1"; fields += "Rows" to "1" }
        textForm("New board", fields) { values ->
            val cols = if (kind == BoardKind.SPRITE) values[1].toIntOrNull() else 1
            val rows = if (kind == BoardKind.SPRITE) values[2].toIntOrNull() else 1
            if (cols == null || rows == null || cols < 1 || rows < 1 || rect.w % cols != 0 || rect.h % rows != 0) { host.refusal("Choose a whole grid of cells within this rectangle"); return@textForm }
            val id = UUID.randomUUID().toString(); pendingSelection = id; pendingClipHint=kind==BoardKind.ANIMATION
            if(tile) pendingTile=id
            edit { d -> var first = true; val ids = { if (first) { first = false; id } else UUID.randomUUID().toString() }
                when(kind) {
                    BoardKind.CANVAS -> BoardDocumentOps.createImage(d,values[0],rect,ids)
                    BoardKind.ANIMATION -> BoardDocumentOps.createAnimation(d,values[0],rect,ids)
                    BoardKind.SPRITE -> BoardDocumentOps.createSprite(d,values[0],rect,SpriteGrid(cols,rows,rect.w/cols,rect.h/rows),ids)
                    else -> throw DocException("This board kind is not available for placement")
                }
            }
        }
    }
    private fun textForm(title: String, fields: List<Pair<String,String>>, done: (List<String>) -> Unit) {
        panels.form(title,fields,done)
    }
    private fun togglePlay(id: String) { if (playingBoard == id) { stopPreview(); refreshTransform() } else startPlay(id) }
    private fun startPlay(id: String, mode: PlayMode = PlayMode.of(doc?.boards?.firstOrNull { it.id == id }?.end ?: "loop"), hover: Boolean = false) {
        if (!active && !uiHidden) return
        val b = board(id) ?: return; if (b.frames.isEmpty()) return
        stopPreview(cancelHover = !hover); playingBoard = id; clock = PlaybackClock(b, mode); started = SystemClock.uptimeMillis(); refreshOnion(); tick.run()
    }
    /** The S Pen remote's "play" (W1-P031): stops whatever is playing, else plays the selected animation clip. */
    fun togglePlaySelected() {
        if (!active) return
        if (playingBoard != null || allClips != null) { stopPreview(); refreshTransform(); return }
        val id = session.selectedBoardId?.takeIf { board(it)?.kind == BoardKind.ANIMATION }
        if (id == null) { host.refusal("Pick an animation clip first"); return }
        startPlay(id)
    }

    /** The S Pen remote's onion skin toggle (W1-P031) for the selected animation clip. */
    fun toggleOnionSelected() {
        if (!active) return
        val id = session.selectedBoardId?.takeIf { board(it)?.kind == BoardKind.ANIMATION }
        if (id == null) { host.refusal("Pick an animation clip first"); return }
        if (!onionBoards.add(id)) onionBoards.remove(id)
        refreshOnion(); refreshTransform()
    }

    fun playAll() {
        if(!active) return
        val clips=doc?.boards.orEmpty().filter { it.kind == BoardKind.ANIMATION && it.frames.isNotEmpty() }
        if(clips.isEmpty()) { host.refusal("Add an Animation clip to play"); return }
        stopPreview(); allClips=ClipPlaybackScheduler(clips); started=SystemClock.uptimeMillis(); host.onion(null); tick.run()
    }
    private val tick = object : Runnable {
        override fun run() {
            if (!active && !uiHidden) return
            val elapsed = (SystemClock.uptimeMillis() - started).toDouble()
            val all=allClips
            // TWEEN-LIVE: one step gives the frames, the in-betweens (tweening holds wake on every tick) and the wake-up;
            // a clip without tweens keeps its old frame clock exactly.
            val step = if(all != null) all.step(elapsed) else {
                val id=playingBoard ?: return; val b=board(id) ?: return; val c=clock ?: return
                TweenPlayback.step(listOf(b to c), elapsed).also { previewFrame=it.frames[id] }
            }
            val frames=step.frames; val next=step.nextMs
            if(frames != previewFrames || step.tweens != previewTweens) {
                val moved = frames != previewFrames
                previewFrames=frames; previewTweens=step.tweens; host.previewTweens(frames, step.tweens)
                if(moved) refreshTransform()
            }
            // Hold / Blank retain their final preview. Stop, paint, a different play or document change clears it.
            if(next.isFinite()) parent.postDelayed(this,ceil(next-elapsed).toLong().coerceIn(1,250))
        }
    }
    companion object {
        /** JB-sel2: said on the page while a new board waits for its drag; a drag narrower than this makes none. */
        internal const val PLACE_HINT = "Drag out where the board goes"
        private const val MIN_DRAG_DP = 8f
        /** DOC-1i: one log line per hidden-UI tap or hold, so a device run can tell what the tap did. */
        const val HIDDEN_TAG = "JoyBrushHiddenTap"
        /** Frame thumbnails held at once (80 x 80, 25.6 KB each: about 327). */
        internal const val THUMB_CACHE_BYTES = 8 * 1024 * 1024
        /** At most half of them asked for at once (JB-ANIM-03), so a batch never pushes out a frame still wanted. */
        internal const val MAX_THUMB_DEMAND = THUMB_CACHE_BYTES / (80 * 80 * 4) / 2
        internal fun resized(r: RectPx, handle: Int, dx: Int, dy: Int): RectPx {
            require(handle in 0..7)
            var left = r.x.toLong(); var top = r.y.toLong(); var right = left + r.w; var bottom = top + r.h
            if (handle in listOf(0,6,7)) left = (left+dx).coerceAtMost(right-1)
            if (handle in listOf(2,3,4)) right = (right+dx).coerceAtLeast(left+1)
            if (handle in listOf(0,1,2)) top = (top+dy).coerceAtMost(bottom-1)
            if (handle in listOf(4,5,6)) bottom = (bottom+dy).coerceAtLeast(top+1)
            require(listOf(left,top,right,bottom,right-left,bottom-top).all { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }) { "Choose a smaller board size" }
            return RectPx(left.toInt(),top.toInt(),(right-left).toInt(),(bottom-top).toInt())
        }
        /** Native drag gap addresses the original order, before removing the dragged stable ID. */
        internal fun reordered(ids: List<String>, frame: String, gap: Int): List<String> {
            val from = ids.indexOf(frame); require(from >= 0)
            require(gap in 0..ids.size)
            return ids.toMutableList().apply { removeAt(from); add((gap - if (gap > from) 1 else 0).coerceIn(0,size),frame) }
        }
    }
}
