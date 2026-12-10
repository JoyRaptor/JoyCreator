package com.fadcam.ui.library;

import com.fadcam.joyfolder.FileKind;

import java.util.Locale;

/**
 * The second row under the Supplies chip: which shelf a supply or preset sits on. The shelves follow the
 * homes of the pack folder contract ({@code Supplies/Brushes}, {@code Papers}, {@code Palettes},
 * {@code Looks}, {@code Fonts}, and installed packs in {@code Supplies/Packs}), with the one big home,
 * Looks, split the way a person thinks of it: looks, colour grades, caption styles. Pure Java: tested on a
 * plain JVM. Labels live in resources ({@code LibraryFragment}); the glyph is a materialicons ligature,
 * the stand-in shown wherever a supply has no picture of its own.
 */
public enum SupplyGroup {
    BRUSHES("brush"),
    PAPERS("texture"),
    PALETTES("palette"),
    LOOKS("auto_awesome"),
    GRADES("tonality"),
    CAPTIONS("closed_caption"),
    FONTS("font_download"),
    PACKS("inventory"),
    OTHER("category");

    public final String glyph;

    SupplyGroup(String glyph) {
        this.glyph = glyph;
    }

    /** The shelf of a Library item, or null when it is not a supply at all. */
    public static SupplyGroup of(LibraryItem it) {
        if (it == null || it.kind != LibraryKind.SUPPLIES) return null;
        if (it.fileKind == FileKind.PLUGIN) return PACKS;
        String name = it.fileName != null ? it.fileName : it.folderPath != null ? it.folderPath : "";
        return of(it.fileKind, name);
    }

    /** The shelf of a supply file by its kind and name. */
    public static SupplyGroup of(FileKind kind, String fileName) {
        if (kind == null) return OTHER;
        String n = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        switch (kind) {
            case BRUSH:   return BRUSHES;
            case PAPER:   return PAPERS;
            case PALETTE: return PALETTES;
            case FONT:    return FONTS;
            case PLUGIN:  return PACKS;
            case LOOK:
                if (n.endsWith(".grade.json") || n.endsWith(".cube")) return GRADES;
                if (n.endsWith(".caption.json") || n.endsWith(".waveform.json")) return CAPTIONS;
                return LOOKS;   // VisLab looks and parts, TextLab looks
            default:      return OTHER;
        }
    }
}
