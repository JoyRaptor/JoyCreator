package com.fadcam.ui.capture.prompter;

/**
 * DOC-1e: what a key does to the teleprompter. Bluetooth page-turners, clickers and keyboards send ordinary keys; this
 * is the whole map, in one place (pure Java, PC-tested in tools/capture-tests). Key codes are Android's
 * {@code KeyEvent.KEYCODE_*} values, copied so the map runs without Android.
 *
 * <ul>
 *   <li>Faster / slower: volume up / down (selfie-stick clickers), right / left arrow, media fast-forward / rewind.</li>
 *   <li>Ahead / back half a window: page down / up, down / up arrow, media next / previous (page-turner remotes).</li>
 *   <li>Start or stop: media play-pause, headset button, space, enter, D-pad centre; media play and pause alone.</li>
 *   <li>Back to the top: Home.</li>
 * </ul>
 * Every mapped key is taken whole (down and up) while the teleprompter shows, so volume keys never also change volume.
 */
public final class PrompterKeys {

    private PrompterKeys() {}

    public enum Act { NONE, FASTER, SLOWER, AHEAD, BACK, PLAY_PAUSE, PLAY, PAUSE, TOP }

    // android.view.KeyEvent codes
    static final int DPAD_UP = 19, DPAD_DOWN = 20, DPAD_LEFT = 21, DPAD_RIGHT = 22, DPAD_CENTER = 23;
    static final int VOLUME_UP = 24, VOLUME_DOWN = 25, SPACE = 62, ENTER = 66, HEADSETHOOK = 79;
    static final int MEDIA_PLAY_PAUSE = 85, MEDIA_NEXT = 87, MEDIA_PREVIOUS = 88, MEDIA_REWIND = 89, MEDIA_FAST_FORWARD = 90;
    static final int PAGE_UP = 92, PAGE_DOWN = 93, MOVE_HOME = 122, MEDIA_PLAY = 126, MEDIA_PAUSE = 127, NUMPAD_ENTER = 160;

    public static Act of(int keyCode) {
        switch (keyCode) {
            case VOLUME_UP: case DPAD_RIGHT: case MEDIA_FAST_FORWARD: return Act.FASTER;
            case VOLUME_DOWN: case DPAD_LEFT: case MEDIA_REWIND: return Act.SLOWER;
            case PAGE_DOWN: case DPAD_DOWN: case MEDIA_NEXT: return Act.AHEAD;
            case PAGE_UP: case DPAD_UP: case MEDIA_PREVIOUS: return Act.BACK;
            case MEDIA_PLAY_PAUSE: case HEADSETHOOK: case SPACE: case ENTER: case DPAD_CENTER: case NUMPAD_ENTER:
                return Act.PLAY_PAUSE;
            case MEDIA_PLAY: return Act.PLAY;
            case MEDIA_PAUSE: return Act.PAUSE;
            case MOVE_HOME: return Act.TOP;
            default: return Act.NONE;
        }
    }

    /** A held key repeats only for the stepping acts; a held play key must not flicker start-stop-start. */
    public static boolean repeats(Act a) {
        return a == Act.FASTER || a == Act.SLOWER || a == Act.AHEAD || a == Act.BACK;
    }
}
