import com.fadcam.ui.faditor.ai.joybot.AiApps;
import java.util.*;

/** AiApps (FUTURE_PLANS B-2 launch buttons, B-4 "notices rather than interviews"): the pure rules, off device. */
public final class AiAppsTest {
    private static int pass, fail;
    private static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "  [" + detail + "]"); }
    }

    public static void main(String[] a) {
        List<String> ids = new ArrayList<>();
        for (AiApps.App x : AiApps.CATALOG) ids.add(x.id);
        check("catalog has the five named services", ids.equals(Arrays.asList("chatgpt", "gemini", "claude", "openart", "copilot")), ids.toString());
        for (AiApps.App x : AiApps.CATALOG) {
            check(x.name + " has a package and an https address", !x.pkg.isEmpty() && x.url.startsWith("https://"), x.pkg + " " + x.url);
        }
        // Shown buttons: nothing kept yet shows nothing (no clutter), kept ones in the order kept.
        check("nothing kept, nothing shown", AiApps.kept("").isEmpty(), "");
        String s = AiApps.keep(AiApps.keep("", "gemini"), "chatgpt");
        check("kept ids keep their order", AiApps.kept(s).size() == 2 && AiApps.kept(s).get(0).id.equals("gemini"), s);
        check("keeping twice does not double it", AiApps.kept(AiApps.keep(s, "gemini")).size() == 2, "");
        check("unkeep removes it", AiApps.kept(AiApps.unkeep(s, "gemini")).size() == 1, "");
        // Add your own.
        String own = AiApps.keepOwn(s, "My Tool", "mytool.example.com/chat");
        List<AiApps.App> k = AiApps.kept(own);
        check("own button added, address given https", k.size() == 3 && k.get(2).name.equals("My Tool")
                && k.get(2).url.equals("https://mytool.example.com/chat") && k.get(2).pkg.isEmpty(), own);
        check("own button survives a round trip", AiApps.kept(own).get(2).url.equals("https://mytool.example.com/chat"), "");
        check("a name with separators can't corrupt the list", AiApps.kept(AiApps.keepOwn("", "a|b;c", "x.com")).size() == 1, "");
        check("own button with no address is refused", AiApps.keepOwn(s, "Nope", "  ").equals(s), "");
        check("own button with a javascript: address is refused", AiApps.keepOwn(s, "Bad", "javascript:alert(1)").equals(s), "");
        check("own button with another scheme is refused", AiApps.keepOwn(s, "Bad", "intent://x#Intent;end").equals(s), "");
        check("unkeep own works", AiApps.kept(AiApps.unkeep(own, AiApps.kept(own).get(2).id)).size() == 2, "");
        // Notices.
        check("sharing from ChatGPT offers its button", AiApps.noticed("com.openai.chatgpt", "", "") != null
                && AiApps.noticed("com.openai.chatgpt", "", "").id.equals("chatgpt"), "");
        check("not offered again once kept", AiApps.noticed("com.openai.chatgpt", AiApps.keep("", "chatgpt"), "") == null, "");
        check("not offered again once declined", AiApps.noticed("com.openai.chatgpt", "", AiApps.decline("", "chatgpt")) == null, "");
        check("an app that isn't an AI service is not offered", AiApps.noticed("com.android.gallery3d", "", "") == null, "");
        check("our own package or null is not offered", AiApps.noticed(null, "", "") == null && AiApps.noticed("", "", "") == null, "");
        // Prompt packing.
        String p = AiApps.pack("a sunset over hills", 1080, 1920);
        check("pack keeps the words", p.startsWith("a sunset over hills"), p);
        check("pack states size and ratio", p.contains("1080x1920") && p.contains("9:16"), p);
        check("pack says no watermark", p.toLowerCase().contains("no watermark"), p);
        check("pack of 1920x1080 is 16:9", AiApps.pack("x", 1920, 1080).contains("16:9"), "");
        check("pack of an odd size says the plain ratio", AiApps.pack("x", 1000, 1000).contains("1:1"), "");
        check("pack with no size keeps words and no watermark", !AiApps.pack("x", 0, 0).contains("0x0") && AiApps.pack("x", 0, 0).toLowerCase().contains("no watermark"), "");
        check("empty words pack to a short brief, not blank", !AiApps.pack("  ", 1080, 1920).trim().isEmpty(), "");
        // P067: every catalog service can be added by hand; find by name for Joybot's open_ai_app.
        check("nothing kept: all five can be added", AiApps.notKept("").size() == 5, "");
        List<AiApps.App> rest = AiApps.notKept(s);
        check("kept ones are not offered again", rest.size() == 3 && rest.get(0).id.equals("claude"), rest.size() + "");
        check("own buttons don't hide catalog ones", AiApps.notKept(AiApps.keepOwn("", "Mine", "mine.ai")).size() == 5, "");
        check("find by name, any case and spaces", AiApps.find(" chat GPT ", "") != null && AiApps.find("chat GPT", "").id.equals("chatgpt"), "");
        check("find by id", AiApps.find("copilot", "") != null && AiApps.find("copilot", "").name.equals("Copilot"), "");
        check("find an own button by its name", AiApps.find("my tool", own) != null && AiApps.find("my tool", own).pkg.isEmpty(), "");
        check("find nothing for an unknown name", AiApps.find("midjourney", own) == null && AiApps.find("", own) == null, "");
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
