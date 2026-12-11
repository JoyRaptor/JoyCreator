/**
 * Debug door: opening Studio starts a fresh task, so a stale one cannot come back in its place (Note 9 queue 48, 12-11).
 *
 * <p>The door starts the editor with FLAG_ACTIVITY_NEW_TASK. When a task whose root is the editor already exists, Android
 * only brings that task forward and never creates the new editor. On the Note 9 that task held nothing but a system
 * "Complete action using" chooser (OPEN_DOCUMENT image/*) left over from an earlier session whose editor had gone. So every
 * seeded Studio check after it (queue 36, queue 48) opened onto the chooser: no editor onCreate in logcat, mResumedActivity
 * = ResolverActivity in a task of size 1. Studio itself never opened a picker. A Studio door now also clears the task
 * (FLAG_ACTIVITY_CLEAR_TASK), so it always opens the project it was asked for.
 *
 * <p>Source check. Run: {@code bash tools/jvm-harness/run-doorfreshtask.sh}
 */
public class DoorFreshStudioTaskTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    public static void main(String[] args) {
        String door = read("app/src/debug/java/com/fadcam/ui/RoomDoorActivity.java");
        int start = door.indexOf("startActivity(open");
        check(start >= 0, "the door starts the room it built");
        int clear = door.indexOf("FLAG_ACTIVITY_CLEAR_TASK");
        check(clear >= 0 && clear < start, "the door clears the task before it starts a room");
        int guard = door.lastIndexOf("FaditorEditorActivity", clear);
        int block = door.lastIndexOf("try {", start);
        check(clear >= 0 && guard > block, "the task is cleared for the Studio editor (named in the same block)");
        check(door.contains("open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)"), "rooms in the main screen still only clear above them");
        System.out.println("DoorFreshStudioTaskTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
