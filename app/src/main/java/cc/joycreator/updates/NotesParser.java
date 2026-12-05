package cc.joycreator.updates;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The small Markdown subset the release notes are written in. Everything it does not know is plain
 * text; nothing is ever treated as HTML.
 */
public final class NotesParser {

    private static final Pattern PICTURE = Pattern.compile("^!\\[([^\\[\\]]*)\\]\\(([^\\[\\]]+)\\)$");

    private NotesParser() { }

    public static List<NotesBlock> parse(String markdown) {
        List<NotesBlock> blocks = new ArrayList<>();
        if (markdown == null) return blocks;
        StringBuilder paragraph = new StringBuilder();
        for (String raw : withoutComments(markdown).split("\r\n|\r|\n")) {
            String line = raw.replace("﻿", "").trim();
            NotesBlock own = null;
            boolean alone = true;
            Matcher picture = PICTURE.matcher(line);
            if (line.isEmpty()) {
                own = null;
            } else if (line.equals("---")) {
                own = NotesBlock.divider();
            } else if (line.startsWith("# ")) {
                own = words(NotesBlock.Kind.HEADING, 1, line.substring(2));
            } else if (line.startsWith("## ")) {
                own = words(NotesBlock.Kind.HEADING, 2, line.substring(3));
            } else if (line.startsWith("### ")) {
                own = words(NotesBlock.Kind.HEADING, 3, line.substring(4));
            } else if (line.startsWith("- ")) {
                own = words(NotesBlock.Kind.BULLET, 0, line.substring(2));
            } else if (picture.matches()) {
                String file = picture.group(2).trim();
                if (insideNotesFolder(file)) own = NotesBlock.picture(file, picture.group(1).trim());
            } else {
                alone = false;
            }
            if (alone) {
                endParagraph(blocks, paragraph);
                if (own != null) blocks.add(own);
            } else {
                if (paragraph.length() > 0) paragraph.append(' ');
                paragraph.append(line);
            }
        }
        endParagraph(blocks, paragraph);
        return blocks;
    }

    /** Drops {@code <!-- ... -->}, over any number of lines. One that is never closed hides the rest. */
    private static String withoutComments(String text) {
        StringBuilder out = new StringBuilder();
        int from = 0;
        int open;
        while ((open = text.indexOf("<!--", from)) >= 0) {
            out.append(text, from, open);
            int close = text.indexOf("-->", open + 4);
            if (close < 0) return out.toString();
            from = close + 3;
        }
        return out.append(text.substring(from)).toString();
    }

    private static NotesBlock words(NotesBlock.Kind kind, int level, String text) {
        return NotesBlock.words(kind, level, NotesInline.parse(text.trim()));
    }

    private static void endParagraph(List<NotesBlock> blocks, StringBuilder paragraph) {
        if (paragraph.length() == 0) return;
        blocks.add(words(NotesBlock.Kind.PARAGRAPH, 0, paragraph.toString()));
        paragraph.setLength(0);
    }

    /** A shipped file only: no addresses, no absolute paths, no climbing out. */
    private static boolean insideNotesFolder(String file) {
        return !file.isEmpty() && !file.startsWith("/") && !file.contains("..")
                && file.indexOf(':') < 0 && file.indexOf('\\') < 0;
    }
}
