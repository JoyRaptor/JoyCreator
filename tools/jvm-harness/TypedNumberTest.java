import com.fadcam.ui.faditor.util.TypedNumber;

/** Number boxes read a comma, Arabic digits and a real minus the way they read "0.5" (ACC-1, language hunt). */
public class TypedNumberTest {
    static int ok, bad;

    static void eq(String what, Object want, Object got) {
        if (want == null ? got == null : want.equals(got)) ok++;
        else { bad++; System.out.println("FAIL " + what + ": wanted " + want + ", got " + got); }
    }

    static Object parse(String s) {
        try { return TypedNumber.parse(s); } catch (NumberFormatException e) { return null; }
    }

    /** No box is read by Java's own reader any more: it drops "1,5". */
    static void boxes() throws Exception {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("(parseFloat|parseDouble|Float\\.valueOf|Double\\.valueOf)\\([^;]*getText\\(\\)");
        StringBuilder found = new StringBuilder();
        try (java.util.stream.Stream<java.nio.file.Path> all = java.nio.file.Files.walk(java.nio.file.Paths.get("app/src/main/java"))) {
            for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) all.filter(x -> x.toString().endsWith(".java"))::iterator) {
                int n = 0;
                for (String l : new String(java.nio.file.Files.readAllBytes(f), "UTF-8").split("\n")) {
                    n++;
                    if (p.matcher(l).find() && !l.contains("TypedNumber")) found.append("\n  ").append(f.getFileName()).append(':').append(n);
                }
            }
        }
        eq("boxes read with TypedNumber", "", found.toString());
    }

    public static void main(String[] a) throws Exception {
        boxes();
        java.util.Locale.setDefault(java.util.Locale.GERMANY);
        eq("shown in German", "0,5", TypedNumber.shown("0.5"));
        java.util.Locale.setDefault(java.util.Locale.US);
        eq("shown in English", "0.5", TypedNumber.shown("0.5"));
        eq("0.5", 0.5f, TypedNumber.leading("0.5"));
        eq("0,5 (German: a fade of half a second)", 0.5f, TypedNumber.leading("0,5"));
        eq("0,5 s", 0.5f, TypedNumber.leading("0,5 s"));
        eq(",5", 0.5f, TypedNumber.leading(",5"));
        eq("-45°", -45f, TypedNumber.leading("-45\u00b0"));
        eq("a real minus", -45f, TypedNumber.leading("\u221245"));
        eq("150%", 150f, TypedNumber.leading("150%"));
        eq("1,50×", 1.5f, TypedNumber.leading("1,50\u00d7"));
        eq("Arabic digits and comma", 12.5f, TypedNumber.leading("\u0661\u0662\u066b\u0665"));
        eq("Persian digits", 47f, TypedNumber.leading("\u06f4\u06f7"));
        eq("an unseen direction mark before it", -3f, TypedNumber.leading("\u200e-3"));
        eq("German thousands", 1234.5f, TypedNumber.leading("1.234,5"));
        eq("English thousands", 1234.5f, TypedNumber.leading("1,234.5"));
        eq("French thousands space", 1f, TypedNumber.leading("1\u202f234"));
        eq("two dots, as before", 1.2f, TypedNumber.leading("1.2.3"));
        eq("no number", null, TypedNumber.leading("abc"));
        eq("only a comma", null, TypedNumber.leading(","));
        eq("nothing", null, TypedNumber.leading(null));
        eq("parse 1,5", 1.5, parse("1,5"));
        eq("parse with spaces", 1.5, parse(" 1.5 "));
        eq("parse 12", 12.0, parse("12"));
        eq("parse 12,", 12.0, parse("12,"));
        eq("parse -0,25", -0.25, parse("-0,25"));
        eq("parse Arabic", 90.0, parse("\u0669\u0660"));
        eq("parse words", null, parse("12 cm"));
        eq("parse empty", null, parse(""));
        eq("parse NaN", null, parse("NaN"));
        eq("parse two numbers", null, parse("1.2.3"));
        System.out.println("typed numbers: " + ok + " passed, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
