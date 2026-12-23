package cc.joycreator.joybrush.core.brush.imports

import cc.joycreator.joybrush.core.brush.BrushInput
import cc.joycreator.joybrush.core.brush.BrushValidate
import cc.joycreator.joybrush.core.brush.InputCurve
import cc.joycreator.joybrush.core.brush.TipAngleSource
import kotlin.math.sqrt

/**
 * BRUSH-IMPORT (11-13): real Krita presets, into the layout [KritaImport] already maps.
 *
 * Krita writes a preset as `<Preset paintopid="paintbrush" name="…">` followed by a flat list of
 * `<param type="…" name="…">value</param>` entries (about 200 for the Pixel engine), with nested XML such as the tip
 * (`brush_definition`) and the sensor curves (`SizeSensor`, …) held as CDATA text. [KritaImport] was written against
 * a simplified `<paintop id="Pixel">` layout and refused every real file ("its preset XML has no <paintop id>").
 * This translator turns the real form into that layout, so every rule, limit and warning [KritaImport] already has
 * applies unchanged:
 *
 * - `paintopid` → `<paintop id>`, with Krita's internal engine ids turned into the names [KritaImport] gates on
 *   (`paintbrush` → `Pixel`, `colorsmudge` → `ColorSmudge`, `hairybrush` → `Hairy`, …; unknown ids pass through and
 *   are refused there by name).
 * - The tip: an `auto_brush` mask generator becomes `<brush_definition type="auto_mask">` with its `1;ratio` cell and
 *   `<param name="PixelSize">` from its diameter; a picture tip by file name becomes a named predefined tip (kept by
 *   name, not drawn: the file is not in the preset). The tip's `spacing` becomes `<spacing>`.
 * - Each sensor that is switched on (`PressureSize`, `PressureOpacity`, …) becomes one `<curve sensor= name=>` per
 *   input it lists, with the input's own curve (Krita's default straight line when it gives none).
 * - Every other short setting is kept as `<raw_…>` so [KritaImport] stores it raw in `extensions`, as it does for
 *   anything it cannot map.
 *
 * Returns null when [presetXml] is not the real form, so the old layout keeps reading exactly as before.
 */
internal object KritaRealPreset {
    private val PRESET = Regex("""^\s*(?:<\?xml[^>]*\?>\s*)?<Preset\b([^>]*)>""")
    private val PARAM = Regex("""<param\b([^>]*)>(.*?)</param>""", RegexOption.DOT_MATCHES_ALL)
    private val ATTR = Regex("""([A-Za-z_:][\w.:-]*)\s*=\s*("[^"]*"|'[^']*')""")
    private val CDATA = Regex("""^\s*<!\[CDATA\[(.*)]]>\s*$""", RegexOption.DOT_MATCHES_ALL)

    /** Krita's internal engine ids → the names [KritaImport]'s engine gate speaks. */
    private val ENGINES = mapOf(
        "paintbrush" to "Pixel", "colorsmudge" to "ColorSmudge", "hairybrush" to "Hairy",
        "spraybrush" to "Spray", "sketchbrush" to "Sketch", "deformbrush" to "Deform",
        "particlebrush" to "Particle", "curvebrush" to "Curve", "hatchingbrush" to "Hatching",
        "gridbrush" to "Grid", "experimentbrush" to "Shape", "filter" to "Filter",
        "tangentnormal" to "TangentNormal", "roundmarker" to "Quick",
    )

    /** A switched-on sensor setting → the curve name [KritaImport] maps it with. */
    private val SENSORS = listOf(
        "Size" to "size", "Opacity" to "opacity", "Flow" to "flow",
        "Rotation" to "rotation", "Scatter" to "scattering",
        "Softness" to "hardness", "Ratio" to "ratio",
    )

    /**
     * What a real preset says in numbers the old layout has no words for (BRA-1). [KritaImport] lays these over what it
     * read from the translated XML.
     */
    class Facts(val name: String?) {
        /** The tip's file, when it is a picture, and how much of its own size it is drawn at. */
        var tipFile: String? = null
        var tipScale = 1f
        /** Files the preset carries inside itself: name in lower case to base64. */
        val resources = LinkedHashMap<String, String>()
        var hardness: Float? = null
        var square = false
        var angleDegrees = 0f
        var angleSource: TipAngleSource? = null
        val angleInputs = ArrayList<InputCurve>()
        var angleJitter = 0f
        var size = 1f
        var opacity = 1f
        var flow = 1f
        /** Brush widths to either side; null when scatter is off. */
        var scatter: Float? = null
        var bothAxes = true
        var blend = "normal"
        var buildUp = false
        /** Paper tooth for a brush with a texture of its own, 0 for none. */
        var texture = 0f
        /** 0..1 each, for a colour smudge brush. */
        var smudgeRate = 0.5f
        var colorRate = 0f
        val losses = LinkedHashSet<String>()
    }

    class Real(val xml: String, val facts: Facts)

    fun translate(presetXml: String): Real? {
        val head = PRESET.find(presetXml) ?: return null
        val presetAttrs = attrs(head.groupValues[1])
        val engineId = presetAttrs["paintopid"]?.trim().orEmpty()
        val params = LinkedHashMap<String, String>()
        for (m in PARAM.findAll(presetXml, head.range.last + 1)) {
            val name = attrs(m.groupValues[1])["name"] ?: continue
            val raw = m.groupValues[2]
            params[name] = CDATA.find(raw)?.groupValues?.get(1) ?: unescape(raw.trim())
        }
        val facts = Facts(presetAttrs["name"]?.trim()?.takeIf { it.isNotEmpty() })
        for (m in RESOURCE.findAll(presetXml)) {
            val a = attrs(m.groupValues[1])
            val file = (a["filename"] ?: a["name"])?.lowercase() ?: continue
            if (a["type"]?.lowercase() == "patterns") continue
            facts.resources[file.substringAfterLast('/')] = (CDATA.find(m.groupValues[2])?.groupValues?.get(1) ?: m.groupValues[2]).filterNot { it.isWhitespace() }
        }
        settings(params, facts)
        val out = StringBuilder()
        val engine = if (engineId.isEmpty()) "" else ENGINES[engineId.lowercase()] ?: engineId
        out.append("<paintop")
        if (engine.isNotEmpty()) out.append(" id=\"").append(esc(engine)).append('"')
        out.append('>')
        params["brush_definition"]?.let { tip(it, out, facts) }
        for ((setting, curveName) in SENSORS) {
            if (!on(params, "Pressure$setting")) continue
            // Off, the setting stands at its strength; shared, one curve is laid over every input.
            if (params["${setting}UseCurve"]?.trim() == "false") continue
            val shared = if (params["${setting}UseSameCurve"]?.trim() == "false") null
                else params["${setting}commonCurve"]?.trim()?.trimEnd(';')?.takeIf { it.isNotEmpty() }
            val inputs = sensorsOf(params["${setting}Sensor"].orEmpty(), shared)
            if (setting == "Rotation") { rotation(inputs, number(params, "RotationValue", 1f), facts); continue }
            if (inputs.size > 1 && (params["${setting}curveMode"]?.trim() ?: "0") != "0") facts.losses += "the way its controls add up"
            for (s in inputs) out.append("<curve sensor=\"").append(esc(s.id)).append("\" name=\"").append(curveName)
                .append("\" commonCurve=\"").append(esc(s.onOurAxis())).append("\"/>")
        }
        for ((name, value) in params) {
            if (name == "brush_definition" || name.endsWith("Sensor") || value.length > MAX_RAW_CHARS) continue
            out.append("<raw_").append(elementName(name)).append(" value=\"").append(esc(value)).append("\"/>")
        }
        out.append("</paintop>")
        return Real(out.toString(), facts)
    }

    private fun on(params: Map<String, String>, key: String) = params[key]?.trim() == "true"
    private fun number(params: Map<String, String>, key: String, none: Float) =
        params[key]?.trim()?.toFloatOrNull()?.takeIf { it.isFinite() } ?: none

    /** Everything that is one number or one switch. */
    private fun settings(params: Map<String, String>, facts: Facts) {
        if (on(params, "PressureSize")) facts.size = number(params, "SizeValue", 1f).coerceIn(0.01f, 1f)
        if (on(params, "PressureOpacity")) facts.opacity = number(params, "OpacityValue", 1f).coerceIn(0f, 1f)
        if (on(params, "PressureFlow")) facts.flow = number(params, "FlowValue", 1f).coerceIn(0f, 1f)
        if (on(params, "PressureScatter")) {
            facts.scatter = number(params, "ScatterValue", 1f).coerceIn(0f, 10f)
            val x = params["Scattering/AxisX"]?.trim() != "false"
            val y = params["Scattering/AxisY"]?.trim() != "false"
            if (!x && !y) facts.scatter = null
            facts.bothAxes = x
        }
        val op = params["CompositeOp"]?.trim().orEmpty()
        when {
            on(params, "EraserMode") || op == "erase" -> facts.blend = "erase"
            op == "multiply" || op == "screen" -> facts.blend = op
            op.isNotEmpty() && op != "normal" -> facts.losses += "its blend mode"
        }
        facts.buildUp = params["PaintOpAction"]?.trim() == "1"
        if (on(params, "Texture/Pattern/Enabled")) {
            facts.texture = number(params, "Texture/Strength/StrengthValue", 0.5f).coerceIn(0.2f, 0.8f)
            facts.losses += "its paper texture (your own paper shows instead)"
        }
        if (on(params, "MaskingBrush/Enabled")) facts.losses += "its second tip"
        if (listOf("h", "s", "v", "Mix", "Darken").any { on(params, "Pressure$it") }) facts.losses += "colour that shifts with the pen"
        val color = params["ColorSource/Type"]?.trim().orEmpty()
        if (color.isNotEmpty() && color != "plain") facts.losses += "its own way of choosing colour"
        if (on(params, "PressureMirror")) facts.losses += "a tip that flips over"
        if (on(params, "PressureSharpness")) facts.losses += "its sharpened edge"
        if (on(params, "PressureSpacing")) facts.losses += "spacing that changes with the pen"
        facts.smudgeRate = if (params["PressureSmudgeRate"]?.trim() == "false") 1f else number(params, "SmudgeRateValue", 0.5f).coerceIn(0f, 1f)
        facts.colorRate = if (on(params, "PressureColorRate")) number(params, "ColorRateValue", 0f).coerceIn(0f, 1f) else 0f
    }

    /** The turn of the tip. A curve that only reshapes "follow the stroke" is let go; the following is what the eye sees. */
    private fun rotation(inputs: List<Sensor>, strength: Float, facts: Facts) {
        for (s in inputs) when (s.id) {
            "drawingangle" -> {
                facts.angleSource = TipAngleSource.stroke
                facts.angleDegrees += s.attrs["angleOffset"]?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f
            }
            "ascension" -> facts.angleSource = TipAngleSource.penAzimuth
            "rotation" -> facts.angleSource = TipAngleSource.penBarrel
            "fuzzy" -> facts.angleJitter = (180f * strength).coerceIn(0f, 180f)
            "pressure", "speed", "fuzzystroke" -> {
                val input = when (s.id) { "pressure" -> BrushInput.pressure; "speed" -> BrushInput.speed; else -> BrushInput.strokeRandom }
                val points = s.points()
                if (points != null) facts.angleInputs += InputCurve(input, points.map { (x, y) -> listOf(x, -180f * (2f * y - 1f) * strength) })
            }
            else -> facts.losses += "a tip that turns with the pen's ${s.id}"
        }
    }

    private fun tip(definition: String, out: StringBuilder, facts: Facts) {
        val brush = Regex("""<Brush\b([^>]*)>""").find(definition)?.let { attrs(it.groupValues[1]) } ?: return
        val type = brush["type"]?.lowercase().orEmpty()
        val mask = Regex("""<MaskGenerator\b([^>]*)/?>""").find(definition)?.let { attrs(it.groupValues[1]) }
        fun ofTip(key: String) = brush[key]?.toFloatOrNull()?.takeIf { it.isFinite() }
        facts.angleDegrees -= (ofTip("angle") ?: 0f) * 57.29578f // counted the other way round, in radians
        val auto = ofTip("autoSpacingCoeff")?.takeIf { brush["useAutoSpacing"] == "1" && it > 0f }
        val across = mask?.get("diameter")?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 1f } ?: 1f
        // Automatic spacing is a step that grows with the root of the size, as a share of the size it was saved at.
        (auto?.let { it / sqrt(across) } ?: ofTip("spacing"))?.takeIf { it > 0f }?.let {
            out.append("<spacing mode=\"space\" value=\"").append(it).append("\"/>")
        }
        if (type == "auto_brush") {
            fun fade(key: String) = mask?.get(key)?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
            // 1 is a crisp edge, 0 fades from the middle; the "soft" kind fades by a curve that starts at the middle.
            facts.hardness = (fade("hfade") + fade("vfade")) / 2f * (if (mask?.get("id") == "soft") SOFT else 1f)
            facts.square = mask?.get("type")?.let { it != "circle" } == true
            if ((mask?.get("spikes")?.toFloatOrNull() ?: 2f) > 2f) facts.losses += "the points of its star-shaped tip"
            if ((ofTip("density") ?: 1f) < 1f || (ofTip("randomness") ?: 0f) > 0f) facts.losses += "the speckle in its tip"
            val ratio = mask?.get("ratio")?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: 1f
            out.append("<brush_definition type=\"auto_mask\"><cell row=\"0\" col=\"0\" value=\"1;")
                .append(ratio.coerceIn(0f, 1f)).append("\"/></brush_definition>")
            mask?.get("diameter")?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }?.let {
                out.append("<param type=\"range\" name=\"PixelSize\" value=\"").append(it).append("\"/>")
            }
        } else {
            val file = brush["filename"] ?: brush["name"] ?: ""
            facts.tipFile = file
            facts.tipScale = (ofTip("scale")?.takeIf { it > 0f } ?: 1f) * (if ((brush["BrushVersion"] ?: "1") == "1") 2f else 1f)
            out.append("<brush_definition type=\"predefined\" name=\"").append(esc(file)).append("\"/>")
        }
    }

    /** One input of a setting: its id, its own attributes and its curve in Krita's spelling. */
    private class Sensor(val id: String, val attrs: Map<String, String>, val curve: String) {
        /** The curve as points, or null when it is not one ([KritaImport] says why for the settings it reads itself). */
        fun points(): List<List<Float>>? = curve.split(';').filter { it.isNotBlank() }.map { p ->
            p.split(',').let { listOf(it[0].trim().toFloatOrNull() ?: return null, it.getOrNull(1)?.trim()?.toFloatOrNull() ?: return null) }
        }.takeIf { it.isNotEmpty() && it.size <= BrushValidate.MAX_CURVE_POINTS && it.all { (x, y) -> x in 0f..1f && y.isFinite() } }

        /**
         * The curve along Joy Brush's axis for the same input. Krita's lean reads 1 upright and falls as the pen goes
         * down, ours the other way (and its xtilt stops at 60 degrees, ours at 90); its distance and fade run over a
         * length of their own, ours over 1000 px.
         */
        fun onOurAxis(): String {
            val p = points() ?: return curve
            val out = when (id) {
                "declination" -> p.asReversed().map { (x, y) -> listOf(1f - x, y) }
                "xtilt", "ytilt" -> p.asReversed().map { (x, y) -> listOf((1f - x) * 2f / 3f, y) }
                "distance" -> {
                    val share = (attrs["length"]?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: 30f) / 1000f
                    if (share > 1f) return curve else p.map { (x, y) -> listOf(x * share, y) }
                }
                else -> return curve
            }
            return out.joinToString(";") { "${it[0]},${it[1]}" }
        }
    }

    /**
     * `<params id="pressure"><curve>…</curve></params>` (one input) or `<params id="sensorslist">` with
     * `<ChildSensor id="…">` children (several). [shared] is the curve laid over all of them, when the setting shares
     * one. A sensor with no curve is Krita's default straight line.
     */
    private fun sensorsOf(sensorXml: String, shared: String?): List<Sensor> {
        val children = Regex("""<ChildSensor\b([^>]*?)(/>|>(.*?)</ChildSensor>)""", RegexOption.DOT_MATCHES_ALL)
            .findAll(sensorXml).toList()
        if (children.isNotEmpty()) return children.mapNotNull { m ->
            val a = attrs(m.groupValues[1])
            val id = a["id"]?.takeIf { it != "sensorslist" } ?: return@mapNotNull null
            Sensor(id, a, shared ?: curveOf(m.groupValues[3]) ?: STRAIGHT)
        }
        val a = Regex("""<params\b([^>]*)""").find(sensorXml)?.let { attrs(it.groupValues[1]) }.orEmpty()
        val id = a["id"] ?: "pressure"
        return if (id == "sensorslist") emptyList() else listOf(Sensor(id, a, shared ?: curveOf(sensorXml) ?: STRAIGHT))
    }

    private fun curveOf(xml: String): String? =
        Regex("""<curve>(.*?)</curve>""", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)
            ?.trim()?.trimEnd(';')?.takeIf { it.isNotEmpty() }

    private fun attrs(text: String): Map<String, String> =
        ATTR.findAll(text).associate { it.groupValues[1] to unescape(it.groupValues[2].substring(1, it.groupValues[2].length - 1)) }

    /** "MaskingBrush/Preset/FlowValue" → "MaskingBrush_Preset_FlowValue": a legal element name, still readable. */
    private fun elementName(name: String): String =
        name.replace(Regex("""[^\w.-]"""), "_").ifEmpty { "unnamed" }

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    private fun unescape(s: String): String =
        s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private const val MAX_RAW_CHARS = 200
    private const val STRAIGHT = "0,0;1,1"
    /** Krita's "soft" tip against a round one of the same fade. */
    private const val SOFT = 0.4f
    private val RESOURCE = Regex("""<resource\b([^>]*)>(.*?)</resource>""", RegexOption.DOT_MATCHES_ALL)
}
