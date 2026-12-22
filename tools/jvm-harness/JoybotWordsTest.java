import com.fadcam.ui.faditor.ai.joybot.Greeting;
import com.fadcam.ui.faditor.ai.joybot.HelpBook;
import com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords;
import com.fadcam.ui.faditor.ai.joybot.JoybotWords;
import com.fadcam.ui.faditor.ai.joybot.LobbyGuide;
import com.fadcam.ui.faditor.ai.joybot.TipBook;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * P074 slice 2: Joybot's own words in other languages (assets/joybot/words/<tag>.json). Every file has every tip and
 * line, its "Connected to %s" keeps the name slot, its language is one Joybot offers, and English is exactly as before.
 * Run: bash tools/jvm-harness/run-language.sh
 */
public class JoybotWordsTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    static final String[] LINES = {JoybotWords.HI, JoybotWords.OFFLINE_VIDEO, JoybotWords.OFFLINE_OTHER,
            JoybotWords.OFFLINE_CONNECT, JoybotWords.CONNECTED_TO, JoybotWords.CONNECTED_COSTS,
            JoybotWords.CONNECTED_PAID, JoybotWords.LOBBY_HI, JoybotWords.LOBBY_OFFLINE, JoybotWords.OFFLINE_HOPE};

    /** The app's own languages (its values-* folders); each must have Joybot's words. */
    static final String[] APP_LANGUAGES = {"ar", "de", "el", "es", "et", "fr", "id", "it", "ps", "ru", "tr", "zh"};

    public static void main(String[] a) throws Exception {
        TipBook.Tip undo = null;
        for (TipBook.Tip t : TipBook.TIPS) if (t.id.equals("studio_undo")) undo = t;
        check(undo != null, "studio_undo tip exists");

        // English: the words in the code, unchanged by the language work.
        JoybotWords en = JoybotWords.english();
        String did = en.said(undo);
        check(did.equals(TipBook.said(undo)), "English tip as before");
        check(Greeting.offline(did, true, en).equals(Greeting.offline(did, true)), "English offline greeting as before");
        check(Greeting.connected(did, "Mine", "a/b", en).equals(Greeting.connected(did, "Mine", "a/b")), "English connected as before");
        check(Greeting.connected(did, "Mine", "a/b").contains("Connected to Mine (b)."), "connected names account and model");
        check(LobbyGuide.greeting(did, false, en).equals(LobbyGuide.greeting(did, false)), "English lobby as before");
        check(JoybotWords.parse("not json").isEnglish() && JoybotWords.parse(null).isEnglish(), "bad file = English");
        // A file missing a tip keeps that tip whole in English, never half and half.
        JoybotWords half = JoybotWords.parse("{\"did\":\"Wusstest du, dass\",\"tips\":{},\"lines\":{}}");
        check(half.said(undo).equals(TipBook.said(undo)), "missing tip stays English");

        File dir = new File("app/src/main/assets/joybot/words");
        for (String tag : APP_LANGUAGES) {
            File f = new File(dir, tag + ".json");
            check(f.isFile(), tag + ": file exists");
            if (!f.isFile()) continue;
            check(JoybotLanguageWords.ownName(tag) != null, tag + ": a language Joybot offers");
            JoybotWords w = JoybotWords.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            check(!w.isEnglish(), tag + ": reads");
            check(w.tipCount() == TipBook.TIPS.size(), tag + ": every tip (" + w.tipCount() + "/" + TipBook.TIPS.size() + ")");
            for (TipBook.Tip t : TipBook.TIPS) check(!w.said(t).equals(TipBook.said(t)), tag + ": tip " + t.id + " translated");
            for (String k : LINES) check(w.hasLine(k), tag + ": line " + k);
            String to = w.line(JoybotWords.CONNECTED_TO, "");
            check(to.indexOf("%s") >= 0 && to.indexOf("%s") == to.lastIndexOf("%s"), tag + ": one %s in connected_to");
            String g = Greeting.connected(w.said(undo), "Mine", "x/y:free", w);
            check(g.contains("Mine (y:free)") && !g.contains("%s"), tag + ": name lands in the greeting");
            check(!Greeting.offline(w.said(undo), true, w).contains("Right here on the phone"), tag + ": greeting translated");
            check(w.said(undo).contains("Undo"), tag + ": button name Undo kept in English");

            // Offline help (assets/joybot/help/<tag>.json): every topic answered and findable in the language's words.
            File hf = new File("app/src/main/assets/joybot/help/" + tag + ".json");
            check(hf.isFile(), tag + ": help file exists");
            if (!hf.isFile()) continue;
            JoybotWords h = JoybotWords.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8),
                    new String(Files.readAllBytes(hf.toPath()), StandardCharsets.UTF_8));
            // Translations trail the rooms (owner 12-17): a topic with no translation is answered in English (ChatPane shows
            // words.help(t)), listed here as untranslated, never a failure. A translated answer must differ and have words.
            java.util.List<String> english = new java.util.ArrayList<>();
            boolean helpOk = true;
            for (HelpBook.Topic t : HelpBook.TOPICS) {
                if (h.hasHelp(t.id)) helpOk &= !h.help(t).equals(t.answer);
                else { english.add(t.id); helpOk &= h.help(t).equals(t.answer); }
            }
            check(helpOk, tag + ": translated help answers differ from English; untranslated ones fall back to the English answer");
            check(h.helpCount() + english.size() == HelpBook.TOPICS.size() && h.helpKeyCount() >= h.helpCount(),
                    tag + ": every translated topic has words (" + h.helpKeyCount() + " words, " + h.helpCount() + " answers)");
            if (!english.isEmpty()) System.out.println("NOTE " + tag + ": untranslated, answered in English: " + english);
            // English questions still find their topic with a language loaded.
            // Each topic's own words, asked as a question, should mostly find that topic (some words are shared).
            int found = 0, asked = 0;
            org.json.JSONObject keys = new org.json.JSONObject(new String(Files.readAllBytes(hf.toPath()), StandardCharsets.UTF_8))
                    .optJSONObject("keys");
            for (HelpBook.Topic t : HelpBook.TOPICS) {
                if (!HelpBook.shown(t) || keys == null) continue;
                String first = keys.optString(t.id, "").split("\\|")[0].trim();
                if (first.length() < 2) continue;
                asked++;
                HelpBook.Topic got = HelpBook.find(first, h);
                if (got != null && got.id.equals(t.id)) found++;
            }
            System.out.println(tag + ": a topic's first word finds it " + found + "/" + asked);
            check(asked > 0 && found * 100 >= asked * 60, tag + ": first words find their topic at least 60% (" + found + "/" + asked + ")");
            HelpBook.Topic tr = HelpBook.find("how do I transcribe this?", h);
            check(tr != null && tr.id.equals("transcribe"), tag + ": English question still finds transcribe");
        }
        // A German question finds its topic by the German words, and is answered in German.
        File de = new File(dir, "de.json"), deh = new File("app/src/main/assets/joybot/help/de.json");
        if (de.isFile() && deh.isFile()) {
            JoybotWords g = JoybotWords.parse(new String(Files.readAllBytes(de.toPath()), StandardCharsets.UTF_8),
                    new String(Files.readAllBytes(deh.toPath()), StandardCharsets.UTF_8));
            HelpBook.Topic t = HelpBook.find("Wie kann ich mein Video transkribieren?", g);
            check(t != null && t.id.equals("transcribe"), "German question finds transcribe (" + (t == null ? "none" : t.id) + ")");
            // transcribe's steps changed on 12-22, so its old German went; an answer that is still true shows German is used.
            for (HelpBook.Topic s : HelpBook.TOPICS) {
                if ("split".equals(s.id)) check(!g.help(s).equals(s.answer), "German answer for split");
            }
        }
        // A broken help file costs only the help.
        JoybotWords broken = JoybotWords.parse("{\"did\":\"X\",\"tips\":{},\"lines\":{\"hi\":\"Hallo\"}}", "not json");
        check(!broken.isEnglish() && broken.helpCount() == 0 && broken.line(JoybotWords.HI, "Hi").equals("Hallo"), "broken help file keeps the rest");
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
