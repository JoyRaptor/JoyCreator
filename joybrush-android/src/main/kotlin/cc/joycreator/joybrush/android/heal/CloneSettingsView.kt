package cc.joycreator.joybrush.android.heal

import android.annotation.SuppressLint
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.CutoutPill

/**
 * GOTO-e: the clone / heal button's settings, opened by holding it (house rule: holding a tool opens its settings).
 * Clone / Heal / Spot heal as cyan cut-out pills, the brush size and softness as sliders; every control carries a hover
 * label, and a line under the pills says how the chosen one is used.
 */
@SuppressLint("ViewConstructor")
class CloneSettingsView(
    private val kit: ChromeKit,
    private var settings: CloneSettings,
    private val changed: (CloneSettings) -> Unit,
) : LinearLayout(kit.context) {
    private val how = TextView(context)

    init {
        orientation = VERTICAL
        heading("Brush")
        val group = LinearLayout(context).apply { orientation = HORIZONTAL }
        val words = listOf("Clone", "Heal", "Spot heal")
        val labels = listOf(
            "Clone: copies exactly from the source point you long-press",
            "Heal: copies the texture from the source but takes the colour and light around where you brush",
            "Spot heal: tap or brush over a spot or blemish; it finds clean paint nearby by itself",
        )
        val pills = words.mapIndexed { i, w -> CutoutPill(kit, w, i == settings.mode.ordinal).also { kit.label(it, labels[i]) } }
        pills.forEachIndexed { i, p ->
            p.setOnClickListener {
                if (p.chosen) return@setOnClickListener
                pills.forEach { it.chosen = it === p }
                update(settings.copy(mode = CloneSettings.Mode.entries[i]))
            }
            group.addView(p, LayoutParams(0, kit.dpi(40f), 1f).apply { if (i > 0) marginStart = kit.dpi(4f) })
        }
        addView(group)
        how.textSize = 11f
        how.setTextColor(kit.ink(0.6f))
        how.setPadding(kit.dpi(6f), kit.dpi(6f), kit.dpi(6f), 0)
        addView(how)
        slider("Size", "Brush size: bigger to the right", CloneSettings.MIN_SIZE, CloneSettings.MAX_SIZE, settings.sizePx,
            { "Size: $it px" }) { update(settings.copy(sizePx = it)) }
        slider("Softness", "Softness: a soft, fading edge to the right, a hard edge to the left", 0, 100,
            (settings.softness * 100).toInt(), { "Softness: $it%" }) { update(settings.copy(softness = it / 100f)) }
        explain()
    }

    private fun update(next: CloneSettings) { settings = next; changed(next); explain() }

    private fun explain() {
        how.text = when (settings.mode) {
            CloneSettings.Mode.CLONE -> "Long-press where to copy from, then brush where it should go. The source follows your brush."
            CloneSettings.Mode.HEAL -> "Long-press a clean patch, then brush over the blemish: its texture, the colour around."
            CloneSettings.Mode.SPOT -> "Tap a spot, or brush over a scratch. No source needed."
        }
    }

    private fun heading(words: String) = addView(TextView(context).apply {
        text = words
        textSize = 12f
        setTextColor(kit.p.drawerInk)
        setPadding(kit.dpi(6f), kit.dpi(10f), kit.dpi(6f), kit.dpi(6f))
    })

    private fun slider(name: String, label: String, min: Int, max: Int, start: Int, shown: (Int) -> String, moved: (Int) -> Unit) {
        val title = TextView(context).apply {
            textSize = 12f
            setTextColor(kit.p.drawerInk)
            setPadding(kit.dpi(6f), kit.dpi(10f), kit.dpi(6f), 0)
            text = shown(start)
        }
        val seek = SeekBar(context).apply { this.max = max - min; progress = (start - min).coerceIn(0, max - min) }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar, p: Int, fromUser: Boolean) { title.text = shown(p + min); if (fromUser) moved(p + min) }
            override fun onStartTrackingTouch(b: SeekBar) {}
            override fun onStopTrackingTouch(b: SeekBar) {}
        })
        kit.label(seek, "$label ($name)")
        kit.label(title, label)
        addView(title); addView(seek)
    }
}
