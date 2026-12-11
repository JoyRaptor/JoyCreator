package com.fadcam.ui.capture.prompter;

import android.os.Handler;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.R;

/**
 * DOC-1g: rolling the words. A take that begins (or Rehearse) rolls them after a 3-2-1 drawn over the words, unless the
 * countdown is turned off in the look sheet; Rehearse rolls them with nothing recording and, when it stops, goes back to
 * where it began so the real take starts there. The sums are {@link PrompterTake}'s.
 */
final class PrompterCues {

    private static final String TAG = "Prompter";

    private final PrompterView words;
    private final PrompterControls controls;
    private final PrompterPrefs prefs;
    private final PrompterTake take;
    private final Handler main;
    private final Runnable changed;
    private final Runnable tick = this::tick;

    PrompterCues(@NonNull PrompterView words, @NonNull PrompterControls controls, @NonNull PrompterPrefs prefs,
                 @NonNull PrompterTake take, @NonNull Handler main, @NonNull Runnable changed) {
        this.words = words;
        this.controls = controls;
        this.prefs = prefs;
        this.take = take;
        this.main = main;
        this.changed = changed;
    }

    /** Roll the words: after the 3-2-1 when it is on, else at once. */
    void roll() {
        words.play(false);
        if (prefs.countdown()) {
            take.count(SystemClock.uptimeMillis());
            FLog.i(TAG, "countdown starts");
            tick();
        } else {
            FLog.i(TAG, "rolling (no countdown)");
            words.play(true);
        }
    }

    private void tick() {
        main.removeCallbacks(tick);
        long now = SystemClock.uptimeMillis();
        int n = take.showing(now);
        if (n < 0) return;
        words.setCountdown(Math.max(0, n));
        if (n == 0) {
            FLog.i(TAG, "countdown done, rolling");
            words.play(true);
            return;
        }
        FLog.i(TAG, "countdown " + n);
        main.postDelayed(tick, take.untilNext(now));
    }

    void stopCount() {
        main.removeCallbacks(tick);
        take.cancelCount();
        words.setCountdown(0);
    }

    /** The Rehearse button: start (not during a take, and only with words to run) or stop. */
    void toggleRehearse() {
        if (take.rehearsing()) {
            endRehearsal();
            return;
        }
        if (take.live() || !words.hasScript()) return;
        take.rehearse(words.progress());
        FLog.i(TAG, "rehearse on from " + words.progress());
        controls.setRehearsing(true);
        words.setBadge(words.getContext().getString(R.string.capture_prompter_rehearsing));
        roll();
    }

    /** Rehearsal over: stop and go back to where it began. */
    void endRehearsal() {
        stopCount();
        if (words.motion().running) words.play(false);
        float from = take.stopRehearsing();
        words.goTo(from);
        controls.setRehearsing(false);
        words.setBadge(null);
        FLog.i(TAG, "rehearse off, back to " + from);
        changed.run();
    }

    /** Leaving or hiding: no count, no rehearsal, the words still. */
    void stopRunning() {
        stopCount();
        if (take.rehearsing()) endRehearsal();
        if (words.motion().running) words.play(false);
    }
}
