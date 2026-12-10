import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.FolderRoles;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.PaletteFile;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** P036 / PACK-b: palettes from the person's folder and from installed Joy packs. */
public class PaletteFileTests {
    static int pass, fail;

    public static void main(String[] a) throws Exception {
        parsing();
        roundTrip();
        loading();
        System.out.println("PaletteFileTests: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }

    static void parsing() {
        PaletteFile p = PaletteFile.parse("{\"name\":\"Sunset\",\"colours\":[\"#FF7A00\",\"80c2185b\",\"nope\",\"#12345\"]}",
                "Supplies/Palettes/x.palette.json", null);
        check(p != null, "a palette reads");
        eq("Sunset", p.name);
        eq(2, p.colours.length);                       // the two broken colours are skipped
        eq(0xFFFF7A00, p.colours[0]);                  // #RRGGBB is opaque
        eq(0x80C2185B, p.colours[1]);                  // #AARRGGBB keeps its alpha, '#' optional, any case
        PaletteFile short3 = PaletteFile.parse("{\"colours\":[\"#f80\",{\"hex\":\"#00FF00\"},{\"no\":1}]}", "s.palette.json", null);
        eq(2, short3.colours.length);                  // #RGB and {"hex": ...} read, as JoyBrush's wheel rows read them
        eq(0xFFFF8800, short3.colours[0]);
        eq(0xFF00FF00, short3.colours[1]);
        PaletteFile us = PaletteFile.parse("{\"colors\":[\"#000000\"]}", "Supplies/Palettes/Ink set.palette.json", "P");
        eq("Ink set", us.name);                        // no name: the file's own; "colors" reads too
        eq("P", us.pack);
        check(PaletteFile.parse("{\"colours\":[\"nope\"]}", "a.palette.json", null) == null, "no readable colour = none");
        check(PaletteFile.parse("not json", "a.palette.json", null) == null, "broken text = none");
        check(PaletteFile.parse("[1,2]", "a.palette.json", null) == null, "not an object = none");
        StringBuilder many = new StringBuilder("{\"colours\":[");
        for (int i = 0; i < 100; i++) many.append(i == 0 ? "" : ",").append("\"#010203\"");
        eq(PaletteFile.MAX_COLOURS, PaletteFile.parse(many + "]}", "m.palette.json", null).colours.length);
    }

    static void roundTrip() {
        String text = PaletteFile.write("Mine", new int[]{0xFF112233, 0x40ABCDEF});
        check(text.contains("\"#112233\"") && text.contains("\"#40ABCDEF\""), "written readable: " + text);
        PaletteFile back = PaletteFile.parse(text, "Supplies/Palettes/Mine.palette.json", null);
        eq("Mine", back.name);
        eq(0xFF112233, back.colours[0]);
        eq(0x40ABCDEF, back.colours[1]);
    }

    static void loading() throws IOException {
        File dir = Files.createTempDirectory("palettes").toFile();
        dir.deleteOnExit();
        FileJoyFs fs = new FileJoyFs(dir);
        FolderRoles roles = new FolderRoles();
        eq(0, PaletteFile.load(fs, roles).size());     // nothing yet, and reading made no folder
        check(fs.stat("Supplies/Palettes") == null, "reading creates no folder");
        write(fs, "Supplies/Palettes/b.palette.json", "{\"name\":\"Bee\",\"colours\":[\"#FFFF00\"]}");
        write(fs, "Supplies/Palettes/A.palette.json", "{\"colours\":[\"#FF0000\"]}");
        write(fs, "Supplies/Palettes/broken.palette.json", "{");
        write(fs, "Supplies/Palettes/Paper picks.json", "{\"colours\":[\"#FF0000\"]}");   // not a palette file
        write(fs, "Supplies/Packs/Warm pack/joypack.json", "{\"id\":\"w\",\"name\":\"Warm pack\",\"contents\":["
                + "{\"socket\":\"palette\",\"file\":\"palettes/Embers.palette.json\"},"
                + "{\"socket\":\"brush\",\"file\":\"x.brush.json\"}]}");
        write(fs, "Supplies/Packs/Warm pack/palettes/Embers.palette.json", "{\"colours\":[\"#FF4400\",\"#AA0000\"]}");
        write(fs, "Supplies/Packs/Warm pack/x.brush.json", "{}");
        List<PaletteFile> all = PaletteFile.load(fs, roles);
        eq(3, all.size());                             // two own (broken and non-palette left out), one from the pack
        eq("A", all.get(0).name);                      // own first, in name order ignoring case
        eq("Bee", all.get(1).name);
        check(all.get(0).pack == null, "own palette has no pack");
        eq("Embers", all.get(2).name);
        eq("Warm pack", all.get(2).pack);
        eq("Supplies/Packs/Warm pack/palettes/Embers.palette.json", all.get(2).rel);
        eq(2, all.get(2).colours.length);
    }

    static void write(JoyFs fs, String rel, String text) throws IOException {
        try (OutputStream out = fs.create(rel)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    static void eq(Object want, Object got) {
        if (want.equals(got)) pass++;
        else { fail++; System.out.println("FAIL: want " + want + ", got " + got); new Throwable().printStackTrace(System.out); }
    }

    static void check(boolean ok, String what) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL: " + what); }
    }
}
