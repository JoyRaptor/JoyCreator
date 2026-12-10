package cc.joycreator.joybrush.core.markdoc

/**
 * DOC-1 E1: the document looks that ship. The owner picks which stay (card pick 3); until then all four are offered,
 * Clean dark first (unsure calls become settings). A user's own `.css` in Supplies/Looks goes through [DocCss].
 */
object DocLooks {

    class Look(val id: String, val name: String, val style: DocStyle)

    @kotlin.jvm.JvmField
    val CLEAN_DARK = Look("clean-dark", "Clean dark", DocStyle.DEFAULT)

    @kotlin.jvm.JvmField
    val PAPER = Look("paper", "Paper", DocStyle(
        background = 0xFFF6F1E7.toInt(), text = 0xFF2B2722.toInt(), heading = 0xFF1A1714.toInt(), link = 0xFF8A4B14.toInt(),
        muted = 0xFF7D756B.toInt(), codeText = 0xFF2B2722.toInt(), codeBg = 0xFFEAE2D3.toInt(), quoteBar = 0xFFB98A55.toInt(),
        quoteText = 0xFF4D463E.toInt(), rule = 0xFFD8CDBB.toInt(), tableLine = 0xFFD8CDBB.toInt(), tableHeaderBg = 0xFFEDE5D6.toInt(),
        checkbox = 0xFF7D756B.toInt(), checkboxOn = 0xFF8A4B14.toInt(),
        bodyFamily = DocFont.Family.SERIF, headingFamily = DocFont.Family.SERIF, lineSpacing = 1.45f,
    ))

    /** Reading off a phone while talking to the lens: big, plain, high contrast, generous lines, short columns. */
    @kotlin.jvm.JvmField
    val BIG_PROMPTER = Look("big-prompter", "Big prompter", DocStyle(
        background = 0xFF000000.toInt(), text = 0xFFFFFFFF.toInt(), heading = 0xFFFFE27A.toInt(), link = 0xFF8FE3FF.toInt(),
        muted = 0xFFB0B0B0.toInt(), codeText = 0xFFFFFFFF.toInt(), codeBg = 0xFF1A1A1A.toInt(), quoteBar = 0xFFFFE27A.toInt(),
        quoteText = 0xFFE0E0E0.toInt(), rule = 0xFF444444.toInt(), tableLine = 0xFF444444.toInt(), tableHeaderBg = 0xFF141414.toInt(),
        bodySize = 26f, headingScale = listOf(1.4f, 1.25f, 1.12f, 1.05f, 1f, 1f), lineSpacing = 1.55f, blockGap = 1.0f,
        marginX = 28f, marginY = 28f,
    ))

    /** Close to Obsidian's own dark reading view, for people bringing their vault. */
    @kotlin.jvm.JvmField
    val OBSIDIAN = Look("obsidian", "Obsidian-like", DocStyle(
        background = 0xFF1E1E1E.toInt(), text = 0xFFDADADA.toInt(), heading = 0xFFDADADA.toInt(), link = 0xFFA88BFA.toInt(),
        muted = 0xFF999999.toInt(), codeText = 0xFFDADADA.toInt(), codeBg = 0xFF262626.toInt(), quoteBar = 0xFFA88BFA.toInt(),
        quoteText = 0xFFB3B3B3.toInt(), rule = 0xFF363636.toInt(), tableLine = 0xFF363636.toInt(), tableHeaderBg = 0xFF242424.toInt(),
        checkbox = 0xFF999999.toInt(), checkboxOn = 0xFFA88BFA.toInt(),
        headingScale = listOf(1.8f, 1.6f, 1.4f, 1.2f, 1.1f, 1.0f), lineSpacing = 1.3f,
    ))

    @kotlin.jvm.JvmField
    val ALL: List<Look> = listOf(CLEAN_DARK, PAPER, BIG_PROMPTER, OBSIDIAN)

    /** A look by id; Clean dark when the id is unknown (a document saved with a look this build lacks still opens). */
    @kotlin.jvm.JvmStatic
    fun byId(id: String?): Look = ALL.firstOrNull { it.id == id } ?: CLEAN_DARK
}
