import com.fadcam.streaming.RemoteFeed;

/** What Remote's page may show, and what is always kept on the phone (12-23). */
public class RemoteFeedTest {
    static int fail;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fail++;
    }

    public static void main(String[] a) {
        for (boolean on : new boolean[]{true, false}) {
            for (boolean watchOnly : new boolean[]{true, false}) {
                check("a screen recording is always written (Remote " + on + ", watch only " + watchOnly + ")",
                        RemoteFeed.writesFile(false, on, watchOnly));
            }
        }
        check("the camera, watched only, keeps no file", !RemoteFeed.writesFile(true, true, true));
        check("the camera, watched and kept, is written", RemoteFeed.writesFile(true, true, false));
        check("the camera with Remote off is written whatever was chosen before", RemoteFeed.writesFile(true, false, true));
        System.out.println(fail == 0 ? "RemoteFeedTest: passed" : "RemoteFeedTest: " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
