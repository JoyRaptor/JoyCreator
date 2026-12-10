import com.fadcam.ui.faditor.ai.ChatKeep;

import org.json.JSONObject;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** P070: Joybot's chat kept with each project (ChatKeep). Run: tools/jvm-harness/run-chatkeep.sh */
public class ChatKeepTest {
    static int fails;

    static void ok(boolean c, String what, String why) {
        System.out.println((c ? "ok   " : "FAIL ") + what + (c || why == null ? "" : "  (" + why + ")"));
        if (!c) fails++;
    }

    static JSONObject turn(String role, String content) throws Exception {
        return new JSONObject().put("role", role).put("content", content);
    }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("chatkeep").toFile();
        File p1 = new File(root, "p1"), p2 = new File(root, "p2");
        p1.mkdirs();
        p2.mkdirs();

        List<String[]> shown = new ArrayList<>();
        shown.add(new String[] {"user", "make the sky pink"});
        shown.add(new String[] {"bot", "Done: the sky is pink.", "#FF4FD8"});
        shown.add(new String[] {"tool", "Set colour"});
        List<JSONObject> remembered = new ArrayList<>(Arrays.asList(
                turn("system", "You are Joybot (rebuilt every time)"), turn("user", "make the sky pink"), turn("assistant", "Done")));

        ok(ChatKeep.save(p1, shown, remembered), "a project's chat saves into its folder", null);
        ok(new File(p1, ChatKeep.FILE).isFile() && !new File(p1, ChatKeep.FILE + ".tmp").exists(), "one file beside the project, no half-written leftover", null);
        ChatKeep.Kept back = ChatKeep.load(p1);
        ok(back.shown.size() == 3 && "make the sky pink".equals(back.shown.get(0)[1]) && "#FF4FD8".equals(back.shown.get(1)[2])
                && back.shown.get(2).length == 2, "the shown chat comes back line for line, room colour included", back.shown.size() + "");
        ok(back.remembered.size() == 2 && "user".equals(back.remembered.get(0).getString("role")),
                "Joybot remembers the turns but not the old system prompt", back.remembered.size() + "");
        ok(ChatKeep.load(p2).isEmpty(), "another project's chat stays empty: chats never mix", null);
        ok(ChatKeep.load(new File(root, "gone")).isEmpty() && !ChatKeep.save(new File(root, "gone"), shown, remembered)
                && !new File(root, "gone").exists(), "a removed project neither loads nor gets its chat recreated", null);

        Files.write(new File(p2, ChatKeep.FILE).toPath(), "{not json".getBytes("UTF-8"));
        ok(ChatKeep.load(p2).isEmpty(), "a broken file gives an empty chat, never a crash", null);

        List<String[]> lots = new ArrayList<>();
        List<JSONObject> many = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            lots.add(new String[] {"user", "line " + i});
            many.add(turn(i % 2 == 0 ? "user" : "assistant", "turn " + i));
        }
        ChatKeep.save(p1, lots, many);
        ChatKeep.Kept big = ChatKeep.load(p1);
        ok(big.shown.size() == ChatKeep.MAX_SHOWN && "line 299".equals(big.shown.get(big.shown.size() - 1)[1]) && "line 100".equals(big.shown.get(0)[1]),
                "a long chat keeps its newest lines, as the chat shows them", big.shown.size() + "");
        ok(big.remembered.size() == ChatKeep.MAX_REMEMBERED && "turn 299".equals(big.remembered.get(big.remembered.size() - 1).getString("content")),
                "Joybot remembers the newest turns", big.remembered.size() + "");
        ChatKeep.save(p1, new ArrayList<>(), new ArrayList<>());
        ok(ChatKeep.load(p1).isEmpty(), "clearing the chat clears what is kept", null);

        // the chat uses it: loaded when a project's chat opens empty, kept when it pauses, turns after the fresh prompt
        String pane = new String(Files.readAllBytes(new File(System.getProperty("chatpane",
                "app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java")).toPath()), "UTF-8");
        int onPause = pane.indexOf("public void onPause()");
        ok(pane.contains("ChatKeep.load(") && pane.contains("messageLog.addAll(kept.shown)"), "opening a project's chat brings its kept chat back", null);
        ok(onPause >= 0 && pane.indexOf("keepChat();", onPause) > onPause && pane.indexOf("keepChat();", onPause) < pane.indexOf("}", onPause + 40),
                "leaving the chat keeps it", null);
        int sys = pane.indexOf("conversationHistory.add(systemMsg);");
        ok(sys >= 0 && pane.indexOf("conversationHistory.addAll(keptTurns)", sys) > sys, "the remembered turns follow the fresh system prompt", null);

        System.out.println(fails == 0 ? "ChatKeepTest: all passed" : "ChatKeepTest: " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
