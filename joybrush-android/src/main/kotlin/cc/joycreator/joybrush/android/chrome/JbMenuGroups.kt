package cc.joycreator.joybrush.android.chrome

/**
 * Joybot's menu in JoyBrush (UI-JBRAND §K "Menu groups" and "Joybot's corner", owner 12-04): the old ⋯ menu's rows in
 * eight groups with clearer homes, shown as icon tiles with a word under each, four to a row. The chosen tile inverts
 * (the same rule as the brush shelf) and its rows show under the tiles. Every ⋯ row has exactly one home here. Since
 * BOT-g1 they stand in Joybot's chat, not in a panel of their own.
 */
object JbMenuGroups {

    /** The groups in the spec's order. [glyph] is the placeholder until ART-1's `ic_jb_group_<id>` arrives. */
    enum class Group(val id: String, val title: String, val glyph: String, val about: String) {
        BRUSH("brush", "Brush", "B", "This brush's settings, and whether it makes lines"),
        PEN("pen", "Fingers and pen", "P", "What your fingers and the pen do, and how the pen's line is steadied"),
        TILT("tilt", "Tilt", "T", "The tilt pad, and tipping the paper with the phone"),
        PAINT("paint", "Paint physics", "Pp", "How paint behaves: washes, drying, paper grain and fibres, water detail"),
        FILES("files", "Files", "F", "Share a picture, save a copy, open, bring in pictures, export, record the screen"),
        LAYERS("layers", "Layers", "L", "What Flatten does with hidden layers; clear the drawing"),
        SCREEN("screen", "Screen", "S", "Where the panels and the paper sit; put everything back"),
        LOOK("look", "Look", "Lk", "How JoyBrush looks, and the engine switches under Advanced");

        val art: String get() = JbArt.group(id)
    }

    /** Every row of the old ⋯ menu, by a stable key, and the group it lives in now. */
    val ROWS: Map<String, Group> = linkedMapOf(
        "brush.settings" to Group.BRUSH,
        "brush.lines" to Group.BRUSH,
        "pen.fingers" to Group.PEN,   // JB-FINGERS: the finger and pen modes
        "pen.stabilizer" to Group.PEN,
        "pen.smoothing" to Group.PEN,
        "tilt.pad" to Group.TILT,
        "tilt.phone" to Group.TILT,
        "paint.dry" to Group.PAINT,
        "paint.wash" to Group.PAINT,
        "paint.lift" to Group.PAINT,
        "paint.grain" to Group.PAINT,
        "paint.fibres" to Group.PAINT,
        "paint.water" to Group.PAINT,
        "files.share" to Group.FILES, // JBF-1
        "files.save" to Group.FILES,
        "files.open" to Group.FILES,
        "files.screen" to Group.FILES, // FLD-f: a copy of a screen drawing (only with the app's recorder)
        "files.recent" to Group.FILES,
        "files.export" to Group.FILES,
        "files.record" to Group.FILES, // EVD-i: record a lecture (only with the app's screen recorder)
        "layers.words" to Group.LAYERS, // W1-P037: words in a TextLab look, on a new layer (only with the app's host)
        "layers.flatten" to Group.LAYERS,
        "layers.clear" to Group.LAYERS,
        "screen.paperAside" to Group.SCREEN,
        "screen.putBack" to Group.SCREEN,
        "look.sheet" to Group.LOOK,
        "look.advanced" to Group.LOOK,
    )

    /** The rows a group holds, in order. */
    fun rowsOf(g: Group): List<String> = ROWS.filterValues { it == g }.keys.toList()

    /** The tiles laid out in rows of [perRow] (four on a phone). */
    fun tileRows(perRow: Int = 4, locked: Boolean = false): List<List<Group>> =
        Group.values().filter { !locked || it != Group.FILES }.chunked(perRow)   // a sketch over the lock screen has no files (W1-P032)

    /** A stored group id back to its group; anything unknown opens Brush. */
    fun of(id: String?): Group = Group.values().firstOrNull { it.id == id } ?: Group.BRUSH
}
