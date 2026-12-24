package com.fadcam.markdoc;

import java.util.ArrayList;
import java.util.List;

/** DOC-1a: one block of a document. Which fields matter depends on {@link #kind}. Pure Java. */
public final class Block {

    public enum Kind { HEADING, PARAGRAPH, BULLET_ITEM, ORDERED_ITEM, CODE, QUOTE, RULE, TABLE, PICTURE }

    /** Table column alignment. */
    public enum Align { LEFT, CENTER, RIGHT }

    public final Kind kind;
    /** Heading level 1-6; list nesting depth from 0; quote depth from 1. */
    public int level;
    /** Inline content (heading, paragraph, list item, quote). */
    public List<Span> spans = new ArrayList<>();
    /** A list item's number (ordered) as typed. */
    public int number;
    /** A task item: null for an ordinary item, else whether its box is ticked. */
    public Boolean checked;
    /** Code: the fence's language word (may be empty) and the literal lines. */
    public String lang = "";
    public List<String> lines = new ArrayList<>();
    /** Table: the header row, the body rows (each a list of cells, each cell's spans) and column alignment. */
    public List<List<Span>> header = new ArrayList<>();
    public List<List<List<Span>>> rows = new ArrayList<>();
    public List<Align> align = new ArrayList<>();

    /** A picture on a line of its own: its source as written, and the width asked for ({@code |300}), 0 for none. */
    public String src = "";
    public int askedWidth;
    /** Inside an Obsidian callout: its type in lower case ("note", "warning"), null outside one. */
    public String callout;
    /** Blocks of one callout share a box number (above 0); {@link #calloutTitle} marks its title line. */
    public int box;
    public boolean calloutTitle;
    /** A title, list, table, code, picture or callout inside a quote: how deep (a quote's own words carry it in {@link #level}). */
    public int within;
    /** A callout's block: how many quotes its whole box stands in. */
    public int outside;

    public Block(Kind kind) {
        this.kind = kind;
    }

    /** Plain text, for titles, outlines and the text-only preview. */
    public String text() {
        if (kind == Kind.CODE) return String.join("\n", lines);
        if (kind == Kind.TABLE) {
            StringBuilder b = new StringBuilder();
            for (List<Span> c : header) b.append(Inline.text(c)).append(' ');
            return b.toString().trim();
        }
        return Inline.text(spans);
    }
}
