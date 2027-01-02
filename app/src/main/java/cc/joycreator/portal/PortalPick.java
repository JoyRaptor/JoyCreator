package cc.joycreator.portal;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * The phone's own file picker, at once. With another file app installed, Android would first ask "Complete action using";
 * the phone's own one shows every place those apps offer anyway.
 */
final class PortalPick {

    private PortalPick() { }

    static final class Files extends ActivityResultContracts.OpenMultipleDocuments {
        @NonNull @Override public Intent createIntent(@NonNull Context c, @NonNull String[] types) {
            return own(c, super.createIntent(c, types));
        }
    }

    static final class One extends ActivityResultContracts.OpenDocument {
        @NonNull @Override public Intent createIntent(@NonNull Context c, @NonNull String[] types) {
            return own(c, super.createIntent(c, types));
        }
    }

    static final class Place extends ActivityResultContracts.OpenDocumentTree {
        @NonNull @Override public Intent createIntent(@NonNull Context c, @Nullable Uri at) {
            return own(c, super.createIntent(c, at));
        }
    }

    /** Aimed at the one that came with the phone. Where there is none, or more than one, Android asks as always. */
    private static Intent own(Context c, Intent i) {
        try {
            List<ResolveInfo> came = c.getPackageManager().queryIntentActivities(i,
                    PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
            if (came.size() == 1 && came.get(0).activityInfo.exported) {
                i.setComponent(new ComponentName(came.get(0).activityInfo.packageName, came.get(0).activityInfo.name));
            }
        } catch (RuntimeException e) {
            // Android asks then
        }
        return i;
    }
}
