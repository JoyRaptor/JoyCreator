package cc.joycreator.portal;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.Arrays;

/**
 * Folders of the owner kept the same with their other devices. The engine works on real files, so Android's folder
 * chooser is only used to point at one, and "All files access" is asked for when the first is chosen, not before.
 */
final class PortalFolders {

    private PortalFolders() { }

    static boolean allowed(@NonNull Context c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return Environment.isExternalStorageManager();
        return c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** The store's version of the app may come without it: then there is nothing to ask for. */
    static boolean askable(@NonNull Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true;
        try {
            String[] all = c.getPackageManager()
                    .getPackageInfo(c.getPackageName(), PackageManager.GET_PERMISSIONS).requestedPermissions;
            return all != null && Arrays.asList(all).contains(Manifest.permission.MANAGE_EXTERNAL_STORAGE);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Android's own page for it (Android 11 and later). */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    static Intent page(@NonNull Context c) {
        Intent own = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:" + c.getPackageName()));
        return own.resolveActivity(c.getPackageManager()) != null
                ? own : new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
    }

    /** The real place of what the chooser gave; null when it is no folder of this phone (a cloud drive, say). */
    @Nullable
    static String path(@NonNull Uri tree) {
        if (!"com.android.externalstorage.documents".equals(tree.getAuthority())) return null;
        String path = path(DocumentsContract.getTreeDocumentId(tree),
                Environment.getExternalStorageDirectory().getAbsolutePath());
        return path != null && new File(path).isDirectory() ? path : null;
    }

    /** "primary:Art/Sea" and "1A2B-3C4D:Art" as paths. */
    @Nullable
    static String path(@Nullable String id, @NonNull String main) {
        int at = id == null ? -1 : id.indexOf(':');
        if (at < 1) return null;
        String drive = id.substring(0, at), inside = id.substring(at + 1);
        for (String part : inside.split("/")) if ("..".equals(part)) return null;
        String top;
        if ("primary".equals(drive)) top = main;
        else if ("home".equals(drive)) top = main + "/Documents";
        else if (drive.matches("[0-9A-Fa-f-]+")) top = "/storage/" + drive;
        else return null;
        return inside.isEmpty() ? top : top + "/" + inside;
    }

    /** Large files wait for Wi-Fi; a note still goes at once. */
    static String pace(boolean metered) {
        return "{\"cmd\":\"folder_pace\",\"args\":{\"pace\":\"" + (metered ? "small" : "full") + "\"}}";
    }
}
