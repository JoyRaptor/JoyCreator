package com.fadcam.joyfolder.studio;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Environment;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;

/**
 * The three screens another app may open (Share to Joy Creator, Open with, a Joy pack) read whatever link they are
 * handed, with this app's own rights. So a stranger's link must never be to something only this app can read: another
 * app could name a private file of ours, a saved AI key or a drawing, and have it copied into the shared Joy Creator
 * folder. A link from outside is taken only when it is another app's, or a file in the phone's shared storage. This
 * app's own screens (and its own files shared through Android's share sheet) are not strangers.
 */
public final class OutsideDoor {

    private OutsideDoor() {}

    /** True when this app itself opened the screen. Android says who; what the sender claims in the intent does not count. */
    public static boolean fromThisApp(@NonNull Activity a) {
        Intent in = a.getIntent();
        if (in != null) {
            in.removeExtra(Intent.EXTRA_REFERRER);
            in.removeExtra(Intent.EXTRA_REFERRER_NAME);
        }
        Uri from = a.getReferrer();
        return from != null && "android-app".equals(from.getScheme()) && a.getPackageName().equals(from.getHost());
    }

    /** Whether this screen may read that link: always from this app, else only when {@link #strangersMayName}. */
    public static boolean mayRead(@NonNull Activity a, @Nullable Uri uri) {
        return uri != null && (fromThisApp(a) || strangersMayName(a, uri));
    }

    static boolean strangersMayName(@NonNull Context c, @NonNull Uri uri) {
        String scheme = uri.getScheme();
        if ("content".equals(scheme)) {
            String authority = uri.getAuthority();
            if (authority == null) return false;
            authority = authority.substring(authority.lastIndexOf('@') + 1);   // "0@name" is the same provider
            ProviderInfo p = c.getPackageManager().resolveContentProvider(authority, 0);
            return p == null || !c.getPackageName().equals(p.packageName);
        }
        if (!"file".equals(scheme) || uri.getPath() == null) return false;
        try {
            // The real place, with every "..", link and other spelling worked out.
            String path = new File(uri.getPath()).getCanonicalPath();
            String shared = Environment.getExternalStorageDirectory().getCanonicalPath();
            if (!under(path, shared) && !under(path, "/storage")) return false;
            // Android/data/<this app> and its neighbours are on shared storage but are this app's alone.
            String lower = path.toLowerCase(java.util.Locale.ROOT);
            return !lower.contains("/android/") || !(lower + "/").contains("/" + c.getPackageName().toLowerCase(java.util.Locale.ROOT) + "/");
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean under(String path, String dir) {
        return path.startsWith(dir.endsWith("/") ? dir : dir + "/");
    }
}
