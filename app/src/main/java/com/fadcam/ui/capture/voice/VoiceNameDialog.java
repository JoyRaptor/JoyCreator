package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;

import com.fadcam.R;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.dialogkit.DialogKind;

/** The short text dialog that names a bookmark (or removes it), in the Studio dialog kit. */
final class VoiceNameDialog {
    private VoiceNameDialog() {}

    static void show(Context c, VoiceBookmark b, VoiceEngine engine) {
        final EditText input = new EditText(c);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setHint(R.string.voice_name_hint);
        input.setText(b.name);
        input.setSelection(input.getText().length());
        final long id = b.id;
        StudioDialog.builder(c).kind(DialogKind.NAME)
                .setTitle(R.string.voice_name_title)
                .setMessage(VoiceRules.clock(b.atMs))
                .setView(input)
                .setPositiveButton(R.string.voice_name_keep, (d, w) -> engine.rename(id, input.getText().toString()))
                .setNeutralButton(R.string.voice_name_remove, (d, w) -> engine.remove(id))
                .setNegativeButton(R.string.universal_cancel, null)
                .show();
    }
}
