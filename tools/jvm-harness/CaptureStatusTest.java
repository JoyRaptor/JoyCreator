import com.fadcam.ui.faditor.ai.joybot.CaptureRules;
import com.fadcam.ui.faditor.ai.joybot.CaptureRules.StatusReply;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * BOT4-a: "is Capture running / is it recording" is answered on the phone from the recorders' real state,
 * with no model call. The model alone answered "On it..." (Note 9, entry 338).
 */
public class CaptureStatusTest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] a) throws Exception {
        String[] asks = { "Is Capture running?", "is it recording", "Is it recording right now?", "am I recording?",
                "are we recording", "Is the camera recording?", "is something recording", "is capture still recording",
                "recording status", "Capture status?", "so is it filming now" };
        for (String q : asks) check("asks: " + q, CaptureRules.asksRecordingStatus(q));
        String[] notAsks = { "start recording", "record a video", "stop recording", "is it ok to record in here",
                "how do I record my screen", "make the title red", "is the title red", "", "pause the recording" };
        for (String q : notAsks) check("not a status question: " + q, !CaptureRules.asksRecordingStatus(q));
        check("null text", !CaptureRules.asksRecordingStatus(null));

        check("idle -> Not recording", CaptureRules.statusReply(false, false, "NONE") == StatusReply.NOT_RECORDING);
        check("idle, no screen state", CaptureRules.statusReply(false, false, null) == StatusReply.NOT_RECORDING);
        check("camera on -> Recording now", CaptureRules.statusReply(true, false, "NONE") == StatusReply.RECORDING);
        check("camera paused", CaptureRules.statusReply(true, true, "NONE") == StatusReply.PAUSED);
        check("screen on", CaptureRules.statusReply(false, false, "IN_PROGRESS") == StatusReply.SCREEN_RECORDING);
        check("screen paused", CaptureRules.statusReply(false, false, "PAUSED") == StatusReply.SCREEN_PAUSED);

        // Answered locally: the chat's send path calls the rule before it hands anything to the model.
        String chat = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java")), "UTF-8");
        int rule = chat.indexOf("CaptureRules.asksRecordingStatus(text)");
        int model = chat.indexOf("handleAiQuery(text)");
        check("ChatPane asks the rule", rule > 0);
        check("rule runs before the model is called", rule > 0 && model > rule);
        int ret = chat.indexOf("return;", rule);
        check("rule answers and returns (no fall-through to the model)", ret > rule && ret < rule + 250);
        String words = new String(Files.readAllBytes(Paths.get("app/src/main/res/values/strings_joybot_capture_status.xml")), "UTF-8");
        check("same words as the action: Not recording.", words.contains(">Not recording.<"));
        check("same words as the action: Recording now.", words.contains(">Recording now.<"));

        System.out.println("CaptureStatusTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
