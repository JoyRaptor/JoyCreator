package cc.joycreator.updates;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

/** Opens a web address in the browser. A phone with no browser is logged, never a crash. */
final class LinkOpener {

    private static final String TAG = "LinkOpener";

    private LinkOpener() { }

    static void open(@NonNull Context context, @Nullable String url) {
        if (!WebLinks.isWeb(url)) return;
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme());
        if (!(context instanceof Activity)) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(view);
        } catch (RuntimeException e) {   // ActivityNotFoundException, SecurityException
            FLog.w(TAG, "Nothing could open the link", e);
        }
    }
}
