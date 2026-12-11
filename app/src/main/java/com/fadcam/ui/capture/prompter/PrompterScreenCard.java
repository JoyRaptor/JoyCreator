package com.fadcam.ui.capture.prompter;

import android.app.Activity;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.faditor.StudioDialog;

/**
 * DOC-1g, owner pick H2: Screen mode records the screen, so with the teleprompter showing the words would be in the
 * recording. Before the take a glass card from the dialog kit says so, and he chooses: hide the words for this take, or
 * record them as they are. Cancel (or closing the card) records nothing.
 */
final class PrompterScreenCard {

    interface Answer {
        void hide();

        void record();
    }

    private PrompterScreenCard() {}

    static void show(@NonNull Activity a, @NonNull Answer answer) {
        FLog.i("Prompter", "screen card shown");
        StudioDialog.builder(a).kind(DialogKind.WARN)
                .setTitle(R.string.capture_prompter_screen_title)
                .setMessage(R.string.capture_prompter_screen_body)
                .setPositiveButton(R.string.capture_prompter_screen_hide, (d, w) -> {
                    FLog.i("Prompter", "screen card: hide the words");
                    answer.hide();
                })
                .setNeutralButton(R.string.capture_prompter_screen_record, (d, w) -> {
                    FLog.i("Prompter", "screen card: record the words");
                    answer.record();
                })
                .setNegativeButton(R.string.universal_cancel, (d, w) -> FLog.i("Prompter", "screen card: cancel"))
                .show();
    }
}
