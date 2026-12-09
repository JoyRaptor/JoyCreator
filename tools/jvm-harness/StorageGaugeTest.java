import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StorageGauge;

/** The Capture home's storage ring (W1-P091): its fraction, its percent and its palette colour at every threshold. */
public class StorageGaugeTest {
    static int fails = 0;
    static int count = 0;
    static void eq(String n, Object a, Object b) {
        count++;
        if (!a.equals(b)) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); }
        else System.out.println("ok   " + n);
    }
    public static void main(String[] x) {
        // plenty free: mint (the house GO)
        eq("full ring is GO", StorageGauge.colour(1f), Studio.GO);
        eq("half free is still GO", StorageGauge.colour(0.5f), Studio.GO);
        // less than half: careful amber
        eq("just under half is amber", StorageGauge.colour(0.4999f), Studio.CAREFUL);
        eq("a quarter free is amber", StorageGauge.colour(0.25f), Studio.CAREFUL);
        eq("15 percent free is still amber", StorageGauge.colour(0.15f), Studio.CAREFUL);
        // nearly full: danger red
        eq("just under 15 percent is red", StorageGauge.colour(0.1499f), Studio.DANGER);
        eq("5 percent free is red", StorageGauge.colour(0.05f), Studio.DANGER);
        eq("nothing free is red", StorageGauge.colour(0f), Studio.DANGER);
        // nonsense in, sensible out
        eq("above 1 is clamped to GO", StorageGauge.colour(7f), Studio.GO);
        eq("below 0 is red", StorageGauge.colour(-3f), Studio.DANGER);
        eq("NaN counts as empty", StorageGauge.colour(Float.NaN), Studio.DANGER);
        eq("tiers", StorageGauge.tier(0.3f), StorageGauge.Tier.CAREFUL);
        // the colours are the palette's, and the three differ
        eq("three different colours", Studio.GO != Studio.CAREFUL && Studio.CAREFUL != Studio.DANGER && Studio.GO != Studio.DANGER, true);
        // fractions from byte counts
        eq("a quarter", StorageGauge.fractionFree(25, 100), 0.25f);
        eq("unknown total is 0", StorageGauge.fractionFree(5, 0), 0f);
        eq("negative free is 0", StorageGauge.fractionFree(-5, 100), 0f);
        eq("more free than total is 1", StorageGauge.fractionFree(500, 100), 1f);
        eq("big numbers do not overflow", StorageGauge.fractionFree(60_000_000_000L, 120_000_000_000L), 0.5f);
        // the number in the middle and in the spoken label
        eq("percent rounds", StorageGauge.percent(0.456f), 46);
        eq("percent of nothing", StorageGauge.percent(0f), 0);
        eq("percent of everything", StorageGauge.percent(1f), 100);
        eq("percent clamps", StorageGauge.percent(2f), 100);
        System.out.println(count + " checks, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
