import com.fadcam.ui.faditor.compositor.VideoChip;

/** The film on screen comes before the filmstrip when the video chip is full, and is asked for again until it fits. */
public class VideoChipTest {
    static int failed = 0, passed = 0;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL " + n); } }
    public static void main(String[] a) throws Exception {
        check("a refused decoder is a refusal", VideoChip.isRefusal(4001));
        check("a decoder taken back is one too", VideoChip.isRefusal(4006));
        check("a broken file is not", !VideoChip.isRefusal(3001));
        long quick = 0;
        for (int n = 1; n < VideoChip.tellAt(); n++) {
            check("try " + n + " waits no less than the one before", VideoChip.waitMs(n) >= (n > 1 ? VideoChip.waitMs(n - 1) : 1));
            quick += VideoChip.waitMs(n);
        }
        // Note 9, 12-23: the filmstrip held the chip for 7 s after the refusal; four tries in 0.7 s gave up.
        check("the quick tries outlast a filmstrip reading one film", quick > 8000);
        check("they are over before the filmstrip comes back (15 s)", quick < 15000);
        check("the tries never stop", VideoChip.waitMs(500) == VideoChip.waitMs(VideoChip.tellAt()));

        Object film = new Object(), other = new Object();
        check("nobody waits at first", !VideoChip.wanted());
        VideoChip.want(film); VideoChip.want(film); VideoChip.want(other);
        VideoChip.settled(film);
        check("one film settled, the other still waits", VideoChip.wanted());
        new Thread(() -> { try { Thread.sleep(200); } catch (InterruptedException e) { } VideoChip.settled(other); }).start();
        long t = System.nanoTime();
        VideoChip.awaitFree(5000);
        long took = (System.nanoTime() - t) / 1_000_000;
        check("the filmstrip goes on as soon as the film has its place (" + took + " ms)", took >= 100 && took < 2000);
        VideoChip.want(film);
        t = System.nanoTime();
        VideoChip.awaitFree(150);
        took = (System.nanoTime() - t) / 1_000_000;
        check("and does not wait for good (" + took + " ms)", took >= 100 && took < 2000);
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
