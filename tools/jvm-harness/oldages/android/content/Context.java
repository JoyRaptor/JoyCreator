package android.content;

import com.fadcam.R;

/** Stands in for Android's: the English words of the app's "ago" lines. */
public class Context {
    public String getString(int id, Object... n) {
        switch (id) {
            case R.string.library_ago_now: case R.string.lobbyv2_ago_now: return "just now";
            case R.string.library_ago_minutes: case R.string.lobbyv2_ago_minutes: return String.format("%dm ago", n);
            case R.string.library_ago_hours: case R.string.lobbyv2_ago_hours: return String.format("%dh ago", n);
            case R.string.library_ago_days: case R.string.lobbyv2_ago_days: return String.format("%dd ago", n);
            case R.string.library_ago_months: case R.string.lobbyv2_ago_months: return String.format("%dmo ago", n);
            case R.string.details_unknown: return "Not known";
            case R.string.project_meta_unknown_date: return "Date unknown";
            default: throw new IllegalArgumentException("a word this test does not know: " + id);
        }
    }
}
