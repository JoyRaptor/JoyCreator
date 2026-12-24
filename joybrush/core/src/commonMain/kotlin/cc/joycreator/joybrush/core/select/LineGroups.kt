package cc.joycreator.joybrush.core.select

/**
 * Groups inside groups (12-24). A line keeps ONE group id (`StrokeRecord.groupId`); grouping lines that already are in
 * groups writes the new group in front of theirs, outermost first: "new/theirs". Select works on the outermost group;
 * Ungroup takes only that one off, so the groups inside it are there again. An id with no "/" is one plain group, as
 * every drawing before this has; an older app reads a nested id as one group of its own and still opens the drawing.
 */
object LineGroups {
    private const val INSIDE = '/'

    /** The group [groupId] moves and is picked with; null = in no group. */
    fun outer(groupId: String?): String? = groupId?.substringBefore(INSIDE)

    /** [groupId] put inside the new group [outer]. */
    fun wrap(outer: String, groupId: String?): String = if (groupId == null) outer else outer + INSIDE + groupId

    /** [groupId] with its outermost group taken off: the group inside it, or null when there is none. */
    fun unwrap(groupId: String?): String? = groupId?.substringAfter(INSIDE, "")?.takeIf { it.isNotBlank() }

    /** The group ids a COPY of lines in [groupIds] takes: new names at every depth, so a copy never shares a group with its original. */
    fun forCopies(groupIds: Collection<String>, newId: () -> String): Map<String, String> {
        val names = HashMap<String, String>()
        return groupIds.distinct().associateWith { id ->
            id.split(INSIDE).joinToString(INSIDE.toString()) { part -> names.getOrPut(part, newId) }
        }
    }
}
