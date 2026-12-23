package com.fadcam.ui.player;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;

import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.ImageViewerActivity;

/**
 * LIB-v4 (owner 12-17: "it would be nice if our app was recognized as one that could open all these things"): Joy
 * Creator in other apps' "Open with" for sounds, videos and pictures. Nothing shows here: a sound or a video opens in
 * Joy Creator's own player and starts playing, a picture in its viewer. They open in the place of the app that asked
 * (its own task, as any viewer does), so a project open in Joy Creator is never disturbed; Back returns to that app.
 */
public final class OpenWithActivity extends Activity {
    private static final String TAG = "OpenWith";

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        try {
            open(getIntent());
        } catch (RuntimeException e) {
            FLog.w(TAG, "could not open what was handed over", e);
        }
        finish();
    }

    private void open(@Nullable Intent in) {
        Uri uri = in == null ? null : in.getData();
        if (uri == null) { FLog.w(TAG, "nothing to open"); return; }
        if (!com.fadcam.joyfolder.studio.OutsideDoor.mayRead(this, uri)) { FLog.w(TAG, "not another app's to open"); return; }
        String type = in.getType();
        if (type == null) type = getContentResolver().getType(uri);
        String name = nameOf(uri);
        FLog.i(TAG, "open " + type + " '" + name + "'");
        Intent out;
        if (type != null && type.startsWith("image/")) {
            out = new Intent(this, ImageViewerActivity.class).setData(uri);
        } else {
            // a sound or a video (or a link that says neither): the player, which starts at once
            out = new Intent(this, PlayerActivity.class).setDataAndType(uri, type);
        }
        if (name != null) out.putExtra("item_display_name", name);
        out.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(out);
    }

    /** The name the other app gives the file, else the last part of its link. */
    @Nullable
    private String nameOf(Uri uri) {
        if ("content".equals(uri.getScheme())) {
            try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
            } catch (RuntimeException e) {
                FLog.w(TAG, "no name for " + uri, e);
            }
        }
        return uri.getLastPathSegment();
    }
}
