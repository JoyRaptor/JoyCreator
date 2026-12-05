package cc.joycreator.avatar.studio;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;

import cc.joycreator.avatar.draw.OffscreenCharacterGl;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.solve.BitmapPics;
import cc.joycreator.avatar.solve.CharacterSolver;
import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.solve.SolveOut;
import cc.joycreator.avatar.ui.SignalMap;

import org.json.JSONObject;

import java.util.Map;

/**
 * The real {@link CharacterPoser}: the pilot's solver ({@link CharacterSolver}, X2) poses the character from the take's
 * signals, and its GPU drawing ({@code CharacterGl}, X3, through {@link OffscreenCharacterGl}) paints it, the same two
 * the room's stage uses, so a character moves in Studio's preview and export exactly as it does in the room.
 *
 * <p>The solver's springs run on the item's own time: the step is the time since the last frame (capped), and going
 * back in time starts them again ({@link #rewind}), so a replay from the start is the same in preview and export. If
 * this phone's GPU cannot give a drawing surface, the standing stand-in ({@link RestPoser}) draws instead, as the room
 * falls back to its stand-in.</p>
 */
public final class SolverPoser implements CharacterPoser {
    private static final String TAG = "SolverPoser";
    /** The drawing's longest side in pixels at most (Studio's character boxes are seldom larger on screen or in export). */
    static final int MAX_SIDE = 1024;
    /** The longest step the springs take in one go (a seek or a stall does not fling the character). */
    private static final double MAX_DT = 0.1;

    private final CharacterDoc doc;
    private final CharacterPictures pictures;
    private final RestPoser stand;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final float scale;
    private final double breathRate;
    private final boolean breathes;
    private BitmapPics pics;
    private CharacterSolver solver;
    private OffscreenCharacterGl gl;
    private boolean broken;
    private int failures;                   // GPU drawings that failed; a rewind tries again until the last one (Codex X6 C14)
    private static final int MAX_FAILURES = 3;
    private double lastT = Double.NaN;
    private Bitmap last;                    // the picture of lastT (OffscreenCharacterGl's own, reused on the next draw)
    private volatile java.util.Map<String, double[]> tips = java.util.Collections.emptyMap();
    private volatile double[] rootM;

    public SolverPoser(CharacterDoc doc, CharacterPictures pictures) {
        this.doc = doc;
        this.pictures = pictures;
        this.stand = new RestPoser(doc, pictures);
        this.scale = Math.min(1f, MAX_SIDE / (float) Math.max(1, Math.max(doc.w, doc.h)));
        JSONObject set = doc.json.optJSONObject("settings");
        breathes = set == null || set.optBoolean("breathe", true);
        breathRate = set == null ? 0.28 : set.optDouble("breathRate", 0.28);
    }

    /**
     * The box the character fills at rest, in its own drawing space (the room's {@code boxOf} of its first solve): what a scene sizes
     * and stands the character by. Null when it cannot be solved here (the whole drawing is then used).
     */
    public static double[] restBox(CharacterDoc doc, CharacterPictures pictures) {
        try {
            BitmapPics pics = BitmapPics.read(doc.json, (id, src) -> pictures.get(id));
            CharacterSolver.Opt opt = new CharacterSolver.Opt();
            opt.live = true;
            opt.dt = 1 / 60.0;
            SolveOut out = new CharacterSolver(doc.json, pics).eval(new Signals(), opt);
            double x0 = 1e18, y0 = 1e18, x1 = -1e18, y1 = -1e18;
            for (cc.joycreator.avatar.solve.Item it : out.items) {
                if (it.ghost || it.v == null) continue;
                for (int i = 0; i + 1 < it.v.length; i += 2) {
                    x0 = Math.min(x0, it.v[i]);
                    x1 = Math.max(x1, it.v[i]);
                    y0 = Math.min(y0, it.v[i + 1]);
                    y1 = Math.max(y1, it.v[i + 1]);
                }
            }
            return x0 > x1 ? null : new double[]{x0, y0, x1, y1};
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    @Override
    public synchronized void draw(Canvas c, Map<String, Object> signals, double seconds) {
        if (broken) {
            stand.draw(c, signals, seconds);
            return;
        }
        try {
            ensureSolver();
            if (gl == null) {
                gl = new OffscreenCharacterGl(Math.max(1, Math.round(doc.w * scale)), Math.max(1, Math.round(doc.h * scale)));
            }
            // the same moment again (a redraw while paused, the preview's picture made twice, a little player jitter
            // back): the same picture, the springs not stepped again, so a paused preview stays what the export draws (X6 M4)
            if (last != null && !last.isRecycled() && !Double.isNaN(lastT) && seconds <= lastT) {
                c.drawBitmap(last, new Rect(0, 0, gl.width(), gl.height()), new RectF(0, 0, doc.w, doc.h), paint);
                return;
            }
            SolveOut out = solve(signals, seconds);
            Bitmap b = gl.draw(out, pics, scale);
            last = b;
            c.drawBitmap(b, new Rect(0, 0, gl.width(), gl.height()), new RectF(0, 0, doc.w, doc.h), paint);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "the GPU drawing could not run here; the standing picture draws instead", e);
            broken = true;
            failures++;
            releaseGl();
            stand.draw(c, signals, seconds);
        }
    }

    @Override
    public synchronized void settle(Map<String, Object> signals, double seconds) {
        if (broken || (!Double.isNaN(lastT) && seconds <= lastT)) return;
        try {
            ensureSolver();
            solve(signals, seconds);
            last = null;   // the kept picture is no longer of lastT
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "the character could not be stepped here", e);
        }
    }

    private void ensureSolver() {
        if (solver == null) {
            pics = BitmapPics.read(doc.json, (id, src) -> pictures.get(id));
            solver = new CharacterSolver(doc.json, pics);
        }
    }

    /** One step of the springs to {@code seconds} (the time since the last step, capped). */
    private SolveOut solve(Map<String, Object> signals, double seconds) {
        double dt = Double.isNaN(lastT) ? 1 / 30.0 : Math.min(MAX_DT, seconds - lastT);
        lastT = seconds;
        Signals s = SignalMap.toSignals(signals == null ? java.util.Collections.emptyMap() : signals, seconds,
            breathes ? Math.sin(seconds * 2 * Math.PI * breathRate) : 0);
        CharacterSolver.Opt opt = new CharacterSolver.Opt();
        opt.live = true;
        opt.dt = dt;
        SolveOut out = solver.eval(s, opt);
        tips = new java.util.HashMap<>(s.tips);
        rootM = out.rootM;
        return out;
    }

    /** Where each hand ("L", "R") was drawn on the last frame, character pixels (a finger on a hand takes it there). */
    public java.util.Map<String, double[]> tips() {
        return tips;
    }

    /** Stage coordinates back to the character's own (a turned-round character mirrored back), from the last frame. */
    public double[] toInner(double[] p) {
        double[] m = rootM;
        return m == null ? p : cc.joycreator.avatar.solve.Mat.ap(cc.joycreator.avatar.solve.Mat.inv(m), p[0], p[1]);
    }

    @Override
    public synchronized void rewind() {
        // springs and fades back to the start; the meshes and distance fields made from the pictures are kept (X6 M5)
        if (solver != null) solver.restart();
        lastT = Double.NaN;
        last = null;
        if (broken && failures < MAX_FAILURES) broken = false;   // a passing GPU fault does not leave it standing for good (Codex X6 C14)
    }

    @Override
    public synchronized void release() {
        releaseGl();
        solver = null;
        pics = null;
        pictures.release();
    }

    private void releaseGl() {
        last = null;
        if (gl != null) {
            try {
                gl.release();
            } catch (RuntimeException ignored) {
            }
            gl = null;
        }
    }
}
