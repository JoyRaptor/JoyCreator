package com.fadcam.ui.faditor.motion;

import java.util.ArrayList;
import java.util.List;

/**
 * Which clip the picture on the screen belongs to (STU-looklag). The player's clock is ahead of the picture: on a slow machine by
 * seconds, over a cut. Each decoded frame is told with the time it will carry as a texture; here it gets its piece of the playlist, and
 * the renderer asks by the texture's time.
 *
 * <p>The frames come in the playlist's order. A frame belongs to the next piece when its time passes the piece's end or falls back.
 * After a cut a frame may count on its own file's clock, or on that of the piece before, running on past its end.</p>
 */
public final class ShownClip {
    /** A piece of the playlist: a clip has several when it loops. A still has no end, and no frame comes of it. */
    public record Piece(String clipId, long startUs, long endUs) {
        boolean still() { return endUs <= startUs; }
    }

    /** A second of film at 60 pictures a second. */
    private static final int MAX_PENDING = 64;
    private static final long NONE = Long.MIN_VALUE;
    /** Times rounded to milliseconds on the way. */
    private static final long ROUND_US = 500;
    /** A piece's first frame can lie a frame off its start. */
    private static final long FRAME_US = 50_000;
    /** The player tells its piece on another thread: a frame this long after it is of that piece at least. */
    static final long TOLD_MS = 300;
    /** The newest frame stands and no other came for this long: the next clip's first picture is not coming. */
    static final long GIVE_UP_MS = 700;
    /** The first frames this soon after a seek can still be from before it: their times begin no new piece. */
    static final long STALE_MS = 100;
    private static final int STALE_FRAMES = 2;
    /** Frames handed over and never shown. */
    static final long GIVE_UP_PENDING_MS = 5_000;

    private List<Piece> pieces = new ArrayList<>();
    /** The frames handed over last, in a ring: the time each will carry, and its piece. */
    private final long[] pendingNs = new long[MAX_PENDING];
    private final int[] pendingPiece = new int[MAX_PENDING];
    private int first, count;
    private int at = -1, player = -1;
    private long playerSinceMs, soughtMs, lastUs = NONE, shiftUs, lastFrameMs;
    private int sinceSeek;
    /** The texture asked for last and its clip: it can stand longer than its frame is kept in {@link #pending}. */
    private long askedNs = NONE;
    private String asked;

    public synchronized void film(List<Piece> film) {
        pieces = new ArrayList<>(film);
        seek(-1, 0);
    }

    /** The player was sent to this piece: what was decoded before says nothing any more. */
    public synchronized void seek(int piece, long nowMs) {
        count = 0;
        at = player = piece >= 0 && piece < pieces.size() ? piece : -1;
        playerSinceMs = soughtMs = nowMs;
        sinceSeek = 0;
        lastUs = NONE;
        shiftUs = 0;
        askedNs = NONE;
        asked = null;
    }

    /** The player has come into this piece by playing. */
    public synchronized void player(int piece, long nowMs) {
        if (piece < 0 || piece >= pieces.size() || piece == player) return;
        player = piece;
        playerSinceMs = nowMs;
        if (at < 0) at = piece;
    }

    /** A decoded frame is handed to the screen. */
    public synchronized void frame(long releaseNs, long timeUs, long nowMs) {
        lastFrameMs = nowMs;
        if (at < 0) return;
        boolean told = nowMs - playerSinceMs >= TOLD_MS;
        boolean stale = sinceSeek++ < STALE_FRAMES && nowMs - soughtMs < STALE_MS;
        if (pieces.get(at).still()) {
            enter(timeUs, NONE, Math.min(player + 1, pieces.size() - 1));
        } else if (lastUs != NONE) {
            long endUs = pieces.get(at).endUs + shiftUs;
            if (timeUs >= endUs - ROUND_US || timeUs < lastUs - ROUND_US) enter(timeUs, endUs, Math.min(player + 1, pieces.size() - 1));
        }
        if (told && at < player) {
            at = player;
            shiftUs = 0;
        }
        if (!stale) lastUs = timeUs;
        if (count == MAX_PENDING) {
            first = (first + 1) % MAX_PENDING;
            count--;
        }
        int slot = (first + count++) % MAX_PENDING;
        pendingNs[slot] = releaseNs;
        pendingPiece[slot] = at;
    }

    /** The first piece after this one that the frame can be the beginning of; one that lost all its frames is passed over. */
    private void enter(long timeUs, long endUs, int most) {
        for (int next = at + 1; next <= most; next++) {
            Piece p = pieces.get(next);
            if (p.still()) continue;
            long own = Math.abs(timeUs - p.startUs), on = endUs == NONE ? Long.MAX_VALUE : Math.abs(timeUs - endUs);
            long shift = on < own ? endUs - p.startUs : 0;
            if (timeUs - shift < p.startUs - FRAME_US || timeUs - shift >= p.endUs) continue;
            at = next;
            shiftUs = shift;
            return;
        }
    }

    /** The clip whose picture carries this time, or null when it is not known. */
    public synchronized String of(long textureNs) {
        if (textureNs == askedNs) return asked;
        for (int i = 0; i < count; i++) {
            int slot = (first + i) % MAX_PENDING;
            if (pendingNs[slot] != textureNs) continue;
            askedNs = textureNs;
            return asked = pieces.get(pendingPiece[slot]).clipId;
        }
        return null;
    }

    /** The clip whose look goes on: that of the picture, as long as the next clip's picture can still come. */
    public synchronized String look(String editorsClip, long textureNs, long nowMs) {
        String shown = of(textureNs);
        if (shown == null || shown.equals(editorsClip)) return editorsClip;
        boolean newest = pendingNs[(first + count - 1) % MAX_PENDING] == textureNs;
        return nowMs - lastFrameMs > (newest ? GIVE_UP_MS : GIVE_UP_PENDING_MS) ? editorsClip : shown;
    }
}
