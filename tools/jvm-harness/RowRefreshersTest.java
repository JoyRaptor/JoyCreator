import com.fadcam.ui.faditor.tools.RowRefreshers;

/** Typing or dragging a fade must also re-read the envelope row ("N points"), not only the fade's own row. */
public final class RowRefreshersTest {
    public static void main(String[] args) {
        RowRefreshers rows = new RowRefreshers();
        int[] seen = new int[2];
        Runnable all = rows::all;
        rows.add(() -> seen[0]++);
        all.run();
        rows.add(() -> seen[1]++);   // a row added after the handle was taken is still re-read
        all.run();
        if (seen[0] != 2 || seen[1] != 1) { System.out.println("FAIL " + seen[0] + "," + seen[1]); System.exit(1); }
        System.out.println("ALL PASS");
    }
}
