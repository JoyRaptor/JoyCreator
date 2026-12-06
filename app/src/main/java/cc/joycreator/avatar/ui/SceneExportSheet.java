package cc.joycreator.avatar.ui;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cc.joycreator.avatar.studio.ExportSwitch;

/**
 * A scene's Export (checklist item 40, lane I): the character's own sheet ({@code RoomExportSheet}) in the scene's words. The pilot's
 * three-way switch (Joy Creator file / One frame / Video), the pilot's What goes ticks (every character, The set; al-export.js
 * {@code exp.skip}), one go button that names what it does, and Send to Studio beside it for the file. Closes by its X.
 * What is ticked off is left out of the file, of Send to Studio and of the video; a picture is of the frame as it shows now, so the ticks
 * are not offered there.
 */
final class SceneExportSheet {
    /** What the room does for each button; the sets say what was ticked off. */
    interface Go {
        void file(@NonNull Set<String> leaveOut, boolean noSet);

        void frame();

        void studio(@NonNull Set<String> leaveOut, boolean noSet);

        void video(@NonNull Set<String> leaveOut, boolean noSet);
    }

    static final int KIND_FILE = 0, KIND_FRAME = 1, KIND_VIDEO = 2;

    private SceneExportSheet() {}

    /** @param cast the scene's characters as {id, name}, in their order */
    static AlertDialog show(@NonNull Context c, @NonNull String sceneName, @NonNull List<String[]> cast, @NonNull Go go) {
        int pad = SheetKit.dp(c, 20);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);

        final int[] kind = {KIND_FILE};
        final Set<String> leaveOut = new HashSet<>();
        final boolean[] noSet = {false};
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
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setVisibility(kind[0] == KIND_FILE ? View.VISIBLE : View.GONE);
        };

        String[] labels = {c.getString(R.string.ava_export_file), c.getString(R.string.ava_export_frame), c.getString(R.string.ava_export_video)};
        String[] hovers = {c.getString(R.string.avatar_sc_export_file_hover), c.getString(R.string.avatar_sc_export_frame_hover),
                c.getString(R.string.avatar_sc_export_video_hover)};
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
        for (String[] ch : cast) {
            CheckBox b = box(c, goes, ch[1], null, pad);
            b.setChecked(true);
            SheetKit.label(b, c.getString(R.string.avatar_sc_export_leave_hover, ch[1]));
            b.setOnCheckedChangeListener((v, on) -> {
                if (on) leaveOut.remove(ch[0]);
                else leaveOut.add(ch[0]);
            });
        }
        CheckBox set = box(c, goes, c.getString(R.string.avatar_sc_export_set), c.getString(R.string.avatar_sc_export_set_desc), pad);
        set.setChecked(true);
        SheetKit.label(set, c.getString(R.string.avatar_sc_export_set_hover));
        set.setOnCheckedChangeListener((v, on) -> noSet[0] = !on);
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
        AlertDialog d = StudioDialog.builder(c)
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
            go.studio(new HashSet<>(leaveOut), noSet[0]);
            d.dismiss();
        });
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            switch (kind[0]) {
                case KIND_FILE: go.file(new HashSet<>(leaveOut), noSet[0]); break;
                case KIND_FRAME: go.frame(); break;
                default: go.video(new HashSet<>(leaveOut), noSet[0]); break;
            }
            d.dismiss();
        });
        sync.run();
        return d;
    }

    /** The go button names what it does for the one chosen (the pilot's Save the scene file / Save the picture). */
    private static final int[] GO = {R.string.avatar_sc_export_go_file, R.string.ava_export_go_frame, R.string.ava_export_go_video};
    private static final int[] GO_HOVER = {R.string.avatar_sc_export_go_file_hover, R.string.avatar_sc_export_go_frame_hover,
            R.string.avatar_sc_export_go_video_hover};

    private static CheckBox box(Context c, LinearLayout into, String text, String desc, int pad) {
        CheckBox b = new CheckBox(c);
        SheetKit.styleCheckbox(b);
        b.setText(text);
        b.setTextColor(Studio.INK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = pad / 2;
        into.addView(b, lp);
        if (desc != null) {
            TextView t = new TextView(c);
            t.setText(desc);
            t.setTextColor(Studio.INK_FAINT);
            t.setTextSize(11);
            into.addView(t);
        }
        return b;
    }

    private static void note(Context c, LinearLayout into, CharSequence text, int pad) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(Studio.INK_DIM);
        t.setTextSize(12.5f);
        t.setPadding(0, pad / 2, 0, pad / 4);
        into.addView(t);
    }
}
