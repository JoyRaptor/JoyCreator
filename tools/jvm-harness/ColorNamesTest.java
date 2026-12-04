import com.fadcam.ui.ColorNames;

/** Hover names for colour swatches. Run: bash tools/jvm-harness/run-colornames.sh */
public class ColorNamesTest {
    static int pass, fail;
    static void is(String name, int argb, int want) {
        int got = ColorNames.family(argb);
        if (got == want) pass++; else { fail++; System.out.println("FAIL  " + name + ": got " + got + " want " + want); }
    }
    public static void main(String[] a) {
        is("red", 0xFFE53935, ColorNames.RED);
        is("pink (the annotation palette's magenta-pink)", 0xFFE91E63, ColorNames.PINK);
        is("orange", 0xFFF57C00, ColorNames.ORANGE);
        is("yellow", 0xFFF9A825, ColorNames.YELLOW);
        is("green", 0xFF388E3C, ColorNames.GREEN);
        is("teal", 0xFF00796B, ColorNames.TEAL);
        is("blue", 0xFF1976D2, ColorNames.BLUE);
        is("indigo reads as blue", 0xFF3F51B5, ColorNames.BLUE);
        is("purple", 0xFF9C27B0, ColorNames.PURPLE);
        is("brown", 0xFF5D4037, ColorNames.BROWN);
        is("grey", 0xFF616161, ColorNames.GREY);
        is("blue-grey stays grey", 0xFF455A64, ColorNames.GREY);
        is("black", 0xFF000000, ColorNames.BLACK);
        is("vivid dark red stays red", 0xFF8B0000, ColorNames.RED);
        is("white", 0xFFFFFFFF, ColorNames.WHITE);
        // Every colour in the recorder annotation palette gets a name that is not "none".
        int[] palette = {0xFFE91E63, 0xFF9C27B0, 0xFF673AB7, 0xFF3F51B5, 0xFF1976D2, 0xFF0288D1, 0xFF0097A7, 0xFF00796B,
                0xFF388E3C, 0xFF689F38, 0xFF9E9D24, 0xFFF9A825, 0xFFF57C00, 0xFFE64A19, 0xFFD84315, 0xFF5D4037,
                0xFF616161, 0xFF455A64, 0xFFAD1457, 0xFF6A1B9A, 0xFF4527A0, 0xFF283593, 0xFF1565C0, 0xFF01579B};
        boolean ok = true;
        for (int c : palette) { int f = ColorNames.family(c); ok &= f >= 0 && f < ColorNames.COUNT; }
        if (ok) pass++; else { fail++; System.out.println("FAIL  palette names out of range"); }
        System.out.println(pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }
}
