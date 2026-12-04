import com.fadcam.ui.library.LibraryFontSample;

/** A font tile shows a real sample line the font can draw, never boxes (audit Table 1 row 3). Plain Java. */
public class LibraryFontSampleTest {
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fails++; }
    public static void main(String[] a) {
        String full = LibraryFontSample.line(cp -> true);
        check("a full font gets a long sample, more than 'Aa'", full != null && full.length() > 6 && full.contains("123"));
        String caps = LibraryFontSample.line(cp -> (cp >= 'A' && cp <= 'Z') || cp == ' ');
        check("a capitals-only font gets a capitals sample", caps != null && caps.equals(caps.toUpperCase()) && caps.length() > 2);
        String letters = LibraryFontSample.line(cp -> cp == 'A' || cp == 'a');
        check("a font with only A and a gets 'Aa'", "Aa".equals(letters));
        check("a font with no Latin letters gets no sample", LibraryFontSample.line(cp -> false) == null);
        check("tile text puts the name first, then the sample", "Pacifico\nAa".equals(LibraryFontSample.tileText("Pacifico", "Aa"))
                && "Pacifico".equals(LibraryFontSample.tileText("Pacifico", null)));
        System.exit(fails == 0 ? 0 : 1);
    }
}
