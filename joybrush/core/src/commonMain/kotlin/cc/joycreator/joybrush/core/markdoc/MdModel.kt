package cc.joycreator.joybrush.core.markdoc

/**
 * DOC-1: one Markdown document, read the same way by every host (Capture prompter, JoyBrush document board, Studio
 * object). The file's text is the source of truth; this tree is a reading of it and never writes back.
 */
class MdDoc(val blocks: List<MdBlock>) {
    /** The first heading's words, or null (a host then shows the file name). */
    val title: String? get() = blocks.firstNotNullOfOrNull { (it as? MdBlock.Heading)?.let { h -> plain(h.inlines).trim().ifEmpty { null } } }

    /** The words only, one line per block (ticker, text-only preview, search). */
    fun plainText(): String = buildString { blocks.forEach { appendBlock(this, it) } }.trimEnd()

    private fun appendBlock(sb: StringBuilder, b: MdBlock) {
        when (b) {
            is MdBlock.Heading -> sb.append(plain(b.inlines)).append('\n')
            is MdBlock.Paragraph -> sb.append(plain(b.inlines)).append('\n')
            is MdBlock.Quote -> b.blocks.forEach { appendBlock(sb, it) }
            is MdBlock.ListBlock -> b.items.forEach { item -> item.blocks.forEach { appendBlock(sb, it) } }
            is MdBlock.Code -> sb.append(b.text).append('\n')
            is MdBlock.Table -> (listOf(b.header) + b.rows).forEach { row -> sb.append(row.joinToString("  ") { plain(it) }).append('\n') }
            MdBlock.Rule -> {}
        }
    }

    companion object {
        fun plain(inlines: List<MdInline>): String = buildString { inlines.forEach { appendInline(this, it) } }

        private fun appendInline(sb: StringBuilder, i: MdInline) {
            when (i) {
                is MdInline.Text -> sb.append(i.text)
                is MdInline.Code -> sb.append(i.text)
                is MdInline.Styled -> i.children.forEach { appendInline(sb, it) }
                is MdInline.Link -> i.children.forEach { appendInline(sb, it) }
                is MdInline.Image -> sb.append(i.alt)
                MdInline.Break -> sb.append(' ')
            }
        }
    }
}

sealed class MdBlock {
    data class Heading(val level: Int, val inlines: List<MdInline>) : MdBlock()
    data class Paragraph(val inlines: List<MdInline>) : MdBlock()
    data class Quote(val blocks: List<MdBlock>) : MdBlock()
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<ListItem>) : MdBlock()
    /** [task] is null for a plain item, true for a `[ ]` / `[x]` task box ([checked] says which). */
    data class ListItem(val task: Boolean, val checked: Boolean, val blocks: List<MdBlock>)
    data class Code(val lang: String, val text: String) : MdBlock()
    data class Table(val aligns: List<Align>, val header: List<List<MdInline>>, val rows: List<List<List<MdInline>>>) : MdBlock()
    data object Rule : MdBlock()

    enum class Align { NONE, LEFT, CENTER, RIGHT }
}

sealed class MdInline {
    data class Text(val text: String) : MdInline()
    data class Code(val text: String) : MdInline()
    data class Styled(val style: Kind, val children: List<MdInline>) : MdInline()
    data class Link(val url: String, val children: List<MdInline>) : MdInline()
    /** Pictures are only drawn from the Joy folder (DOC-1 gap 9); the reading keeps the reference. */
    data class Image(val url: String, val alt: String) : MdInline()
    data object Break : MdInline()

    enum class Kind { STRONG, EMPH, STRIKE }
}
