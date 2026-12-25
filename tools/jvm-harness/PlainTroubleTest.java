import com.fadcam.R;
import com.fadcam.ui.faditor.transcript.SpeechTrouble;
import com.fadcam.utils.AppProcess;

/** Play build walk, 12-25: what a person reads when the speech model cannot come; and which process does the app's chores. */
public class PlainTroubleTest {
    static int fails;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        int off = R.string.transcript_model_no_internet;
        check(SpeechTrouble.words(new java.net.UnknownHostException("Unable to resolve host \"x\": No address associated with hostname")) == off, "no internet at all");
        check(SpeechTrouble.words(new java.net.ConnectException("Failed to connect")) == off, "no way to the site");
        check(SpeechTrouble.words(new java.net.SocketTimeoutException("timeout")) == off, "the line went dead on the way");
        check(SpeechTrouble.words(new RuntimeException(new java.net.SocketException("Software caused connection abort"))) == off, "wrapped by another fault");
        check(SpeechTrouble.words(new java.io.IOException("write failed: ENOSPC (No space left on device)")) == R.string.transcript_no_room, "the phone is full");
        check(SpeechTrouble.words(new IllegalStateException("bad audio")) == 0, "anything else keeps its own words");
        check(SpeechTrouble.words(new RuntimeException()) == 0, "a fault without words");

        check(AppProcess.isMain("cc.joycreator.app", "cc.joycreator.app"), "the app itself");
        check(!AppProcess.isMain("cc.joycreator.app:export", "cc.joycreator.app"), "an export's process is not the app");
        check(AppProcess.isMain((String) null, "cc.joycreator.app") && AppProcess.isMain("", "cc.joycreator.app"), "not told: the chores still run");
        System.out.println(fails == 0 ? "PlainTroubleTest: all passed" : "PlainTroubleTest: " + fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
