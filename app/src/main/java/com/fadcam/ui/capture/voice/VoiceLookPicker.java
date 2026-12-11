package com.fadcam.ui.capture.voice;

import android.content.Context;

import com.fadcam.R;
import com.fadcam.ui.faditor.StudioDialog;

import java.util.List;
import com.fadcam.ui.dialogkit.DialogKind;

/** The list behind the look pill: bars, Studio styles, VisLab looks. The choice is remembered. */
final class VoiceLookPicker {
    interface Chosen {
        void picked(VoiceLooks.Option o);
    }

    private VoiceLookPicker() {}

    static void show(Context c, Chosen chosen) {
        final List<VoiceLooks.Option> all = VoiceLooks.all(c);
        String current = VoiceLooks.chosen(c);
        CharSequence[] names = new CharSequence[all.size()];
        int on = 0;
        for (int i = 0; i < all.size(); i++) {
            names[i] = all.get(i).name;
            if (all.get(i).key.equals(current)) on = i;
        }
        StudioDialog.builder(c).kind(DialogKind.SETTING_LIST)
                .setTitle(R.string.voice_look_title)
                .setSingleChoiceItems(names, on, (d, which) -> {
                    VoiceLooks.Option o = all.get(which);
                    VoiceLooks.choose(c, o);
                    chosen.picked(o);
                    d.dismiss();
                })
                .setNegativeButton(R.string.universal_cancel, null)
                .show();
    }
}
