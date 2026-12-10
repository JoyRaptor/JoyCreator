import com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords;

/** P074: Joybot's language choice and the line it puts in the AI's instructions. Run: bash tools/jvm-harness/run-language.sh */
public class JoybotLanguageTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        // Automatic follows the phone, by its base language; one Joybot doesn't offer falls back to English.
        check("es".equals(JoybotLanguageWords.resolve("auto", "es-MX")), "auto + es-MX = es");
        check("pt".equals(JoybotLanguageWords.resolve("auto", "pt-BR")), "auto + pt-BR = pt");
        check("zh".equals(JoybotLanguageWords.resolve("auto", "zh-Hant-TW")), "auto + zh-Hant-TW = zh");
        check("en".equals(JoybotLanguageWords.resolve("auto", "xx-YY")), "auto + unknown = en");
        check("en".equals(JoybotLanguageWords.resolve(null, null)), "nothing stored, no phone = en");
        // A chosen language wins over the phone's; a stored tag that is no longer offered means Automatic.
        check("ja".equals(JoybotLanguageWords.resolve("ja", "de-DE")), "chosen ja beats phone de");
        check("de".equals(JoybotLanguageWords.resolve("klingon", "de-DE")), "unknown stored = auto");

        // English adds nothing to the prompt; another language names itself both ways and keeps tools in English.
        check(JoybotLanguageWords.promptLine("en").isEmpty(), "English adds no line");
        check(JoybotLanguageWords.promptLine("nonsense").isEmpty(), "unknown tag adds no line");
        String es = JoybotLanguageWords.promptLine("es");
        check(es.contains("Spanish") && es.contains("Español"), "Spanish line names it both ways");
        check(es.contains("tool names") && es.contains("JSON"), "tools and JSON stay English");

        // The chooser: Automatic first, English next, every tag has its own name, no repeats.
        String[] c = JoybotLanguageWords.choices();
        check("auto".equals(c[0]) && "en".equals(c[1]), "Automatic then English");
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 1; i < c.length; i++) {
            check(JoybotLanguageWords.ownName(c[i]) != null, "own name for " + c[i]);
            check(seen.add(c[i]), "no repeat " + c[i]);
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
