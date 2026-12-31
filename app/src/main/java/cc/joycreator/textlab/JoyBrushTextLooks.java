package cc.joycreator.textlab;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import cc.joycreator.joybrush.android.text.JbTextLooks;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import kotlin.jvm.functions.Function2;

/**
 * JB-TEXT (W1-P037): the app's side of JoyBrush's Text tool. Nothing new is drawn here: the looks come from
 * {@link TextLookShelf} (built-in, installed packs, the person's own), shown as {@link LookChipRow} picture chips with
 * {@link TextLabPreviews} sheets (the same chips, and the same cached pictures, as the TextLab room), and the words are
 * drawn by TextLab's engine through {@link StudioTextLab#renderBlocking}, the path Studio titles take: see-through
 * letters with the look's finish, at the look's settled moment ({@link LookExport#PICTURE_AT}), the light held still.
 * Installed once at start-up ({@code FadCamApplication}).
 */
public final class JoyBrushTextLooks implements JbTextLooks.Host {

    private static final String TAG = "TextLab";
    /** One renderer for JoyBrush's pictures, kept apart from every Studio title's. */
    private static final String RENDER_KEY = "joybrush:text";
    /**
     * How long Place waits for TextLab's picture. The pop-up says "Drawing…" all along and its Cancel gives up at once.
     * On a phone with no graphics chip to speak of the picture takes 5 to 10 s alone, but over a minute under the open
     * pop-up, whose moving parts share the processor with it: at 30 s one press after the other was given up on (12-30).
     */
    static final long PICTURE_WAIT_MS = 180_000;
    /** {@link LookQuiet}: the pop-up's little pictures wait while the one asked for is drawn; they nearly doubled its time. */
    private static final String DRAWING = "joybrush";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Every look a picker has offered, by key (render draws the one picked without reading it again). */
    private final Map<String, TextLookShelf.Item> offered = new ConcurrentHashMap<>();

    private JoyBrushTextLooks() { }

    public static void install() { JbTextLooks.install(new JoyBrushTextLooks()); }

    @NonNull
    @Override
    public View picker(@NonNull Context context, @NonNull String sample, @Nullable String inUse,
                       @NonNull Function1<? super String, Unit> onPick) {
        LookChipRow row = new LookChipRow(context);
        List<TextLookShelf.Item> shelf = new ArrayList<>(TextLookShelf.builtIn(context));
        show(row, shelf, inUse, onPick);
        Context app = context.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            List<TextLookShelf.Item> mine = TextLookShelf.inFolder(app);
            if (mine.isEmpty()) return;
            main.post(() -> {
                if (!row.isAttachedToWindow()) return;
                String chosen = row.chosen() >= 0 && row.chosen() < shelf.size() ? shelf.get(row.chosen()).key : null;
                shelf.addAll(mine);
                show(row, shelf, inUse, onPick);
                for (int i = 0; i < shelf.size(); i++) if (shelf.get(i).key.equals(chosen)) row.choose(i);
            });
        });
        return row;
    }

    @Override
    public void still(@NonNull View picker) { ((LookChipRow) picker).holdStill(); }

    private void show(@NonNull LookChipRow row, @NonNull List<TextLookShelf.Item> shelf, @Nullable String inUse,
                      @NonNull Function1<? super String, Unit> onPick) {
        List<LookChipRow.Chip> chips = new ArrayList<>();
        for (TextLookShelf.Item it : shelf) {
            chips.add(new LookChipRow.Chip(it.name).showing(it.look));
            offered.put(it.key, it);
        }
        row.setChips(chips);
        row.setOnPick(i -> onPick.invoke(i >= 0 && i < shelf.size() ? shelf.get(i).key : null));
        if (row.chosen() >= 0) return;
        if (inUse != null) {
            // a look of the person's own comes with the folder's: no chip is marked until then
            for (int i = 0; i < shelf.size(); i++) if (shelf.get(i).key.equals(inUse)) {
                row.choose(i);
                row.scrollToPosition(i);
                return;
            }
        } else if (!shelf.isEmpty()) {
            row.choose(0);
            onPick.invoke(shelf.get(0).key);
        }
    }

    @Override
    public void render(@NonNull Context context, @NonNull String lookKey, @NonNull String words, double letterPx,
                       @NonNull Function0<Boolean> wanted, @NonNull Function2<? super Bitmap, ? super Double, Unit> done) {
        TextLookShelf.Item item = offered.get(lookKey);
        Context app = context.getApplicationContext();
        worker.execute(() -> {
            Bitmap picture = null;
            double em = letterPx;
            LookQuiet.hold(DRAWING, true);
            try {
                JSONObject look = item != null ? item.look : TextLookShelf.load(app, lookKey);
                if (look != null) {
                    TitleLook t = TitleLook.of(lookKey, item != null ? item.name : lookKey, look.toString());
                    t.light = TitleLook.STILL;
                    StudioTextLab.Frame f = StudioTextLab.get(app).renderBlocking(RENDER_KEY, t, words,
                            t.settledMs(words, Math.round(LookExport.PICTURE_AT * 1000)), letterPx, PICTURE_WAIT_MS, () -> !wanted.invoke());
                    if (f != null) {
                        picture = f.bitmap;
                        em = f.em;
                    }
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "JoyBrush text not drawn", e);
                picture = null;
            } finally {
                LookQuiet.hold(DRAWING, false);
            }
            Bitmap result = picture;
            double drawnEm = em > 0 ? em : letterPx;
            main.post(() -> done.invoke(result, drawnEm));
        });
    }

    @Nullable
    @Override
    public double[] room(@NonNull String lookKey) {
        TextLookShelf.Item item = offered.get(lookKey);
        return item == null ? null : TextLabRenderer.margins(item.look);
    }

    /**
     * W1-P037 ink as letters: the selected paint dressed in the look as the letters (TX-k, {@link TlInk}). The marks
     * are drawn their own height: a first picture at a guessed letter size says how tall the look drew them, and a
     * second corrects it when it is off; whatever is left over (a size past {@link StudioTextLab#CAP}) is scaled.
     */
    @Override
    public void dressInk(@NonNull Context context, @NonNull String lookKey, @NonNull Bitmap ink,
                         @NonNull Function0<Boolean> wanted, @NonNull Function1<? super JbTextLooks.Dressed, Unit> done) {
        TextLookShelf.Item item = offered.get(lookKey);
        Context app = context.getApplicationContext();
        worker.execute(() -> {
            JbTextLooks.Dressed dressed = null;
            LookQuiet.hold(DRAWING, true);
            try {
                dressed = dress(app, item, lookKey, ink, () -> !wanted.invoke());
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "JoyBrush drawing not dressed", e);
            } finally {
                LookQuiet.hold(DRAWING, false);
            }
            // ink is not recycled here: a picture given up on may still be read on the GL thread
            JbTextLooks.Dressed result = dressed;
            main.post(() -> done.invoke(result));
        });
    }

    @Nullable
    private static JbTextLooks.Dressed dress(@NonNull Context app, @Nullable TextLookShelf.Item item,
                                             @NonNull String lookKey, @NonNull Bitmap ink,
                                             @NonNull BooleanSupplier cancelled) throws Exception {
        int w = ink.getWidth(), h = ink.getHeight();
        int[] px = new int[w * h];
        ink.getPixels(px, 0, w, 0, 0, w, h);
        int[] marks = TlInk.marks(TlInk.coverage(px, w, h), w, h);
        if (marks == null) return null;
        JSONObject look = item != null ? item.look : TextLookShelf.load(app, lookKey);
        if (look == null) return null;
        TitleLook t = TitleLook.of(lookKey, item != null ? item.name : lookKey, look.toString());
        t.light = TitleLook.STILL;
        StudioTextLab lab = StudioTextLab.get(app);
        long at = Math.round(LookExport.PICTURE_AT * 1000);
        double em = marks[3] / 0.7;   // most faces' capitals are about 0.7 em: the marks are drawn that tall
        StudioTextLab.Frame f = lab.renderInkBlocking(INK_KEY, t, ink, at, em, PICTURE_WAIT_MS, cancelled);
        if (f == null || f.inkBox == null) return null;
        if (f.inkBox[3] > 0 && Math.abs(f.inkBox[3] - marks[3]) > Math.max(2, marks[3] * 0.02)) {
            double better = f.em * marks[3] / f.inkBox[3];
            StudioTextLab.Frame g = lab.renderInkBlocking(INK_KEY, t, ink, at, better, PICTURE_WAIT_MS, cancelled);
            if (g != null && g.inkBox != null) {
                f.bitmap.recycle();
                f = g;
            }
        }
        double[] place = TlInk.place(marks, f.inkBox);
        if (place == null) { f.bitmap.recycle(); return null; }
        Bitmap picture = f.bitmap;
        if (Math.abs(place[0] - 1) > 0.01) {
            int sw = Math.max(1, (int) Math.round(picture.getWidth() * place[0]));
            int sh = Math.max(1, (int) Math.round(picture.getHeight() * place[0]));
            Bitmap scaled = Bitmap.createScaledBitmap(picture, sw, sh, true);
            if (scaled != picture) picture.recycle();
            picture = scaled;
        }
        // only what lies near the marks: a look's far-flung extras would be too large to put down (Note 9 run 108)
        double s = place[0];
        int[] keep = TlInk.keep(picture.getWidth(), picture.getHeight(),
                new double[]{f.inkBox[0] * s, f.inkBox[1] * s, f.inkBox[2] * s, f.inkBox[3] * s});
        if (keep == null) { picture.recycle(); return null; }
        if (keep[2] < picture.getWidth() || keep[3] < picture.getHeight()) {
            Bitmap cut = Bitmap.createBitmap(picture, keep[0], keep[1], keep[2], keep[3]);
            if (cut != picture) picture.recycle();
            picture = cut;
        }
        return new JbTextLooks.Dressed(picture, (int) Math.round(place[1] + keep[0]), (int) Math.round(place[2] + keep[1]));
    }

    /** One renderer for dressed drawings, apart from the words' (its drawing stays set between the two pictures). */
    private static final String INK_KEY = "joybrush:ink";
}
