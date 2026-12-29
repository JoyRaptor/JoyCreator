import com.fadcam.ui.dialogkit.DialogGeometry;
import com.fadcam.ui.dialogkit.DialogKind;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * W1-P027: Joybot never sits over words in any dialog type, short message or long. The banner (JoyToast) put the
 * words 4 dp inside his body's right edge (seen on the emulator, AvatarBackToDrawingTest 03_gone_note). This checks
 * his bounds against the words' bounds for every banner kind and every DialogKind with a seat, and that JoyBanner
 * really lays out from the kit's numbers (a mirrored constant proves nothing).
 *
 * Run: bash tools/jvm-harness/run-dialogkit.sh
 */
public class DialogKitJoybotClearTest {

    static int fails = 0, checks = 0;

    static void check(boolean c, String n) {
        checks++;
        if (!c) { fails++; System.out.println("FAIL  " + n); }
    }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : ".";

        // ── Banner: every Joybot pose, words short and long (1 to 4 lines), with and without Undo ──
        String[] kinds = {"DONE bow", "WARN confused", "SELECT_FIRST point-down", "ERROR oops", "FILE_ERROR checking-errors"};
        float lineH = 17f;
        for (String k : kinds) {
            for (int lines = 1; lines <= 4; lines++) {
                for (float textW : new float[] {40f, 120f, 400f}) {
                    for (boolean undo : new boolean[] {false, true}) {
                        float h = lines * lineH;
                        float[] body = DialogGeometry.bannerBody(h);
                        float[] words = DialogGeometry.bannerWords(textW, h, undo);
                        check(!DialogGeometry.overlaps(body, words),
                                "banner " + k + ": his body clear of the words (" + lines + " lines, width " + textW + ", undo " + undo
                                + "; his right " + body[2] + ", words start " + words[0] + ")");
                    }
                }
            }
        }
        check(DialogGeometry.bannerTextStart() >= DialogGeometry.bannerBotRight() + DialogGeometry.ROW_BREATH - 0.01f,
                "banner: the words start a breath past his body");

        // JoyBanner lays out from these numbers, not its own.
        String src = new String(Files.readAllBytes(Paths.get(root, "app/src/main/java/com/fadcam/ui/dialogkit/JoyBanner.java")), "UTF-8");
        check(src.contains("DialogGeometry.bannerBotEnd()"), "JoyBanner sets Joybot's end margin from DialogGeometry.bannerBotEnd()");
        check(src.contains("DialogGeometry.BANNER_BOT_START") && src.contains("DialogGeometry.BANNER_BOT_TOP")
                && src.contains("DialogGeometry.BANNER_BOT_BOTTOM") && src.contains("DialogGeometry.BANNER_PAD_L"),
                "JoyBanner takes his other margins and the row padding from DialogGeometry");

        // Undo is the one word that must be readable in the largest letters: no pill of a height that stays when they grow (12-25).
        String pill = src.substring(src.indexOf("private static ViewGroup.LayoutParams pillSize("));
        check(!java.util.regex.Pattern.compile("LayoutParams\\(ViewGroup\\.LayoutParams\\.WRAP_CONTENT,\\s*Math\\.round").matcher(pill).find(),
                "banner: a button is as tall as its word needs, not a fixed height");
        check(pill.contains("setMinHeight(Math.round(PILL_H * d))") && src.contains("PILL_H = 36f"), "banner: and never lower than the page's 36 dp");
        check(src.contains("TouchDelegates.growAll(card.content(), 48)"), "banner: a button takes a touch 48 dp tall and wide");

        // ── Every dialog type with a Joybot: his body against the words, short and long ──
        for (DialogKind k : DialogKind.values()) {
            if (!k.hasJoybot()) continue;
            float s = k == DialogKind.MENU ? DialogGeometry.JOYBOT_MENU : DialogGeometry.JOYBOT;
            for (float cardW : new float[] {280f, 336f, 420f, 440f}) {
                for (float wordsH : new float[] {20f, 140f}) {          // one line, a long message
                    for (boolean buttons : new boolean[] {true, false}) {
                        if (k.seat == DialogKind.Seat.CORNER && k != DialogKind.MENU) {
                            float[] body = DialogGeometry.body(DialogGeometry.cornerCell(s));
                            float rowTop = DialogGeometry.CARD_PAD + (buttons ? DialogGeometry.BUTTON_H : 0f);
                            float lift = DialogGeometry.cornerWordsLift(s, rowTop);
                            float wb = -(rowTop + DialogGeometry.BODY_GAP + lift);
                            float[] words = {DialogGeometry.CARD_PAD, wb - wordsH, cardW - DialogGeometry.CARD_PAD, wb};
                            check(!DialogGeometry.overlaps(body, words), k + ": words clear of him (card " + cardW + ", words " + wordsH + ", buttons " + buttons + ")");
                        } else if (k.seat == DialogKind.Seat.UNDER) {
                            float[] body = DialogGeometry.bodyUnder(DialogGeometry.underCell(s, cardW));
                            float[] words = {DialogGeometry.CARD_PAD, -(DialogGeometry.CARD_PAD + (buttons ? DialogGeometry.BUTTON_H : 0f) + DialogGeometry.BODY_GAP + wordsH),
                                    cardW - DialogGeometry.CARD_PAD, -(DialogGeometry.CARD_PAD + (buttons ? DialogGeometry.BUTTON_H : 0f) + DialogGeometry.BODY_GAP)};
                            check(!DialogGeometry.overlaps(body, words), k + ": words clear of him under the card (card " + cardW + ")");
                        } else if (k == DialogKind.MENU) {
                            float[] body = DialogGeometry.bodyMenu(s);
                            float start = DialogGeometry.CARD_PAD + DialogGeometry.menuWordsStart(s);
                            float[] row = {start, -(DialogGeometry.CARD_PAD + DialogGeometry.ROW_H), cardW - DialogGeometry.CARD_PAD, -DialogGeometry.CARD_PAD};
                            check(!DialogGeometry.overlaps(body, row), "MENU: the row beside him clear of him (card " + cardW + ")");
                        }
                    }
                }
            }
        }
        System.out.println((fails == 0 ? "OK  " : "FAILED  ") + (checks - fails) + "/" + checks + " checks (DialogKitJoybotClearTest)");
        if (fails > 0) System.exit(1);
    }
}
