package cc.joycreator.joybrush.core.markdoc

/** A font the host's measurer and drawer understand: a family, a size in px, bold, italic. */
data class DocFont(val family: Family, val sizePx: Float, val bold: Boolean = false, val italic: Boolean = false) {
    enum class Family { SANS, SERIF, MONO }
}

/** Ascent and descent are positive distances from the baseline, in px. */
data class FontMetrics(val ascent: Float, val descent: Float)

/** The host measures text; the engine never guesses a width (Android: Paint; PC tests: a fixed-advance fake). */
interface TextMeasurer {
    fun width(text: String, font: DocFont): Float
    fun metrics(font: DocFont): FontMetrics
}

/**
 * How a document looks. Every length is px at scale 1 (hosts scale the whole style for zoom), every colour ARGB.
 * E1 fills these from the default looks and an Obsidian CSS subset; nothing here loads anything.
 */
data class DocStyle(
    val background: Int = 0xFF101114.toInt(),
    val text: Int = 0xFFE8E8EA.toInt(),
    val heading: Int = 0xFFFFFFFF.toInt(),
    val link: Int = 0xFF5CD6FF.toInt(),
    val muted: Int = 0xFF9A9AA2.toInt(),
    val codeText: Int = 0xFFE8E8EA.toInt(),
    val codeBg: Int = 0xFF1E2026.toInt(),
    val quoteBar: Int = 0xFF5CD6FF.toInt(),
    val quoteText: Int = 0xFFC4C4CA.toInt(),
    val rule: Int = 0xFF3A3B42.toInt(),
    val tableLine: Int = 0xFF3A3B42.toInt(),
    val tableHeaderBg: Int = 0xFF1A1B20.toInt(),
    val checkbox: Int = 0xFF9A9AA2.toInt(),
    val checkboxOn: Int = 0xFF5CD6FF.toInt(),
    val bodyFamily: DocFont.Family = DocFont.Family.SANS,
    val headingFamily: DocFont.Family = DocFont.Family.SANS,
    val bodySize: Float = 16f,
    /** h1..h6 as multiples of the body size. */
    val headingScale: List<Float> = listOf(2.0f, 1.6f, 1.3f, 1.15f, 1.0f, 0.9f),
    val headingBold: Boolean = true,
    val codeScale: Float = 0.9f,
    /** Line height as a multiple of the font's own height. */
    val lineSpacing: Float = 1.35f,
    /** Space between blocks, in body ems. */
    val blockGap: Float = 0.75f,
    val marginX: Float = 20f,
    val marginY: Float = 20f,
    val listIndent: Float = 1.6f,      // ems
    val quoteIndent: Float = 1.0f,     // ems
    val quoteBarWidth: Float = 3f,
    val codePad: Float = 0.6f,         // ems
    val cellPad: Float = 0.5f,         // ems
    val ruleWidth: Float = 1f,
    val lineWidth: Float = 1f,
) {
    fun body(): DocFont = DocFont(bodyFamily, bodySize)
    fun headingFont(level: Int): DocFont =
        DocFont(headingFamily, bodySize * headingScale[(level - 1).coerceIn(0, headingScale.size - 1)], bold = headingBold)
    fun codeFont(): DocFont = DocFont(DocFont.Family.MONO, bodySize * codeScale)
    val em: Float get() = bodySize

    /** The whole look bigger or smaller (zoom, the prompter's A-/A+): every length times [k]. */
    fun scaled(k: Float): DocStyle = copy(
        bodySize = bodySize * k, marginX = marginX * k, marginY = marginY * k, quoteBarWidth = quoteBarWidth * k,
        ruleWidth = maxOf(1f, ruleWidth * k), lineWidth = maxOf(1f, lineWidth * k),
    )

    companion object {
        @kotlin.jvm.JvmField
        val DEFAULT = DocStyle()
    }
}
