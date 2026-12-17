package cc.joycreator.joybrush.android.library

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cc.joycreator.joybrush.android.JbColors
import com.fadcam.joyfolder.android.JoyFolderHome
import java.util.concurrent.Executors
import cc.joycreator.joybrush.android.chrome.JbAsk
import cc.joycreator.joybrush.android.chrome.JbPopups

/**
 * Every drawing, as pictures: open one, start a new one, rename or delete (to Trash) with a long press.
 *
 * Built in code in the studio's language (old black, zinc panels, the room's gradient only on the one "new" card) so it
 * needs no layouts or strings. Drawings put back from Trash, or found in the Joy Creator folder after a reinstall, are
 * brought in each time this opens ([DrawingLibrary.syncFromFolder]).
 */
class DrawingsActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private var openedAt = 0L
    private lateinit var grid: GridLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = GROUND
        window.navigationBarColor = GROUND
        val scroll = ScrollView(this).apply { setBackgroundColor(GROUND); isFillViewport = true }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        scroll.addView(col)
        val back = text("‹ Back", 15f, MUTED).apply {
            setPadding(0, dp(4), 0, dp(10))
            setOnClickListener { finish() }
            tip(this, "Back")
        }
        col.addView(back)
        col.addView(text("Drawings", 26f, INK).apply { typeface = Typeface.DEFAULT_BOLD })
        status = text("", 13f, MUTED).apply { setPadding(0, dp(4), 0, dp(12)) }
        col.addView(status)
        grid = GridLayout(this).apply { columnCount = 2 }
        col.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refresh()
        // Bring in anything new in the folder (put back from Trash, copied in, a reinstall), then show it.
        if (JoyFolderHome.isChosen(this)) {
            val app = applicationContext
            JoyFolderHome.io().execute {
                val added = try { DrawingLibrary.syncFromFolder(app) } catch (e: Exception) { 0 }
                if (added > 0) runOnUiThread { if (!isFinishing && !isDestroyed) refresh() }
            }
        }
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun refresh() {
        val all = DrawingLibrary.list(this)
        status.text = when (all.size) {
            0 -> "Nothing yet. Start one below."
            1 -> "1 drawing · kept in your Joy Creator folder"
            else -> "${all.size} drawings · kept in your Joy Creator folder"
        }
        grid.removeAllViews()
        grid.addView(newCard())
        for (d in all) grid.addView(card(d))
    }

    private fun cellParams(): GridLayout.LayoutParams {
        val w = (resources.displayMetrics.widthPixels - dp(16) * 2 - dp(10)) / 2
        return GridLayout.LayoutParams().apply {
            width = w
            height = ViewGroup.LayoutParams.WRAP_CONTENT
            setMargins(0, 0, if (grid.childCount % 2 == 0) dp(10) else 0, dp(12))
        }
    }

    private fun newCard(): View {
        val jb = JbColors.palette(this)
        val box = FrameLayout(this)
        box.layoutParams = cellParams()
        val tile = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(jb.roomStart, jb.roomEnd))
                .apply { cornerRadius = dp(12).toFloat() }
        }
        box.addView(tile, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH()))
        val plus = text("+  New drawing", 15f, Color.WHITE).apply {
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        tile.addView(plus, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        box.setOnClickListener {
            if (!firstTap()) return@setOnClickListener
            // EVD-q: the screen's size at once; a hold asks the size (a photo's, or a page for print or video).
            startActivity(cc.joycreator.joybrush.android.picture.NewDrawingActivity.intent(this))
        }
        box.setOnLongClickListener {
            if (firstTap()) startActivity(cc.joycreator.joybrush.android.picture.NewDrawingActivity.atSize(this))
            true
        }
        tip(box, "New drawing (hold to pick a size)")
        return box
    }

    private fun card(d: DrawingLibrary.Drawing): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.layoutParams = cellParams()
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply { setColor(PANEL); cornerRadius = dp(12).toFloat() }
            clipToOutline = true
        }
        box.addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH()))
        val path = d.thumbPath
        if (path != null) {
            io.execute {
                val bmp = try { BitmapFactory.decodeFile(path) } catch (t: Throwable) { null }
                if (bmp != null) runOnUiThread { if (!isDestroyed) image.setImageBitmap(bmp) }
            }
        } else {
            image.setImageDrawable(null)
        }
        box.addView(text(d.name, 13f, INK).apply {
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(2), dp(6), dp(2), 0)
        })
        val ago = if (d.modified > 0) DateUtils.getRelativeTimeSpanString(d.modified).toString() else ""
        box.addView(text(ago, 11f, MUTED).apply { setPadding(dp(2), dp(1), dp(2), 0) })
        box.setOnClickListener { open(d.file) }
        box.setOnLongClickListener { actions(d); true }
        box.contentDescription = "${d.name}, $ago. Long press to rename or delete."
        tip(box, d.name)
        return box
    }

    private fun actions(d: DrawingLibrary.Drawing) {
        // A menu on a thing: the pop-up kit's menu (Joybot with his checklist; Delete in red, moved in clear of him).
        JbPopups.ask(this, JbAsk.Kind.MENU)
            .title(d.name)
            .items(listOf("Rename", "Delete")) { which -> if (which == 0) rename(d) else delete(d) }
            .show()
    }

    private fun rename(d: DrawingLibrary.Drawing) {
        val input = EditText(this).apply { setText(d.name); setSelectAllOnFocus(true); setSingleLine(true) }
        JbPopups.ask(this, JbAsk.Kind.NAME)
            .title(cc.joycreator.joybrush.android.R.string.jb_rename_title)
            .view(input)
            .positive(cc.joycreator.joybrush.android.R.string.jb_rename) {
                val name = input.text.toString()
                val app = applicationContext
                JoyFolderHome.io().execute {
                    val ok = DrawingLibrary.rename(app, d.file, name)
                    runOnUiThread { if (!ok) toast(getString(cc.joycreator.joybrush.android.R.string.jb_name_not_allowed)); if (!isFinishing && !isDestroyed) refresh() }
                }
            }
            .negative(android.R.string.cancel)
            .show()
    }

    private fun delete(d: DrawingLibrary.Drawing) {
        JbPopups.ask(this, JbAsk.Kind.DELETE, danger = true)
            .title(getString(cc.joycreator.joybrush.android.R.string.jb_delete_title, d.name))
            .message(getText(cc.joycreator.joybrush.android.R.string.jb_delete_message))
            .positive(cc.joycreator.joybrush.android.R.string.jb_delete) {
                val app = applicationContext
                JoyFolderHome.io().execute {
                    val problem = DrawingLibrary.delete(app, d.file)
                    runOnUiThread {
                        toast(if (problem == null) "Moved to Trash." else cc.joycreator.joybrush.android.chrome.PlainWords.forPerson("Not deleted: $problem."))
                        if (!isFinishing && !isDestroyed) refresh()
                    }
                }
            }
            .negative(android.R.string.cancel)
            .show()
    }

    private fun thumbH(): Int = ((resources.displayMetrics.widthPixels - dp(42)) / 2 * 3) / 4

    private fun text(s: String, sp: Float, color: Int) = TextView(this).apply {
        text = s
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    }

    private fun tip(v: View, label: String) {
        if (v.contentDescription == null) v.contentDescription = label
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) v.tooltipText = label
    }

    /**
     * Open a drawing once. Two quick taps used to open two drawing screens on the same file, and the
     * one underneath later saved its older picture over the newer one.
     */
    private fun open(file: String) {
        if (!firstTap()) return
        startActivity(DrawingLibrary.openIntent(this, file))
    }

    private fun firstTap(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - openedAt < 1000) return false
        openedAt = now
        return true
    }

    private fun toast(s: String) = JbPopups.note(this, s)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val GROUND = 0xFF050507.toInt()
        const val PANEL = 0xFF1C1C22.toInt()
        const val INK = 0xFFE9E9EE.toInt()
        const val MUTED = 0xFFA1A1AC.toInt()
    }
}
