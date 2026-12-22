package com.fadcam.ui.faditor.transcript;

import android.app.Activity;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * "Clean fillers" shows what is about to go before it goes (W1-P014g): one ticked row per word, struck through among the
 * words around it. A row ticked off stays in the talk. Nothing changes until Take out.
 */
public final class FillerList {

    public interface TakeOut { void takeOut(@NonNull Transcript of, @NonNull List<Integer> which); }

    /** Words shown on each side of the one that would go. */
    private static final int AROUND = 3;

    private FillerList() {}

    public static void show(@NonNull Activity a, @NonNull Transcript t, @NonNull TakeOut then) {
        final List<Integer> found = t.findFillers();
        if (found.isEmpty()) {
            JoyToast.warn(a, R.string.filler_list_none, Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence[] rows = new CharSequence[found.size()];
        boolean[] ticked = new boolean[rows.length];
        Arrays.fill(ticked, true);
        for (int i = 0; i < rows.length; i++) rows[i] = row(t, found.get(i));
        StudioDialog.builder(a).kind(DialogKind.YES_NO)
                .setTitle(R.string.filler_list_title)
                .setMultiChoiceItems(rows, ticked, (d, which, on) -> ticked[which] = on)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.filler_list_go, (d, w) -> {
                    List<Integer> go = new ArrayList<>();
                    for (int i = 0; i < ticked.length; i++) if (ticked[i]) go.add(found.get(i));
                    if (!go.isEmpty()) then.takeOut(t, go);
                })
                .show();
    }

    @NonNull
    private static CharSequence row(@NonNull Transcript t, int at) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        long s = t.words.get(at).startMs / 1000;
        b.append(String.format(Locale.US, "%d:%02d  ", s / 60, s % 60));
        for (int i = Math.max(0, at - AROUND); i <= Math.min(t.words.size() - 1, at + AROUND); i++) {
            TranscriptWord w = t.words.get(i);
            if (w.struck) continue;
            int from = b.length();
            b.append(w.text);
            if (i == at) {
                b.setSpan(new StrikethroughSpan(), from, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                b.setSpan(new ForegroundColorSpan(Studio.CAREFUL), from, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            b.append(' ');
        }
        return b;
    }
}
