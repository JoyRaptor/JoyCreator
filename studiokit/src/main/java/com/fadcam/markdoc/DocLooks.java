package com.fadcam.markdoc;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * DOC-1 E1: the document looks that ship. Owner's ruling 12-10: all five ship, Clean dark the default. A user's own
 * Obsidian theme file in Supplies/Looks goes through {@link DocCss}. Each call hands out a fresh copy, so a host may
 * change one without changing everyone's. Pure Java.
 */
public final class DocLooks {

    private DocLooks() {}

    public static final String CLEAN_DARK = "clean-dark", PAPER = "paper", BIG_PROMPTER = "big-prompter",
            OBSIDIAN = "obsidian", TYPEWRITER = "typewriter";

    /** The ids in shelf order, Clean dark first. */
    public static final List<String> IDS = Collections.unmodifiableList(Arrays.asList(CLEAN_DARK, PAPER, BIG_PROMPTER, OBSIDIAN, TYPEWRITER));

    /** All five, Clean dark first. */
    public static List<DocLook> all() {
        DocLook[] out = new DocLook[IDS.size()];
        for (int i = 0; i < out.length; i++) out[i] = byId(IDS.get(i));
        return Arrays.asList(out);
    }

    /** The default look. */
    public static DocLook cleanDark() {
        return new DocLook(CLEAN_DARK, "Clean dark");
    }

    /** A look by id; Clean dark when the id is unknown (a document saved with a look this build lacks still opens). */
    public static DocLook byId(String id) {
        if (id == null) return cleanDark();
        switch (id) {
            case PAPER: {
                DocLook l = new DocLook(PAPER, "Paper");
                colours(l, 0xFFF6F1E7, 0xFF2B2722, 0xFF1A1714, 0xFF8A4B14, 0xFF7D756B, 0xFF2B2722, 0xFFEAE2D3, 0xFFB98A55,
                        0xFF4D463E, 0xFFD8CDBB, 0xFFD8CDBB, 0xFFEDE5D6, 0xFF7D756B, 0xFF8A4B14);
                l.bodyFace = l.headingFace = TextMeasurer.Face.SERIF;
                l.lineSpacing = 1.45f;
                return l;
            }
            case BIG_PROMPTER: {                                                          // read off a phone while talking to the lens
                DocLook l = new DocLook(BIG_PROMPTER, "Big prompter");
                colours(l, 0xFF000000, 0xFFFFFFFF, 0xFFFFE27A, 0xFF8FE3FF, 0xFFB0B0B0, 0xFFFFFFFF, 0xFF1A1A1A, 0xFFFFE27A,
                        0xFFE0E0E0, 0xFF444444, 0xFF444444, 0xFF141414, 0xFF9A9AA2, 0xFF8FE3FF);
                l.bodyScale = 26f / 16f;
                l.headingScale = new float[]{1.4f, 1.25f, 1.12f, 1.05f, 1f, 1f};
                l.lineSpacing = 1.55f;
                l.blockGap = 1.0f;
                l.marginScale = 28f / 20f;
                return l;
            }
            case OBSIDIAN: {                                                              // close to Obsidian's own dark reading view
                DocLook l = new DocLook(OBSIDIAN, "Obsidian-like");
                colours(l, 0xFF1E1E1E, 0xFFDADADA, 0xFFDADADA, 0xFFA88BFA, 0xFF999999, 0xFFDADADA, 0xFF262626, 0xFFA88BFA,
                        0xFFB3B3B3, 0xFF363636, 0xFF363636, 0xFF242424, 0xFF999999, 0xFFA88BFA);
                l.headingScale = new float[]{1.8f, 1.6f, 1.4f, 1.2f, 1.1f, 1.0f};
                l.lineSpacing = 1.3f;
                return l;
            }
            case TYPEWRITER: {                                                            // typed page: mono on warm off-white
                DocLook l = new DocLook(TYPEWRITER, "Typewriter");
                colours(l, 0xFFF3EEE3, 0xFF222222, 0xFF111111, 0xFF8C2F1B, 0xFF6E6A62, 0xFF222222, 0xFFE6DFD0, 0xFF8C2F1B,
                        0xFF3E3A34, 0xFFCFC6B4, 0xFFCFC6B4, 0xFFE9E2D4, 0xFF6E6A62, 0xFF8C2F1B);
                l.bodyFace = l.headingFace = TextMeasurer.Face.MONO;
                l.headingScale = new float[]{1.5f, 1.3f, 1.15f, 1.05f, 1f, 1f};
                l.lineSpacing = 1.5f;
                return l;
            }
            default:
                return cleanDark();
        }
    }

    private static void colours(DocLook l, int background, int text, int heading, int link, int muted, int codeText, int codeBg,
                                int quoteBar, int quoteText, int rule, int tableLine, int tableHeaderBg, int checkbox, int checkboxOn) {
        l.background = background; l.text = text; l.heading = heading; l.link = link; l.muted = muted;
        l.codeText = codeText; l.codeBg = codeBg; l.quoteBar = quoteBar; l.quoteText = quoteText;
        l.rule = rule; l.tableLine = tableLine; l.tableHeaderBg = tableHeaderBg; l.checkbox = checkbox; l.checkboxOn = checkboxOn;
    }
}
