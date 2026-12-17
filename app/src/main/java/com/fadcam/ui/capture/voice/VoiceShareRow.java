package com.fadcam.ui.capture.voice;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;
import java.util.ArrayList;

/**
 * LIB-v1 (owner 12-17: "I couldn't share it directly after recording"): the saved view's Share | Studio | Library row.
 * Share hands the recording, as its one sound file ({@link VoiceBounce}), to Android's share sheet (the Claude app, a
 * messenger...); Studio starts a project with it; Library opens the Library at its card.
 */
final class VoiceShareRow {
    private static final String TAG = "VoiceShareRow";

    private VoiceShareRow() {}

    static LinearLayout make(@NonNull Context c, @NonNull VoiceEngine engine, @NonNull Runnable beforeLeaving) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        row.addView(pill(c, R.string.voice_share, R.string.voice_share_tip, v -> {
            beforeLeaving.run();
            engine.withSoundFile((f, rel) -> share(c, f));
        }), spaced(c));
        row.addView(pill(c, R.string.voice_to_studio, R.string.voice_to_studio_tip, v -> {
            beforeLeaving.run();
            engine.withSoundFile((f, rel) -> toStudio(c, f));
        }), spaced(c));
        row.addView(pill(c, R.string.voice_in_library, R.string.voice_in_library_tip, v -> {
            beforeLeaving.run();
            engine.withSoundFile((f, rel) -> inLibrary(c, f, rel));
        }), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private static void share(@NonNull Context c, @Nullable File f) {
        Uri u = link(c, f);
        if (u == null) return;
        FLog.i(TAG, "share " + f.getName());
        Intent send = new Intent(Intent.ACTION_SEND).setType("audio/wav")
                .putExtra(Intent.EXTRA_STREAM, u)
                .putExtra(Intent.EXTRA_TITLE, f.getName())
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(android.content.ClipData.newRawUri(f.getName(), u));   // the grant reaches the chosen app
        Intent chooser = Intent.createChooser(send, c.getString(R.string.voice_share_tip));
        if (activityOf(c) == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(chooser);
    }

    private static void toStudio(@NonNull Context c, @Nullable File f) {
        Uri u = link(c, f);
        if (u == null) return;
        FLog.i(TAG, "to Studio " + f.getName());
        ArrayList<Uri> uris = new ArrayList<>();
        uris.add(u);
        String name = f.getName().replaceFirst("(?i)\\.wav$", "");
        Intent i = new Intent(c, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                .putParcelableArrayListExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_SHARED, uris)
                .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_NAME, name)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (activityOf(c) == null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    private static void inLibrary(@NonNull Context c, @Nullable File f, @Nullable String rel) {
        if (f == null) { nothing(c); return; }
        Activity a = activityOf(c);
        if (rel == null || a == null) {
            JoyToast.makeText(c, R.string.voice_no_folder_copy, Toast.LENGTH_LONG).show();
            return;
        }
        com.fadcam.ui.library.ExportNotice.showInLibrary(a, "folder:" + rel);   // the Library's key for a folder file
    }

    /** A link another app may read: the app's FileProvider (the file is in the app's own storage). */
    @Nullable
    private static Uri link(@NonNull Context c, @Nullable File f) {
        if (f == null) { nothing(c); return null; }
        try {
            return FileProvider.getUriForFile(c, c.getPackageName() + ".provider", f);
        } catch (IllegalArgumentException e) {
            FLog.w(TAG, "no link for " + f, e);
            nothing(c);
            return null;
        }
    }

    private static void nothing(@NonNull Context c) {
        JoyToast.makeText(c, R.string.voice_nothing_yet, Toast.LENGTH_SHORT).show();
    }

    @Nullable
    private static Activity activityOf(@NonNull Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    private static TextView pill(@NonNull Context c, int words, int tip, @NonNull android.view.View.OnClickListener l) {
        TextView t = VoiceUi.pill(c, tip);
        t.setText(words);
        t.setOnClickListener(l);
        return t;
    }

    private static LinearLayout.LayoutParams spaced(@NonNull Context c) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.rightMargin = VoiceUi.dp(c, 8);
        return p;
    }
}
