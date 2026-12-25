package com.fadcam.ui.faditor.audio;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * P073: Studio › Add › "Voiceover from text", and "Change the words" on such a voiceover. The words, one of the phone's
 * own voices (a tap lets it speak), how fast and how high; then {@link TextVoiceover} speaks them off the main thread and
 * the file goes back to the editor. The pop-up stays until that is done: Cancel stops it, and what was typed is never
 * lost: not by a voice that fails, nor by closing the pop-up.
 */
public final class VoiceoverFromTextDialog {
    /** Longest text taken in one go (same limit as Joybot's tool). */
    public static final int MAX_CHARS = 20_000;
    private static final String PREFS = "joy_voiceover", VOICE = "voice", SPEED = "speed", PITCH = "pitch", DRAFT = "draft";

    /** The editor's side. Called on the main thread. */
    public interface Done {
        void made(@NonNull TextVoiceover.Made made, @NonNull String label);
    }

    private final Activity a;
    @Nullable private final SpokenNote was;
    private final File dir;
    private final Done done;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final EditText words;
    private final LinearLayout voiceRow, choices;
    private final List<TextView> voiceChips = new ArrayList<>();
    private String voice;
    private float speed, pitch;
    @Nullable private TextToSpeech tts;
    private boolean speaking;
    private volatile boolean stop, making;
    private AlertDialog dialog;

    /** @param was what the voiceover says now, or null for a new one */
    public static void show(@NonNull Activity a, @Nullable SpokenNote was, @NonNull File assetsDir, @NonNull Done done) {
        new VoiceoverFromTextDialog(a, was, assetsDir, done).open();
    }

    private VoiceoverFromTextDialog(Activity a, @Nullable SpokenNote was, File dir, Done done) {
        this.a = a;
        this.was = was;
        this.dir = dir;
        this.done = done;
        prefs = a.getSharedPreferences(PREFS, 0);
        voice = was != null ? was.voice : prefs.getString(VOICE, "");
        speed = was != null ? was.speed : prefs.getFloat(SPEED, 1f);
        pitch = was != null ? was.pitch : prefs.getFloat(PITCH, 1f);
        words = new EditText(a);
        words.setHint(R.string.voiceover_text_hint);
        words.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        words.setMinLines(3);
        words.setMaxLines(6);
        words.setGravity(Gravity.TOP | Gravity.START);
        words.setTextColor(Studio.INK);
        words.setHintTextColor(Studio.INK_FAINT);
        words.setTextSize(15);
        GradientDrawable box = new GradientDrawable();
        box.setColor(Studio.RAISED);
        box.setCornerRadius(dp(14));
        words.setBackground(box);
        words.setPadding(dp(12), dp(10), dp(12), dp(10));
        words.setText(was != null ? was.text : prefs.getString(DRAFT, ""));
        words.setSelection(words.length());
        choices = column();
        voiceRow = row();
    }

    private void open() {
        LinearLayout root = column();
        root.addView(words, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        HorizontalScrollView voices = new HorizontalScrollView(a);
        voices.setHorizontalScrollBarEnabled(false);
        voices.setHorizontalFadingEdgeEnabled(true);
        voices.setFadingEdgeLength(dp(24));
        voices.addView(voiceRow);
        choices.addView(voices);
        choices.addView(three(new int[]{R.string.voiceover_text_slow, R.string.voiceover_text_speed_normal, R.string.voiceover_text_fast},
                new float[]{0.8f, 1f, 1.25f}, speed, v -> speed = v));
        choices.addView(three(new int[]{R.string.voiceover_text_lower, R.string.voiceover_text_pitch_normal, R.string.voiceover_text_higher},
                new float[]{0.8f, 1f, 1.25f}, pitch, v -> pitch = v));
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        under.topMargin = dp(6);
        root.addView(choices, under);

        dialog = StudioDialog.builder(a).kind(DialogKind.WORDS)
                .setTitle(was != null ? R.string.voiceover_text_change_title : R.string.voiceover_text_title)
                .setMessage(was != null ? R.string.voiceover_text_change_message : R.string.voiceover_text_message)
                .setView(root)
                .setPositiveButton(was != null ? R.string.voiceover_text_change : R.string.voiceover_text_make, null)
                .setNegativeButton(R.string.voiceover_text_cancel, null)
                .setNeutralButton(R.string.voiceover_text_listen, null)
                .setOnDismissListener(d -> closed())
                .show();
        // The kit's buttons close the pop-up; these two keep it.
        button(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> make());
        button(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> { if (speaking) quiet(); else listen(); });
        TextToSpeech[] mine = new TextToSpeech[1];
        mine[0] = new TextToSpeech(a.getApplicationContext(), status -> main.post(() -> {
            if (status != TextToSpeech.SUCCESS || !dialog.isShowing()) { mine[0].shutdown(); return; }
            tts = mine[0];
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String u) { }
                @Override public void onDone(String u) { main.post(() -> said(u)); }
                @Override @SuppressWarnings("deprecation") public void onError(String u) { main.post(() -> said(u)); }
            });
            new Thread(() -> {   // asking an engine for its voices can take a moment
                List<TextVoiceover.Voice> found = TextVoiceover.voices(mine[0], a.getString(R.string.voiceover_text_voice));
                main.post(() -> showVoices(found));
            }, "voiceover-voices").start();
        }));
    }

    private void showVoices(List<TextVoiceover.Voice> found) {
        if (!dialog.isShowing() || found.size() < 2) return;   // one voice is no choice
        boolean known = false;
        for (TextVoiceover.Voice v : found) known |= v.name.equals(voice);
        if (!known) voice = found.get(0).name;
        for (TextVoiceover.Voice v : found) {
            TextView chip = ObjectDrawer.Kit.chip(a, v.label);
            String hover = a.getString(R.string.voiceover_text_voice_hover, v.label);
            TooltipCompat.setTooltipText(chip, hover);
            chip.setContentDescription(hover);
            chip.setTag(v.name);
            chip.setOnClickListener(x -> {
                voice = v.name;
                light(voiceChips, chip);
                listen();
            });
            voiceChips.add(chip);
            voiceRow.addView(chip, ObjectDrawer.Kit.chipLp(a));
            if (v.name.equals(voice)) light(voiceChips, chip);
        }
    }

    private interface Pick { void to(float value); }

    private LinearLayout three(int[] labels, float[] values, float now, Pick pick) {
        LinearLayout row = row();
        List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            final float value = values[i];
            TextView chip = ObjectDrawer.Kit.chip(a, a.getString(labels[i]));
            chip.setContentDescription(a.getString(labels[i]));
            chips.add(chip);
            chip.setOnClickListener(v -> {
                pick.to(value);
                light(chips, chip);
                if (speaking) listen();
            });
            row.addView(chip, ObjectDrawer.Kit.chipLp(a));
            if (Math.abs(value - now) < 0.01f) light(chips, chip);
        }
        return row;
    }

    private static void light(List<TextView> chips, TextView on) {
        for (TextView c : chips) {
            ObjectDrawer.Kit.setChipOn(c, c == on, Studio.ARMED);
            c.setSelected(c == on);
        }
    }

    /** The first sentence or two as it would sound; with nothing typed yet, a sentence of its own. */
    private void listen() {
        if (tts == null || making) {
            if (tts == null) JoyToast.warn(a, R.string.voiceover_text_no_voice, Toast.LENGTH_LONG).show();
            return;
        }
        List<String> first = SpeechChunks.split(words.getText().toString(), 220);
        try {
            TextVoiceover.pickOfflineVoice(tts, voice);
        } catch (TextVoiceover.Failed e) {
            JoyToast.warn(a, R.string.voiceover_text_no_voice, Toast.LENGTH_LONG).show();
            return;
        }
        tts.setSpeechRate(TextVoiceover.clamp(speed));
        tts.setPitch(TextVoiceover.clamp(pitch));
        String id = "listen" + System.nanoTime();
        lastSaid = id;
        speaking = tts.speak(first.isEmpty() ? a.getString(R.string.voiceover_text_sample) : first.get(0), TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS;
        listenLabel();
    }

    private String lastSaid = "";

    private void said(String id) {
        if (!lastSaid.equals(id)) return;   // an earlier one, cut short by this one
        speaking = false;
        listenLabel();
    }

    private void quiet() {
        if (tts != null) tts.stop();
        speaking = false;
        listenLabel();
    }

    private void listenLabel() {
        Button b = dialog.isShowing() ? button(AlertDialog.BUTTON_NEUTRAL) : null;
        if (b != null) b.setText(speaking ? R.string.voiceover_text_stop : R.string.voiceover_text_listen);
    }

    private void make() {
        String text = words.getText().toString().trim();
        if (text.isEmpty()) { JoyToast.warn(a, R.string.voiceover_text_no_words, Toast.LENGTH_SHORT).show(); return; }
        if (text.length() > MAX_CHARS) { JoyToast.warn(a, R.string.voiceover_text_too_long, Toast.LENGTH_LONG).show(); return; }
        if (making) return;
        quiet();
        making = true;
        busy(true);
        final SpokenNote ask = new SpokenNote(text, voice, speed, pitch);
        final TextVoiceover.Watch watch = new TextVoiceover.Watch() {
            @Override public void piece(int now, int of) {
                main.post(() -> {
                    if (making && dialog.isShowing()) dialog.setMessage(of == 1 ? a.getString(R.string.voiceover_text_working)
                            : a.getString(R.string.voiceover_text_working_of, now, of));
                });
            }
            @Override public boolean stopped() { return stop; }
        };
        new Thread(() -> {
            try {
                TextVoiceover.Made m = TextVoiceover.make(a.getApplicationContext(), ask, dir, watch);
                main.post(() -> {
                    making = false;
                    if (stop || a.isFinishing() || a.isDestroyed()) { m.file.delete(); return; }
                    SharedPreferences.Editor e = prefs.edit().putString(VOICE, voice).putFloat(SPEED, speed).putFloat(PITCH, pitch);
                    if (was == null) e.remove(DRAFT);
                    e.apply();
                    words.setText("");   // no draft of what is on the timeline now
                    dialog.dismiss();
                    done.made(m, SpeechChunks.label(text, 32));
                });
            } catch (IOException e) {
                TextVoiceover.Reason r = e instanceof TextVoiceover.Failed ? ((TextVoiceover.Failed) e).reason : TextVoiceover.Reason.FAILED;
                main.post(() -> {
                    making = false;
                    if (stop || r == TextVoiceover.Reason.STOPPED || a.isFinishing() || !dialog.isShowing()) return;
                    busy(false);
                    JoyToast.warn(a, r == TextVoiceover.Reason.NO_VOICE ? R.string.voiceover_text_no_voice
                            : r == TextVoiceover.Reason.NO_WORDS ? R.string.voiceover_text_no_words
                            : R.string.voiceover_text_failed, Toast.LENGTH_LONG).show();
                });
            }
        }, "voiceover-from-text").start();
    }

    /** While it is made only Cancel is there to press. */
    private void busy(boolean on) {
        words.setEnabled(!on);
        choices.setVisibility(on ? android.view.View.GONE : android.view.View.VISIBLE);
        for (int b : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL}) {
            button(b).setEnabled(!on);
            button(b).setAlpha(on ? 0.4f : 1f);
        }
        dialog.setMessage(a.getString(on ? R.string.voiceover_text_working
                : was != null ? R.string.voiceover_text_change_message : R.string.voiceover_text_message));
    }

    private void closed() {
        stop = making;
        if (was == null && (making || words.length() > 0)) prefs.edit().putString(DRAFT, words.getText().toString()).apply();
        else if (was == null) prefs.edit().remove(DRAFT).apply();
        if (tts != null) tts.shutdown();
        tts = null;
    }

    private Button button(int which) { return dialog.getButton(which); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private int dp(float v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }
}
