package com.fadcam.ui.dialogkit;

import java.nio.file.Files;
import java.nio.file.Paths;

/** How long the banner stays: short messages as ever, long ones long enough to read. Run: bash tools/jvm-harness/run-dialogkit.sh */
public class DialogKitBannerTimeTest {
    static int fails = 0, checks = 0;

    static void is(String what, long want, long got) {
        checks++;
        if (want != got) { fails++; System.out.println("FAIL  " + what + ": " + got + " ms, not " + want); }
    }

    public static void main(String[] args) throws Exception {
        for (int n = 0; n <= 50; n++) {                                  // exactly as before
            is(n + " letters, short", 2000, BannerTime.of(2000, n, 2000));
            is(n + " letters, long", 3500, BannerTime.of(3500, n, 3500));
        }
        is("51 letters, short", 3566, BannerTime.of(2000, 51, 2000));
        is("60 letters, short", 4166, BannerTime.of(2000, 60, 2000));
        is("60 letters, long", 4166, BannerTime.of(3500, 60, 3500));
        is("127 letters, short", 8633, BannerTime.of(2000, 127, 2000));
        is("173 letters", 11700, BannerTime.of(3500, 173, 3500));
        is("a button keeps its 5 s", 5000, BannerTime.of(5000, 20, 5000));
        is("a button, 60 letters", 5000, BannerTime.of(5000, 60, 5000));
        is("two buttons keep their 8 s", 8000, BannerTime.of(8000, 100, 8000));
        is("a button, 173 letters", 11700, BannerTime.of(5000, 173, 5000));
        is("the most", 14000, BannerTime.of(3500, 1500, 3500));
        is("the person's own time, short message", 10000, BannerTime.of(2000, 6, 10000));
        is("the person's own time over the most", 60000, BannerTime.of(3500, 1500, 60000));
        is("the person's own time, shorter than it takes to read", 11700, BannerTime.of(3500, 173, 10000));
        String src = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/dialogkit/JoyBanner.java")), "UTF-8");
        is("the banner goes by it", 1, src.contains("BannerTime.of(") ? 1 : 0);
        System.out.println((fails == 0 ? "OK  " : "FAILED  ") + (checks - fails) + "/" + checks + " checks (DialogKitBannerTimeTest)");
        if (fails > 0) System.exit(1);
    }
}