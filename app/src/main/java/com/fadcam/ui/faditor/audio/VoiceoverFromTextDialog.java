package com.fadcam.ui.faditor.audio;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * P073: Studio › Add › "Voiceover from text". Asks for the words and a speed, speaks them with the phone's own voice
 * off the main thread ({@link TextVoiceover}), then hands the file back to the editor, which adds it at the playhead
 * as one undo step.
 */
public final class VoiceoverFromTextDialog {

    private VoiceoverFromTextDialog() {}

    /** Longest text taken in one go (same limit as Joybot's tool). */
    public static final int MAX_CHARS = 20_000;

    /** The editor's side: add the made file at {@code startMs}. Called on the main thread. */
    public interface Done {
        void add(@NonNull File wav, long durationMs, @NonNull String label, long startMs);
    }

    public static void show(@NonNull Activity a, long startMs, @NonNull File assetsDir, @NonNull Done done) {
        int pad = Math.round(16 * a.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, 0, pad, 0);
        EditText words = new EditText(a);
        words.setHint(R.string.voiceover_text_hint);
        words.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        words.setMinLines(3);
        words.setMaxLines(8);
        box.addView(words);
        RadioGroup speed = new RadioGroup(a);
        speed.setOrientation(RadioGroup.HORIZONTAL);
        int[] labels = {R.string.voiceover_text_slow, R.string.voiceover_text_speed_normal, R.string.voiceover_text_fast};
        final float[] speeds = {0.8f, 1f, 1.25f};
        for (int i = 0; i < labels.length; i++) {
            RadioButton b = new RadioButton(a);
            b.setId(i + 1);
            b.setText(labels[i]);
            speed.addView(b);
        }
        speed.check(2);
        box.addView(speed);

        StudioDialog.builder(a).kind(DialogKind.WORDS)
                .setTitle(R.string.voiceover_text_title)
                .setMessage(R.string.voiceover_text_message)
                .setView(box)
                .setPositiveButton(R.string.voiceover_text_make, (d, w) -> {
                    String text = words.getText().toString().trim();
                    if (text.isEmpty()) { JoyToast.warn(a, R.string.voiceover_text_no_words, android.widget.Toast.LENGTH_SHORT).show(); return; }
                    if (text.length() > MAX_CHARS) { JoyToast.warn(a, R.string.voiceover_text_too_long, android.widget.Toast.LENGTH_LONG).show(); return; }
                    int pick = Math.max(1, Math.min(3, speed.getCheckedRadioButtonId()));
                    make(a, text, speeds[pick - 1], startMs, assetsDir, done);
                })
                .setNegativeButton(R.string.voiceover_text_cancel, null)
                .show();
    }

    private static void make(Activity a, String text, float speed, long startMs, File assetsDir, Done done) {
        JoyToast.done(a, R.string.voiceover_text_working, android.widget.Toast.LENGTH_SHORT).show();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                TextVoiceover.Made m = TextVoiceover.make(a.getApplicationContext(), text, speed, 1f, assetsDir);
                main.post(() -> {
                    if (a.isFinishing() || a.isDestroyed()) { m.file.delete(); return; }
                    done.add(m.file, m.durationMs, SpeechChunks.label(text, 32), startMs);
                });
            } catch (java.io.IOException e) {
                TextVoiceover.Reason r = e instanceof TextVoiceover.Failed
                        ? ((TextVoiceover.Failed) e).reason : TextVoiceover.Reason.FAILED;
                int msg = r == TextVoiceover.Reason.NO_VOICE ? R.string.voiceover_text_no_voice
                        : r == TextVoiceover.Reason.NO_WORDS ? R.string.voiceover_text_no_words
                        : R.string.voiceover_text_failed;
                main.post(() -> { if (!a.isFinishing()) JoyToast.warn(a, msg, android.widget.Toast.LENGTH_LONG).show(); });
            }
        }, "voiceover-from-text").start();
    }
}
