package com.fadcam.fadrec.encoding;

/**
 * The webcam file of a dual-stream recording splits whenever the screen file splits (SHELL-54), so part N
 * of one always has a part N of the other and the editor can offer them as a pair. Plain Java (JVM
 * harness {@code tools/jvm-harness/run-dualstream.sh}).
 */
public final class WebcamSegments {

    private WebcamSegments() {}

    /** The webcam file's name beside this screen file; {@code readable} names are the Joy Creator folder's. */
    public static String siblingName(String screenFileName, boolean readable) {
        int dot = screenFileName.lastIndexOf('.');
        String base = dot > 0 ? screenFileName.substring(0, dot) : screenFileName;
        String ending = dot > 0 ? screenFileName.substring(dot) : ".mp4";
        return base + (readable ? " webcam" : "_webcam") + ending;
    }

    /**
     * A changeover that waits for a key frame: a new file has to begin with a whole picture. Asked from
     * the screen recorder's thread, taken on the webcam encoder's.
     */
    public static final class Switch<T> {
        private T next;

        /** Asks to change over; returns an earlier request that never happened (to be closed), or null. */
        public synchronized T ask(T target) {
            T overtaken = next;
            next = target;
            return overtaken;
        }

        public synchronized boolean waiting() {
            return next != null;
        }

        /** The new target if this picture is the place to change over, else null. */
        public synchronized T takeAt(boolean keyFrame) {
            if (!keyFrame) return null;
            return drop();
        }

        /** Forgets a request that has not happened and returns it, or null. */
        public synchronized T drop() {
            T t = next;
            next = null;
            return t;
        }
    }
}
