package cc.joycreator.avatar.ui;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.text.HtmlCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;

import java.util.List;
import java.util.Set;

import cc.joycreator.avatar.scene.ExportGoes;
import cc.joycreator.avatar.studio.ExportKind;
import cc.joycreator.avatar.studio.ExportSwitch;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * A scene's Export (checklist item 40, lane I): the character's own sheet ({@code RoomExportSheet}) in the scene's words. The pilot's
 * three-way switch (Video / One frame / Editable copy), What goes (every character, The set; al-export.js {@code exp.skip}) as
 * picture chips since AVA-s ({@link ExportChips}), one go button that names what it does, and Send to Studio beside it for the file.
 * Closes by its X. What is left out (a grey chip) is left out of the file, of Send to Studio and of the video; a picture is of the
 * frame as it shows now, so the chips are not offered there.
 */
final class SceneExportSheet {
    /** What the room does for each button; the sets say what was ticked off. */
    interface Go {
        void file(@NonNull Set<String> leaveOut, boolean noSet);

        void frame();

        void studio(@NonNull Set<String> leaveOut, boolean noSet);

        void video(@NonNull Set<String> leaveOut, boolean noSet);
    }

    static final int KIND_FILE = ExportKind.FILE, KIND_FRAME = ExportKind.FRAME, KIND_VIDEO = ExportKind.VIDEO;

    private SceneExportSheet() {}

    /**
     * @param cast the scene's characters as {id, name}, in their order
     * @param pics the chips' pictures (the characters as they look now, the set)
     */
    static AlertDialog show(@NonNull Context c, @NonNull String sceneName, @NonNull List<String[]> cast, @NonNull ExportChips.Pics pics, @NonNull Go go) {
        int pad = SheetKit.dp(c, 20);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);

        final int[] kind = {ExportKind.last(c)};
        final ExportGoes what = new ExportGoes(cast, c.getString(R.string.avatar_sc_export_set));
        final AlertDialog[] dialog = {null};

        LinearLayout goes = new LinearLayout(c), fileNote = new LinearLayout(c), frameNote = new LinearLayout(c), videoNote = new LinearLayout(c);
        goes.setOrientation(LinearLayout.VERTICAL);
        fileNote.setOrientation(LinearLayout.VERTICAL);
        frameNote.setOrientation(LinearLayout.VERTICAL);
        videoNote.setOrientation(LinearLayout.VERTICAL);

        Runnable sync = () -> {
            goes.setVisibility(kind[0] == KIND_FRAME ? View.GONE : View.VISIBLE);
            fileNote.setVisibility(kind[0] == KIND_FILE ? View.VISIBLE : View.GONE);
            frameNote.setVisibility(kind[0] == KIND_FRAME ? View.VISIBLE : View.GONE);
            videoNote.setVisibility(kind[0] == KIND_VIDEO ? View.VISIBLE : View.GONE);
            AlertDialog d = dialog[0];
            if (d == null) return;
            Button ok = d.getButton(AlertDialog.BUTTON_POSITIVE);
            ok.setText(GO[kind[0]]);
            SheetKit.label(ok, c.getString(GO_HOVER[kind[0]]));
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setVisibility(kind[0] != KIND_FRAME ? View.VISIBLE : View.GONE);
        };

        String[] labels = {c.getString(R.string.ava_export_video), c.getString(R.string.ava_export_frame), c.getString(R.string.ava_export_file)};
        String[] hovers = {c.getString(R.string.avatar_sc_export_video_hover), c.getString(R.string.avatar_sc_export_frame_hover),
                c.getString(R.string.avatar_sc_export_file_hover)};
        LinearLayout kinds = ExportSwitch.build(c, labels, hovers, kind[0], k -> {
            kind[0] = k;
            sync.run();
        });
        kinds.setContentDescription(c.getString(R.string.ava_export_what));
        LinearLayout.LayoutParams kindsLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kindsLp.bottomMargin = pad / 2;
        root.addView(kinds, kindsLp);

        // What goes: every character, then the set (the pilot's order)
        TextView lab = new TextView(c);
        lab.setText(R.string.avatar_sc_export_goes);
        lab.setTextColor(Studio.INK_FAINT);
        lab.setTextSize(11);
        lab.setAllCaps(true);
        lab.setLetterSpacing(.12f);
        goes.addView(lab);
        // AVA-s (owner 12-10): picture chips in place of the tick boxes, the same meaning (what is out is left out)
        LinearLayout.LayoutParams chipsLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        chipsLp.topMargin = pad / 2;
        goes.addView(ExportChips.build(c, what, pics), chipsLp);
        TextView setNote = new TextView(c);
        setNote.setText(R.string.avatar_xc_set_note);
        setNote.setTextColor(Studio.INK_FAINT);
        setNote.setTextSize(11);
        setNote.setPadding(0, pad / 4, 0, 0);
        goes.addView(setNote);
        root.addView(goes);

        note(c, fileNote, HtmlCompat.fromHtml(c.getString(R.string.avatar_sc_export_file_note,
                android.text.TextUtils.htmlEncode(sceneName)), HtmlCompat.FROM_HTML_MODE_LEGACY), pad);
        note(c, frameNote, c.getString(R.string.avatar_sc_export_frame_note), pad);
        note(c, videoNote, c.getString(R.string.avatar_sc_export_video_note), pad);
        root.addView(fileNote);
        root.addView(frameNote);
        root.addView(videoNote);

        ScrollView scroll = new ScrollView(c);
        scroll.addView(root);
        AlertDialog d = StudioDialog.builder(c).kind(DialogKind.FORK)
                .setTitle(R.string.avatar_sc_export_title)
                .setView(scroll)
                .setPositiveButton(R.string.ava_export_go, null)
                .setNeutralButton(R.string.ava_export_send, null)
                .closeX(true)
                .create();
        d.show();
        dialog[0] = d;
        SheetKit.label(d.getButton(AlertDialog.BUTTON_NEUTRAL), c.getString(R.string.avatar_sc_export_send_hover));
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            go.studio(what.leaveOut(), what.noSet());
            d.dismiss();
        });
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            ExportKind.made(c, kind[0]);
            switch (kind[0]) {
                case KIND_FILE: go.file(what.leaveOut(), what.noSet()); break;
                case KIND_FRAME: go.frame(); break;
                default: go.video(what.leaveOut(), what.noSet()); break;
            }
            d.dismiss();
        });
        sync.run();
        return d;
    }

    /** The go button names what it does for the one chosen (the pilot's Save the scene file / Save the picture). */
    private static final int[] GO = {R.string.ava_export_go_video, R.string.ava_export_go_frame, R.string.avatar_sc_export_go_file};
    private static final int[] GO_HOVER = {R.string.avatar_sc_export_go_video_hover, R.string.avatar_sc_export_go_frame_hover,
            R.string.avatar_sc_export_go_file_hover};

    private static void note(Context c, LinearLayout into, CharSequence text, int pad) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(Studio.INK_DIM);
        t.setTextSize(12.5f);
        t.setPadding(0, pad / 2, 0, pad / 4);
        into.addView(t);
    }
}
