import com.fadcam.services.ZoomClamp;

/** A take's zoom must stay inside the open camera's range (Tab S8 ultra-wide, camera 2, 1.0-8.0; default 0.5). */
public class ZoomClampTest {
    static int fails = 0, checks = 0;
    static void check(boolean ok, String what) { checks++; if (!ok) { fails++; System.out.println("FAIL " + what); } }

    public static void main(String[] a) {
        check(ZoomClamp.clamp(0.5f, 1.0f, 8.0f) == 1.0f, "0.5 on a 1.0-8.0 ultra-wide camera becomes 1.0 (got " + ZoomClamp.clamp(0.5f, 1.0f, 8.0f) + ")");
        check(ZoomClamp.clamp(0.5f, 0.5f, 10.0f) == 0.5f, "0.5 stays 0.5 where the camera allows it (logical camera with ultra-wide)");
        check(ZoomClamp.clamp(12f, 1.0f, 10.0f) == 10.0f, "above the top is held at the top");
        check(ZoomClamp.clamp(2.0f, 1.0f, 8.0f) == 2.0f, "inside the range is unchanged");
        check(ZoomClamp.clamp(0.5f, null, null) == 0.5f, "no range known (before API 30): unchanged");
        check(ZoomClamp.clamp(Float.NaN, 1.0f, 8.0f) == 1.0f, "a broken saved value becomes the bottom of the range");
        check(ZoomClamp.clamp(0.5f, 8.0f, 1.0f) == 0.5f, "a reversed range is not trusted: unchanged");
        System.out.println((checks - fails) + "/" + checks + " zoom clamp checks passed");
        if (fails > 0) System.exit(1);
    }
}
