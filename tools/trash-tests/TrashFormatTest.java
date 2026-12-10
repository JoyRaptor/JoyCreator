import com.fadcam.Constants;
import com.fadcam.model.TrashItem;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * REB-TRASH guard, written BEFORE TrashManager is rewritten: the Trash list on a phone today
 * ({@code files/trash_metadata.json}, Gson of {@code ArrayList<TrashItem>}) must still read after any
 * rewrite. Gson names each saved field after the JAVA FIELD, so renaming a field in TrashItem (or
 * swapping Gson for something else) would make every recording trashed before the update invisible
 * and impossible to put back, with no error. This pins:
 *   1. a list written by today's app (the fixture below) reads back with every value intact;
 *   2. a list written now uses exactly the six field names the old app reads;
 *   3. the Trash folder names and the list's file name have not moved.
 * Run: tools/trash-tests/run-format.ps1
 */
public class TrashFormatTest {

    /** As today's app saves it (compact Gson; spacing makes no difference to the reader). */
    static final String SAVED_BY_TODAYS_APP = "["
            + "{\"originalUriString\":\"content://com.android.externalstorage.documents/tree/primary%3ADCIM/document/primary%3ADCIM%2FFadCam%2FFadCam_20261101_101500.mp4\","
            + "\"originalDisplayName\":\"FadCam_20261101_101500.mp4\","
            + "\"trashFileName\":\"VideoRecordings/1730456100000_FadCam_20261101_101500.mp4\","
            + "\"dateTrashed\":1730456100000,\"isFromSaf\":true,\"sizeBytes\":52428800},"
            + "{\"originalUriString\":\"file:///storage/emulated/0/Android/data/com.fadcam.beta/files/ForensicsEvidence/snap.jpg\","
            + "\"originalDisplayName\":\"snap.jpg\","
            + "\"trashFileName\":\"ForensicsEvidence/1730456200000_snap.jpg\","
            + "\"dateTrashed\":1730456200000,\"isFromSaf\":false,\"sizeBytes\":0},"
            // An entry from before sizeBytes existed (older FadCam builds): no size at all.
            + "{\"originalUriString\":\"file:///storage/emulated/0/DCIM/old.mp4\","
            + "\"originalDisplayName\":\"old.mp4\",\"trashFileName\":\"old.mp4\","
            + "\"dateTrashed\":1700000000000,\"isFromSaf\":false}"
            + "]";

    static int fails = 0, passes = 0;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] args) {
        Gson gson = new Gson();
        Type listType = new TypeToken<ArrayList<TrashItem>>() {}.getType();

        // 1. old list reads back intact
        List<TrashItem> items = gson.fromJson(SAVED_BY_TODAYS_APP, listType);
        check(items != null && items.size() == 3, "three entries read");
        TrashItem a = items.get(0), b = items.get(1), c = items.get(2);
        check(a.getOriginalUriString().startsWith("content://com.android.externalstorage"), "SAF uri kept");
        check("FadCam_20261101_101500.mp4".equals(a.getOriginalDisplayName()), "display name kept");
        check("VideoRecordings/1730456100000_FadCam_20261101_101500.mp4".equals(a.getTrashFileName()), "trash file name kept");
        check(a.getDateTrashed() == 1730456100000L, "date trashed kept");
        check(a.isFromSaf(), "from-SAF flag kept");
        check(a.getSizeBytes() == 52428800L, "size kept");
        check(!a.isForensicsEvidence(), "a recording is not evidence");
        check(b.isForensicsEvidence(), "the evidence subfolder still marks evidence");
        check(!b.isFromSaf(), "file uri is not SAF");
        check(c.getSizeBytes() == 0L && c.getDateTrashed() == 1700000000000L, "entry with no size field reads as size 0");
        check("old.mp4".equals(c.getTrashFileName()), "flat (pre-subfolder) trash name kept");

        // 2. what is written now uses the six names the old reader knows
        String now = gson.toJson(items, listType);
        JsonArray arr = JsonParser.parseString(now).getAsJsonArray();
        Set<String> keys = new TreeSet<>(arr.get(0).getAsJsonObject().keySet());
        Set<String> want = new TreeSet<>(List.of("originalUriString", "originalDisplayName", "trashFileName",
                "dateTrashed", "isFromSaf", "sizeBytes"));
        check(keys.equals(want), "saved field names unchanged: got " + keys);
        List<TrashItem> again = gson.fromJson(now, listType);
        check(again.equals(items), "write then read gives the same list");
        JsonObject first = arr.get(0).getAsJsonObject();
        check(first.has("dateTrashed") && first.get("dateTrashed").getAsJsonPrimitive().isNumber(), "date saved as a number (millis)");

        // 3. places on disk
        check("trash_metadata.json".equals(Constants.TRASH_METADATA_FILENAME), "list file name");
        check("Trash".equals(Constants.TRASH_DIRECTORY_NAME), "trash folder name");
        check("VideoRecordings".equals(Constants.TRASH_SUBDIR_VIDEO_RECORDINGS), "recordings subfolder");
        check("ForensicsEvidence".equals(Constants.TRASH_SUBDIR_FORENSICS_EVIDENCE), "evidence subfolder");
        check("MiniApps".equals(Constants.TRASH_SUBDIR_MINIAPPS), "mini-apps subfolder");

        System.out.println("TrashFormatTest: " + passes + " pass, " + fails + " fail");
        System.exit(fails == 0 ? 0 : 1);
    }
}
