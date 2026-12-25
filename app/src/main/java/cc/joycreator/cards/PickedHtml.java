package cc.joycreator.cards;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.fadcam.R;

import java.io.InputStream;
import java.util.function.Consumer;

/** Reads what was picked in the phone's file chooser, away from the main thread: it may be large, or still have to come from a cloud. */
public final class PickedHtml {

    private PickedHtml() { }

    /** @param then on the main thread; the screen that asked may be gone by then, so it has to look */
    public static void read(@NonNull Context c, @NonNull Uri file, int limit, @NonNull Consumer<HtmlFile> then) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            HtmlFile got = null;
            try (InputStream in = app.getContentResolver().openInputStream(file)) {
                got = HtmlFile.read(in, limit);
            } catch (Exception e) {   // not there, not allowed, or only the closing failed: then it has been read
                if (got == null) got = HtmlFile.read(null, limit);
            }
            HtmlFile it = got;
            new Handler(Looper.getMainLooper()).post(() -> then.accept(it));
        }, "html-file").start();
    }

    /** @param box it was for the box with a card's code, which takes less than a new card does */
    @StringRes
    public static int says(@NonNull HtmlFile.Trouble t, boolean box) {
        switch (t) {
            case EMPTY: return R.string.html_file_empty;
            case NOT_TEXT: return R.string.html_file_not_text;
            case TOO_BIG: return box ? R.string.html_file_too_big_for_box : R.string.html_file_too_big;
            default: return R.string.studio_toast_could_not_read_that_file;
        }
    }
}
