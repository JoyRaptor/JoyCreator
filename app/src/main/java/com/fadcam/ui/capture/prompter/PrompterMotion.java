package com.fadcam.ui.capture.prompter;

/**
 * DOC-1e/1q: where the script is and how it moves (pure Java, PC-tested in tools/capture-tests). The view feeds it
 * frames, finger moves and keys; it never touches Android.
 *
 * <p>{@link #lps} is the speed setting (the strip's knob); {@link #running} whether auto-scroll is on. The text actually
 * moves at {@code now}, which eases toward the setting, so play starts smoothly and a fling keeps going at the finger's
 * speed and settles to the speed it set (owner's addition 12-10: "that speed becomes the speed bar's setting").</p>
 */
public final class PrompterMotion {

    /** Document y at the top of the window, px. */
    public float scroll;
    /** The speed setting, lines a second (signed). */
    public float lps;
    public boolean running;
    private float now;
    private boolean held;

    /** A finger is on the words: nothing moves by itself until it lets go. */
    public void hold(boolean on) {
        held = on;
        if (on) now = 0f;
    }

    public boolean held() {
        return held;
    }

    /** The finger moved the words by {@code px} (reading on positive). */
    public void dragBy(float px, float max) {
        scroll = clampScroll(scroll + px, max);
    }

    /**
     * The finger let go at {@code pxPerSec} (reading on positive): a fling sets the speed and runs on, starting at the
     * finger's own speed; a slow let-go is just a drag. Returns true for a fling.
     */
    public boolean fling(float pxPerSec, float linePx) {
        held = false;
        float set = PrompterSpeed.fromFling(pxPerSec, linePx);
        if (set == 0f) return false;
        lps = set;
        running = true;
        now = Math.max(-4f * PrompterSpeed.MAX_LPS, Math.min(4f * PrompterSpeed.MAX_LPS, pxPerSec / linePx));
        return true;
    }

    /** Move on by {@code dt} seconds. Returns true while anything is still moving (ask for another frame). */
    public boolean tick(float dt, float linePx, float max) {
        if (held) return false;
        float target = running ? lps : 0f;
        if (dt <= 0f) return target != 0f || now != 0f;              // the first frame only starts the clock
        now = PrompterSpeed.ease(now, target, dt);
        if (now == 0f) return false;
        float was = scroll;
        scroll = clampScroll(scroll + now * linePx * dt, max);
        if (scroll == was && (scroll <= 0f || scroll >= max)) {     // at an end: rest there, keep the setting
            now = 0f;
            return false;
        }
        return true;
    }

    /** The speed actually moving the words now (lines a second). */
    public float moving() {
        return now;
    }

    public void playPause() {
        if (running) {
            running = false;
        } else {
            if (lps == 0f) lps = PrompterSpeed.START_LPS;
            running = true;
        }
    }

    public void play(boolean on) {
        if (on != running) playPause();
    }

    /** Faster (1) or slower (-1): a remote's press also starts the words when they were still. */
    public void step(int dir) {
        lps = PrompterSpeed.step(lps, dir);
        running = lps != 0f;
    }

    /** The strip's knob set a speed: the middle stops. */
    public void setSpeed(float set) {
        lps = PrompterSpeed.clamp(set);
        running = lps != 0f;
    }

    public void jump(float px, float max) {
        scroll = clampScroll(scroll + px, max);
        now = 0f;
    }

    public void toTop() {
        scroll = 0f;
        now = 0f;
    }

    public static float clampScroll(float y, float max) {
        return Math.max(0f, Math.min(Math.max(0f, max), y));
    }
}
