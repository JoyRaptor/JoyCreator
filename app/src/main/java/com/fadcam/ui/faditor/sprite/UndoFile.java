package com.fadcam.ui.faditor.sprite;

import com.fadcam.joyfolder.SpaceErrors;
import com.fadcam.joyfolder.WholeFile;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.UnaryOperator;

/** {@link UndoStore}'s text on the phone: written whole or not at all, and on a phone with little room left the newest steps at least. */
public final class UndoFile {
    /** What is tried in turn when there is no room for more. */
    private static final int[] SIZES = {UndoStore.MAX_CHARS, UndoStore.MAX_CHARS / 10, UndoStore.MAX_CHARS / 100};

    private UndoFile() { }

    /** Keep these steps (newest first), ending at the sheet {@code head}. No steps: no file. */
    public static void write(File f, String head, List<String> undo, List<String> redo) throws IOException {
        write(f, head, undo, redo, java.io.FileOutputStream::new);
    }

    static void write(File f, String head, List<String> undo, List<String> redo, WholeFile.Opener opener) throws IOException {
        if (undo.isEmpty() && redo.isEmpty()) {
            f.delete();
            return;
        }
        String last = null;
        IOException full = null;
        for (int size : SIZES) {
            String text = UndoStore.encode(head, undo, redo, size);
            if (text.equals(last)) continue;               // (no smaller than what did not fit)
            last = text;
            try {
                WholeFile.write(f, text.getBytes(StandardCharsets.UTF_8), opener);
                return;
            } catch (IOException e) {
                if (!SpaceErrors.isOutOfSpace(e)) throw e;
                full = e;
            }
        }
        throw full;
    }

    /** The steps kept for the sheet {@code head}, or null: none, damaged, or for a sheet that has changed since. */
    public static UndoStore.Loaded read(File f, String head, UnaryOperator<String> same) throws IOException {
        if (!f.isFile() || f.length() > 3L * UndoStore.MAX_CHARS) return null;
        byte[] raw = new byte[(int) f.length()];
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            in.readFully(raw);
        }
        return UndoStore.decode(new String(raw, StandardCharsets.UTF_8), head, same);
    }

    /**
     * A sheet's text as this version of the app writes it, without its name: history kept by an older version, or before the
     * sheet was renamed somewhere else, is still this sheet's (an Undo never changes the name).
     */
    public static String sameSheet(String sheetJson) {
        com.google.gson.JsonObject o = SpriteSheet.fromJson(com.google.gson.JsonParser.parseString(sheetJson).getAsJsonObject()).toJson();
        o.remove("name");
        return o.toString();
    }
}
