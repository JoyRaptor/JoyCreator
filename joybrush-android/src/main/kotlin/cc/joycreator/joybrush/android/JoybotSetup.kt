package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.GuideSettings
import cc.joycreator.joybrush.core.guide.SymmetryMath
import cc.joycreator.joybrush.core.paper.PaperCatalogue
import cc.joycreator.joybrush.core.paper.PaperState
import cc.joycreator.joybrush.core.shape.Pt
import java.util.Locale

/**
 * BOT4-b: the plain-word commands Joybot uses for a drawing's guides (symmetry, radial, grid, perspective, ruler) and its paper.
 * Pure: it turns words plus what is on screen now into the next [GuideSettings] or [Paper]; [JoybotHands] hands the result to the
 * screen, which applies it exactly as its own sheet would (so Undo, saving and the overlay behave as if the person did it).
 * A bad line refuses the WHOLE request in words, before anything changes.
 */
object JoybotSetup {

    /** The guides after [lines]. [launch] gives the screen's own placement for a launch name (perspective, ruler...), or null. */
    @Throws(HandsException::class)
    fun guides(now: GuideSettings, lines: List<String>, pageW: Int, pageH: Int, launch: (String) -> GuideSettings?): Pair<GuideSettings, List<String>> =
        guides(now, lines, RectPx(0, 0, pageW, pageH), launch)

    /** The same on a [page] that need not begin at 0,0: one cropped at its left or top. */
    @Throws(HandsException::class)
    fun guides(now: GuideSettings, lines: List<String>, page: RectPx, launch: (String) -> GuideSettings?): Pair<GuideSettings, List<String>> {
        var g = now
        val said = ArrayList<String>()
        fun at(x: Double, y: Double) = Pt(page.x + page.w * x, page.y + page.h * y)
        for (raw in lines) {
            val line = raw.trim().lowercase(Locale.US)
            if (line.isEmpty()) continue
            val words = line.split(Regex("\\s+"))
            val n = words.drop(1).firstNotNullOfOrNull { it.toIntOrNull() }
            when (words[0]) {
                "symmetry", "mirror" -> {
                    val across = words.any { it == "horizontal" || it == "across" || it == "top-bottom" }
                    val count = n ?: 2
                    val (a, b) = if (across) at(0.15, 0.5) to at(0.85, 0.5) else at(0.5, 0.15) to at(0.5, 0.85)
                    g = g.copy(symmetry = Guide.Symmetry(a, b, count = count, kaleido = words.contains("kaleido")))
                    said += if (across) "mirror across the middle (top to bottom)" else "mirror down the middle (left to right)"
                }
                "radial", "kaleidoscope", "mandala" -> {
                    val count = n ?: 6
                    g = g.copy(symmetry = Guide.Symmetry(at(0.5, 0.35), at(0.5, 0.65), count = count,
                        kaleido = words[0] == "kaleidoscope" || words.contains("kaleido")))
                    said += "radial symmetry, $count copies round the centre"
                }
                "grid" -> {
                    val spacing = n?.toDouble() ?: GuideSettings.DEFAULT_GRID.spacing
                    g = g.copy(grid = Guide.Grid(spacing))
                    said += "a grid every ${spacing.toInt()} px"
                }
                "isometric" -> { g = g.copy(isometric = launch("isometric")?.isometric ?: Guide.Isometric(60.0)); said += "an isometric grid" }
                "perspective" -> {
                    val pts = n ?: 2
                    if (pts !in 1..3) throw HandsException("Perspective has 1, 2 or 3 vanishing points, not $pts.")
                    g = g.copy(perspective = launch("perspective-$pts")?.perspective
                        ?: throw HandsException("The perspective guide can't be placed right now."))
                    said += "$pts-point perspective"
                }
                "ruler" -> {
                    val r = launch("ruler")?.tracers?.lastOrNull { it is Guide.Ruler } ?: Guide.Ruler(at(0.2, 0.5), at(0.8, 0.5))
                    if (g.tracers.none { it is Guide.Ruler }) g = g.copy(tracers = g.tracers + r)
                    said += "a ruler"
                }
                "snap" -> {
                    val on = words.getOrNull(1) != "off"
                    g = g.copy(snapEnabled = on); said += if (on) "snapping on" else "snapping off (the guides stay, the pull goes)"
                }
                "off", "remove", "hide" -> {
                    when (val what = words.getOrNull(1) ?: throw HandsException("Say what to turn off: off symmetry, off grid, off all.")) {
                        "symmetry", "mirror", "radial", "kaleidoscope" -> g = g.copy(symmetry = null)
                        "grid" -> g = g.copy(grid = null)
                        "isometric" -> g = g.copy(isometric = null)
                        "perspective" -> g = g.copy(perspective = null)
                        "ruler", "rulers" -> g = g.copy(tracers = g.tracers.filter { it !is Guide.Ruler })
                        "all", "guides", "everything" -> g = GuideSettings(snapEnabled = g.snapEnabled)
                        else -> throw HandsException("I can turn off: symmetry, grid, isometric, perspective, ruler, all. Not “$what”.")
                    }
                    said += "${words[1]} off"
                }
                "clear" -> { g = GuideSettings(snapEnabled = g.snapEnabled); said += "every guide off" }
                else -> throw HandsException("Guide lines I know: symmetry [horizontal], radial <copies>, kaleidoscope <copies>, grid [px],"
                    + " isometric, perspective <1-3>, ruler, snap on|off, off <guide>, clear. Not “${raw.trim()}”.")
            }
        }
        g.symmetry?.let { s ->
            if (s.count < 1 || s.count > SymmetryMath.MAX_COUNT) throw HandsException("Symmetry copies must be 1 to ${SymmetryMath.MAX_COUNT}, not ${s.count}.")
        }
        g.refusalFor()?.let { throw HandsException(it) }
        if (said.isEmpty()) throw HandsException("Give guide lines like “symmetry” or “radial 8”.")
        return g to said
    }

    /** The guides on now, in words. */
    fun guidesInWords(g: GuideSettings): String {
        if (g.isEmpty) return "No guides on."
        val on = ArrayList<String>()
        g.symmetry?.let { s ->
            on += if (s.count <= 2) "symmetry (mirror)" else "radial symmetry ×${s.count}" + if (s.kaleido) " (kaleidoscope)" else ""
        }
        g.grid?.let { on += "grid ${it.spacing.toInt()} px" }
        g.isometric?.let { on += "isometric grid" }
        g.perspective?.let { on += "${it.vanishingPoints.size}-point perspective" }
        val rulers = g.tracers.count { it is Guide.Ruler }
        if (rulers > 0) on += if (rulers == 1) "a ruler" else "$rulers rulers"
        return "Guides on: " + on.joinToString(", ") + (if (!g.snapEnabled) " (snapping off)" else "") + "."
    }

    /** The paper after [lines] ("look Watercolour cold press", "colour #F4EBD9", "tint none", "surface smooth", "show 60"...). */
    @Throws(HandsException::class)
    fun paper(now: Paper, lines: List<String>, cat: PaperCatalogue): Pair<Paper, List<String>> {
        var p = now
        val said = ArrayList<String>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val verb = line.substringBefore(' ').lowercase(Locale.US)
            val rest = line.substringAfter(' ', "").trim().trim('"', '“', '”')
            when (verb) {
                "look", "paper" -> {
                    val look = find(rest, cat.looks.map { it.id to it.name }, "paper look")
                    p = p.copy(lookId = look, textureId = cat.looks.first { it.id == look }.defaultSurface ?: p.textureId)
                    said += "paper ${cat.looks.first { it.id == look }.name}"
                }
                "colour", "color", "flat" -> {
                    p = p.copy(lookId = null, color = colour(rest)); said += "a flat ${p.color} paper"
                }
                "tint" -> {
                    p = if (rest.lowercase(Locale.US) in setOf("none", "off", "clear")) p.copy(tint = null) else p.copy(tint = colour(rest))
                    said += if (p.tint == null) "the look's own colours" else "tinted ${p.tint}"
                }
                "surface", "texture", "grain" -> {
                    if (rest.lowercase(Locale.US) in setOf("smooth", "none", "off")) { p = p.copy(textureId = null); said += "a smooth surface" }
                    else {
                        val id = find(rest, cat.surfaces.map { it.id to it.name }, "surface")
                        p = p.copy(textureId = id); said += "surface ${cat.surfaces.first { it.id == id }.name}"
                    }
                }
                "show" -> { p = p.copy(show = pct(rest, verb)); said += "look shown ${rest.trim('%')}%" }
                "bite", "tooth" -> { p = p.copy(bite = pct(rest, verb)); said += "brushes feel the surface ${rest.trim('%')}%" }
                "scale", "size" -> {
                    val s = rest.toFloatOrNull()?.takeIf { it in 0.25f..4f } ?: throw HandsException("Paper scale is 0.25 to 4, not “$rest”.")
                    p = p.copy(textureScale = s); said += "paper scale ${rest}x"
                }
                "transparent", "checker" -> {
                    val on = rest.lowercase(Locale.US) !in setOf("off", "no", "false")
                    p = p.copy(screenTransparent = on); said += if (on) "a see-through (checkerboard) screen" else "the paper shown on screen"
                }
                "light", "relief" -> {
                    p = p.copy(light = when (rest.lowercase(Locale.US)) { "on", "yes" -> true; "off", "no" -> false; else -> null })
                    said += "relief lighting ${p.light?.let { if (it) "on" else "off" } ?: "as the look says"}"
                }
                else -> throw HandsException("Paper lines I know: look <name>, colour #RRGGBB, tint #RRGGBB|none, surface <name>|smooth,"
                    + " show <0-100>, bite <0-100>, scale <0.25-4>, transparent on|off, light on|off|auto. Not “$line”.")
            }
        }
        if (said.isEmpty()) throw HandsException("Give paper lines like “look Cold press” or “colour #F4EBD9”.")
        PaperState.problems(p, cat).firstOrNull()?.let { throw HandsException(it.replaceFirstChar { c -> c.uppercase() } + ".") }
        return p to said
    }

    /** The paper and what it can be, in words (for the model's choice). */
    fun paperInWords(p: Paper, cat: PaperCatalogue): String {
        val look = p.lookId?.let { id -> cat.looks.firstOrNull { it.id == id }?.name } ?: "flat ${p.color}"
        val surf = p.textureId?.let { id -> cat.surfaces.firstOrNull { it.id == id }?.name } ?: "smooth"
        return "Paper: $look, surface $surf, shown ${Math.round(p.show * 100)}%, bite ${Math.round(p.bite * 100)}%" +
            (p.tint?.let { ", tinted $it" } ?: "") + (if (p.screenTransparent) ", see-through screen" else "") + ".\n" +
            "Looks: " + cat.looks.joinToString(", ") { it.name } + ".\nSurfaces: smooth, " + cat.surfaces.joinToString(", ") { it.name } + "."
    }

    private fun find(ref: String, items: List<Pair<String, String>>, kind: String): String {
        if (ref.isBlank()) throw HandsException("Name the $kind: " + items.joinToString(", ") { it.second } + ".")
        val r = ref.lowercase(Locale.US)
        items.firstOrNull { it.first == r || it.second.lowercase(Locale.US) == r }?.let { return it.first }
        val hits = items.filter { it.second.lowercase(Locale.US).contains(r) || it.first.contains(r.replace(' ', '_')) }
        if (hits.size == 1) return hits[0].first
        if (hits.size > 1) throw HandsException("Several ${kind}s match “$ref”: ${hits.joinToString { it.second }}.")
        throw HandsException("No $kind is called “$ref”. There are: " + items.joinToString(", ") { it.second } + ".")
    }

    private fun colour(s: String): String {
        val m = Regex("^#?([0-9a-fA-F]{6})$").find(s.trim()) ?: throw HandsException("A colour is #RRGGBB, not “$s”.")
        return "#" + m.groupValues[1].uppercase(Locale.US)
    }

    private fun pct(s: String, what: String): Float {
        val v = s.trim().trimEnd('%').toFloatOrNull()?.takeIf { it in 0f..100f } ?: throw HandsException("$what is 0 to 100, not “$s”.")
        return v / 100f
    }
}
