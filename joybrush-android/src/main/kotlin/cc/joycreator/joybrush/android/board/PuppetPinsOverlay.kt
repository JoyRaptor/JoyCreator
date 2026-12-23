package cc.joycreator.joybrush.android.board

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.handoff.AvatarExport
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.puppet.PuppetBoardMath
import cc.joycreator.joybrush.core.puppet.PuppetBoards
import cc.joycreator.joybrush.core.puppet.PuppetJson
import cc.joycreator.joybrush.core.puppet.PuppetPinMath
import cc.joycreator.joybrush.core.puppet.PuppetPins
import cc.joycreator.joybrush.core.puppet.PuppetRoles
import java.io.File

/**
 * W1-P026: placing puppet pins on a drawing. A mode over the whole screen: a row of part chips (the chosen one solid
 * cyan with its word cut out), Remove pin, Open in Avatar Studio and Done. A tap on the drawing puts the chosen part's
 * pin there (and moves on to the next part not yet pinned); a press on a pin drags it.
 *
 * Below, when the drawing has other boards, the character board ([PuppetBoardsBar]): each board can be a mouth shape or a
 * face button of the character.
 *
 * The pins and the boards' parts live beside the drawing, in `puppets/<drawing file>.json` next to it ([sidecar]), so the
 * document format (DOC_VERSION) is untouched. While the mode is open the drawing does not take strokes; Done closes it.
 */
@SuppressLint("ViewConstructor")
class PuppetPinsOverlay private constructor(
    private val activity: Activity,
    private val kit: ChromeKit,
    private val canvas: JbCanvasView,
    private val store: File?,
    private val name: String,
) : FrameLayout(activity) {

    companion object {
        private const val TAG = "JoyBrushPuppet"

        /** Where [drawing]'s pins are kept: `puppets/<file name>.json` in the drawing's own folder. */
        fun sidecar(drawing: File): File = File(File(drawing.parentFile, "puppets"), drawing.name + ".json")

        /** [drawing]'s name when it is a drawing in JoyBrush's own list (what the lobby and Avatar's way back open), else null. */
        private fun listed(context: android.content.Context, drawing: File?): String? {
            val dir = cc.joycreator.joybrush.android.library.DrawingLibrary.dir(context) ?: return null
            val f = drawing?.absoluteFile?.normalize() ?: return null
            return f.name.takeIf { f.parentFile == dir.absoluteFile.normalize() && it.endsWith(".joybrush") }
        }

        /**
         * Open the mode over [root] (the screen's top layout) for the drawing saved in [drawing] (null: pins are not
         * kept after the screen closes). [name] is what the character will be called. [chrome], the room's own bars, is
         * out of sight while the mode is open: the mode's see-through bar lies over them and its words were unreadable.
         */
        fun open(activity: Activity, kit: ChromeKit, root: ViewGroup, canvas: JbCanvasView, drawing: File?, name: String, chrome: View? = null): PuppetPinsOverlay =
            PuppetPinsOverlay(activity, kit, canvas, drawing?.let(::sidecar), name).also {
                it.drawingFile = listed(activity, drawing)
                it.chrome = chrome
                root.addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
    }

    /** The drawing's file name in JoyBrush's list, or null (a bench or a drawing outside the list): the character's way back. */
    private var drawingFile: String? = null
    private var chrome: View? = null
    private var pins: PuppetPins = PuppetPins()
    private var boards: PuppetBoards = PuppetBoards()
    private var chosen: String = PuppetRoles.ALL.first()
    private var dragging: String? = null
    private var busy = false
    private val chipRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val pinField = PinField()
    private val boardsBar = PuppetBoardsBar(activity, kit, ::chip) { next -> boards = next; save() }

    init {
        isClickable = true
        addView(pinField, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = kit.dpi(8f)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                // Drawers are never opaque (~55% see-through).
                setColor(ColorUtils.setAlphaComponent(kit.p.panel, 0x8C))
                cornerRadius = kit.dp(16f)
            }
        }
        bar.addView(TextView(activity).apply {
            text = activity.getString(R.string.jb_puppet_hint)
            textSize = 12f
            setTextColor(kit.p.drawerInk)
            kit.words(this)
            setPadding(kit.dpi(4f), 0, kit.dpi(4f), kit.dpi(6f))
        })
        bar.addView(HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow)
        })
        bar.addView(boardsBar.view)
        val barParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP).apply {
            val m = kit.dpi(8f); setMargins(m, m, m, m)
        }
        addView(bar, barParams)
        // Clear the status bar and a camera cut-out.
        ViewCompat.setOnApplyWindowInsetsListener(bar) { v, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()).top
            (v.layoutParams as LayoutParams).topMargin = kit.dpi(8f) + top
            v.requestLayout()
            insets
        }
        load()
        rebuildChips()
        val others = AvatarExport.otherBoards(canvas)
        boardsBar.show(others, PuppetBoardMath.keep(boards, others.map { it.id }))
    }

    // ── the pins on disk ──

    private fun load() {
        val f = store ?: return
        val text = try { if (f.isFile) f.readText(Charsets.UTF_8) else null } catch (e: Exception) {
            Log.w(TAG, "pins not read", e); null
        }
        pins = PuppetJson.decode(text)
        boards = PuppetJson.decodeBoards(text)
        chosen = PuppetRoles.ALL.firstOrNull { pins.of(it) == null } ?: chosen
    }

    private fun save() {
        val f = store ?: return
        val text = PuppetJson.encodeSidecar(pins, boards)
        Thread({
            try {
                f.parentFile?.mkdirs()
                val tmp = File(f.parentFile, f.name + ".tmp")
                tmp.writeText(text, Charsets.UTF_8)
                if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw java.io.IOException("rename failed") }
            } catch (e: Exception) {
                Log.w(TAG, "pins not saved", e)
            }
        }, "jb-puppet-save").start()
    }

    // ── the bar ──

    private fun roleName(role: String): String = activity.getString(when (role) {
        "head" -> R.string.jb_puppet_role_head
        "handL" -> R.string.jb_puppet_role_handL
        "handR" -> R.string.jb_puppet_role_handR
        "hips" -> R.string.jb_puppet_role_hips
        "footL" -> R.string.jb_puppet_role_footL
        "footR" -> R.string.jb_puppet_role_footR
        else -> R.string.jb_puppet_role_tail
    })

    private fun rebuildChips() {
        chipRow.removeAllViews()
        for (role in PuppetRoles.ALL) {
            val word = roleName(role)
            val on = role == chosen
            chip(chipRow, if (pins.of(role) != null) "$word ✓" else word, on,
                activity.getString(if (on) R.string.jb_puppet_role_label_on else R.string.jb_puppet_role_label, word)) {
                chosen = role; rebuildChips(); pinField.invalidate()
            }
        }
        chip(chipRow, activity.getString(R.string.jb_puppet_remove), false, activity.getString(R.string.jb_puppet_remove_label)) {
            val next = PuppetPinMath.remove(pins, chosen)
            if (next != pins) { pins = next; save(); rebuildChips(); pinField.invalidate() }
        }
        chip(chipRow, activity.getString(R.string.jb_puppet_open), false, activity.getString(R.string.jb_puppet_open_label)) { openInAvatar() }
        chip(chipRow, activity.getString(R.string.jb_puppet_done), false, activity.getString(R.string.jb_puppet_done_label)) { close() }
    }

    private fun chip(row: LinearLayout, text: String, on: Boolean, label: String, tap: () -> Unit) {
        val v = Chip(text, on)
        kit.label(v, label)
        v.setOnClickListener { tap() }
        row.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, kit.dpi(32f)).apply {
            marginEnd = kit.dpi(6f)
        })
    }

    private fun openInAvatar() {
        if (busy) return
        busy = true
        cc.joycreator.joybrush.android.chrome.JbPopups.note(activity, activity.getString(R.string.jb_puppet_preparing), cc.joycreator.joybrush.android.chrome.JbNoteKind.INFO, long = false)
        AvatarExport.open(activity, canvas, name, pins, PuppetBoardMath.keep(boards, AvatarExport.otherBoards(canvas).map { it.id }), drawingFile) { problem ->
            busy = false
            if (problem != null) cc.joycreator.joybrush.android.chrome.JbPopups.note(activity, problem, cc.joycreator.joybrush.android.chrome.JbNoteKind.ERROR) else close()
        }
    }

    fun close() {
        (parent as? ViewGroup)?.removeView(this)
    }

    // Attach and detach, so the bars come back however the mode ends.
    override fun onAttachedToWindow() { super.onAttachedToWindow(); chrome?.visibility = View.INVISIBLE }

    override fun onDetachedFromWindow() { chrome?.visibility = View.VISIBLE; super.onDetachedFromWindow() }

    // ── the drawing under the pins ──

    /** Screen px (this view's, which is the canvas's: both fill the screen) to 0..1 of the frame; null while opening. */
    private fun toFrame(sx: Float, sy: Float): Pair<Float, Float>? {
        val r = AvatarExport.frame(canvas) ?: return null
        val (dx, dy) = canvas.view.screenToDoc(sx, sy)
        return Pair((dx - r.x) / r.w, (dy - r.y) / r.h)
    }

    private fun toScreen(x: Float, y: Float): Pair<Float, Float>? {
        val r = AvatarExport.frame(canvas) ?: return null
        return canvas.view.docToScreen(r.x + x * r.w, r.y + y * r.h)
    }

    private inner class PinField : View(activity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = kit.dp(11f) }
        private val dash = DashPathEffect(floatArrayOf(kit.dp(6f), kit.dp(5f)), 0f)

        // HOV-b (12-18): a pen or mouse over a pin is told whose pin it is and that it drags.
        private val hoverSpots = com.fadcam.ui.faditor.HoverSpots(this) { sx, sy -> pinLabelAt(sx, sy) }

        override fun onHoverEvent(event: MotionEvent): Boolean {
            hoverSpots.onHover(event)
            return super.onHoverEvent(event)
        }

        private fun pinLabelAt(sx: Float, sy: Float): CharSequence? {
            val r = AvatarExport.frame(canvas) ?: return null
            val (x, y) = toFrame(sx, sy) ?: return null
            val z = canvas.view.zoom
            val hit = PuppetPinMath.pick(pins, x, y, kit.dp(24f), r.w * z, r.h * z) ?: return null
            return "${roleName(hit.role)} pin: drag to move it"
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && canvas.hand.isHandNow()) return true   // a palm pins nothing
                    val r = AvatarExport.frame(canvas) ?: return true
                    val (x, y) = toFrame(e.x, e.y) ?: return true
                    val z = canvas.view.zoom
                    val hit = PuppetPinMath.pick(pins, x, y, kit.dp(24f), r.w * z, r.h * z)
                    if (hit != null) {
                        dragging = hit.role
                        if (chosen != hit.role) { chosen = hit.role; rebuildChips() }
                    } else {
                        val next = PuppetPinMath.place(pins, chosen, x, y)
                        if (next == pins) return true
                        pins = next
                        dragging = chosen
                    }
                    invalidate()
                }
                MotionEvent.ACTION_MOVE -> {
                    val role = dragging ?: return true
                    if (e.pointerCount > 1) return true
                    val (x, y) = toFrame(e.x, e.y) ?: return true
                    pins = PuppetPinMath.move(pins, role, x, y)
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging != null) {
                        dragging = null
                        // The part just pinned is done: offer the next one still unpinned.
                        if (pins.of(chosen) != null) chosen = PuppetRoles.ALL.firstOrNull { pins.of(it) == null } ?: chosen
                        save(); rebuildChips(); invalidate()
                    }
                }
            }
            return true
        }

        override fun onDraw(c: Canvas) {
            val r = AvatarExport.frame(canvas) ?: return
            // The picture Avatar Studio will get: a faint dashed edge.
            val a = canvas.view.docToScreen(r.x.toFloat(), r.y.toFloat())
            val b = canvas.view.docToScreen((r.x + r.w).toFloat(), r.y.toFloat())
            val d = canvas.view.docToScreen((r.x + r.w).toFloat(), (r.y + r.h).toFloat())
            val e = canvas.view.docToScreen(r.x.toFloat(), (r.y + r.h).toFloat())
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = kit.dp(1f)
            paint.pathEffect = dash
            paint.color = ColorUtils.setAlphaComponent(kit.p.drawerInk, 0x66)
            val path = android.graphics.Path().apply {
                moveTo(a.first, a.second); lineTo(b.first, b.second); lineTo(d.first, d.second); lineTo(e.first, e.second); close()
            }
            c.drawPath(path, paint)
            paint.pathEffect = null
            for (p in pins.pins) {
                val (sx, sy) = toScreen(p.x, p.y) ?: continue
                val radius = kit.dp(9f)
                paint.style = Paint.Style.FILL
                paint.color = kit.p.boardPuppetStart
                c.drawCircle(sx, sy, radius, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = kit.dp(2f)
                paint.color = 0xFFFFFFFF.toInt()
                c.drawCircle(sx, sy, radius, paint)
                // The chosen part wears the selected ring (a state colour is a ring, never a fill).
                if (p.role == chosen) {
                    paint.strokeWidth = kit.dp(2f)
                    paint.color = kit.p.stateSelected
                    c.drawCircle(sx, sy, radius + kit.dp(4f), paint)
                }
                val word = roleName(p.role)
                words.color = 0xCC000000.toInt()
                c.drawText(word, sx + radius + kit.dp(5f) + 1f, sy + kit.dp(4f) + 1f, words)
                words.color = 0xFFFFFFFF.toInt()
                c.drawText(word, sx + radius + kit.dp(5f), sy + kit.dp(4f), words)
            }
        }
    }

    /** A chip: ON is solid cyan with the word punched out; OFF is a faint outline with the word in drawer ink. */
    private inner class Chip(private val text: String, private val on: Boolean) : View(activity) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = kit.dp(12f) }
        private val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = kit.dp(12f); xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        }

        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((p.measureText(text) + kit.dp(24f)).toInt(), kit.dpi(32f))

        override fun onDraw(cv: Canvas) {
            val radius = kit.dp(16f)
            val baseline = height / 2f - (p.descent() + p.ascent()) / 2f
            if (on) {
                val layer = cv.saveLayer(null, null)
                p.style = Paint.Style.FILL
                p.color = kit.p.stateSelected
                cv.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, p)
                cv.drawText(text, kit.dp(12f), baseline, cut)
                cv.restoreToCount(layer)
                return
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = kit.dp(1f)
            p.color = ColorUtils.setAlphaComponent(kit.p.drawerInk, 0x40)
            val inset = p.strokeWidth / 2
            cv.drawRoundRect(inset, inset, width - inset, height - inset, radius, radius, p)
            p.style = Paint.Style.FILL
            p.color = kit.p.drawerInk
            cv.drawText(text, kit.dp(12f), baseline, p)
        }
    }
}
