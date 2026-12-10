package com.fadcam.markdoc.android;

import com.fadcam.ui.faditor.Studio;

/**
 * DOC-1b: the colours a document is painted in. The default is the house look (greys fade, colour guides: links in the armed
 * cyan); slice E1 fills this from the five looks and from an Obsidian-style style sheet. {@link #page} 0 means no page fill (the
 * document floats over what is behind it, as on a JoyBrush board or over video with the background off).
 */
public final class DocColors {

    public int page = 0;
    public int ink = Studio.INK;
    public int heading = Studio.INK;
    public int dim = Studio.INK_DIM;
    public int link = Studio.ARMED_TEXT;
    public int codeInk = Studio.LABEL;
    public int codeBox = Studio.RAISED;
    public int quoteBar = Studio.LINE;
    public int rule = Studio.LINE;
    public int tableLine = Studio.LINE;
    public int tableHead = Studio.SUNK;
    public int boxOn = Studio.ARMED;

    /** The house look on a solid page. */
    public static DocColors house() {
        DocColors c = new DocColors();
        c.page = Studio.PANEL;
        return c;
    }
}
