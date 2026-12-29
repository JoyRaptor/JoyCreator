package com.fadcam.ui.dialogkit;

import java.nio.file.Files;
import java.nio.file.Paths;

/** What the banner says aloud (someone who cannot see it learns that Undo is there). Run: bash tools/jvm-harness/run-dialogkit.sh */
public class DialogKitBannerSpeechTest {
    static int fails = 0, checks = 0;

    static void same(String want, String got) {
        checks++;
        if (!want.equals(got)) { fails++; System.out.println("FAIL  spoken: \"" + got + "\", not \"" + want + "\""); }
    }

    public static void main(String[] args) throws Exception {
        same("Copied", BannerSpeech.spoken("Copied", null, null, null));
        same("Moved to Trash. Undo", BannerSpeech.spoken("Moved to Trash", null, "Undo", null));
        same("Nothing was changed. Undo", BannerSpeech.spoken("Nothing was changed. ", null, "Undo", null));
        same("Your film is ready. Share, Watch, Show in Library", BannerSpeech.spoken("Your film is ready", "Share", "Watch", "Show in Library"));
        same("Undo", BannerSpeech.spoken("", "", "Undo"));
        String src = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/dialogkit/JoyBanner.java")), "UTF-8");
        same("true", "" + !src.contains("announceForAccessibility(words)"));      // never the message without its buttons
        System.out.println((fails == 0 ? "OK  " : "FAILED  ") + (checks - fails) + "/" + checks + " checks (DialogKitBannerSpeechTest)");
        if (fails > 0) System.exit(1);
    }
}
