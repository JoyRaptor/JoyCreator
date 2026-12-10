import android.content.Context;

/**
 * JoybotFirsts must never break the code that reports a first (12-10: StudioLayerOrder.newProject threw in Studio's
 * lane harness, whose stub Context has no preferences). A first that cannot be remembered is simply dropped.
 */
public class JoybotFirstsTest {
    public static void main(String[] a) {
        int fails = 0, checks = 0;
        Context noPrefs = new Context();   // the harness stub: getSharedPreferences returns null
        for (String key : new String[]{com.fadcam.ui.lobby.JoybotFirsts.FIRST_PROJECT, com.fadcam.ui.lobby.JoybotFirsts.FIRST_EXPORT, "anything"}) {
            checks++;
            try {
                com.fadcam.ui.lobby.JoybotFirsts.reached(noPrefs, key);
            } catch (Throwable t) {
                fails++;
                System.out.println("FAIL reached(" + key + ") with no preferences threw " + t);
            }
        }
        System.out.println("JoybotFirstsTest: " + checks + " checks, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
