package cc.joycreator.portal;

/** The small choices about copies and pictures, without Android. Nothing here logs or keeps a clip. */
final class PortalCopyRules {

    /** The label on everything Portal itself puts on the clipboard. */
    static final String OWN_LABEL = "Joy Portal";

    enum Kind { TEXT, PICTURE, SECRET, EMPTY, OWN, SEEN }

    private PortalCopyRules() { }

    /**
     * What to do with what is on the clipboard. A secret one is never read. When Portal looks by itself it also leaves
     * out what it put there, and what it has already added ({@code stamp}: when it was copied, 0 if unknown).
     */
    static Kind sort(boolean secret, String label, boolean picture, boolean text, long stamp, long last,
                     boolean byItself) {
        if (secret) return Kind.SECRET;
        if (byItself && OWN_LABEL.equals(label)) return Kind.OWN;
        if (byItself && stamp != 0 && stamp == last) return Kind.SEEN;
        return picture ? Kind.PICTURE : text ? Kind.TEXT : Kind.EMPTY;
    }

    /** The middle of a picture in the screen's shape: {x, y, width, height}. */
    static int[] crop(int width, int height, int screenWidth, int screenHeight) {
        int w = width, h = height;
        if ((long) width * screenHeight > (long) height * screenWidth) {
            w = Math.max(1, (int) ((long) height * screenWidth / screenHeight));
        } else {
            h = Math.max(1, (int) ((long) width * screenHeight / screenWidth));
        }
        return new int[]{(width - w) / 2, (height - h) / 2, w, h};
    }
}
