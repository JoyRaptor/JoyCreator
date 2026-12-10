package cc.joycreator.textlab;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cc.joycreator.joybrush.android.text.JbTextLooks;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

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
     * How long Place waits for TextLab's picture. The pop-up says "Drawing…" all along; a look's first frame compiles
     * its shaders, which took past Studio's 5 s on the cloud emulator (P037, owed-checks run 48602538765: TIMED_OUT).
     */
    static final long PICTURE_WAIT_MS = 30_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Every look a picker has offered, by key (render draws the one picked without reading it again). */
    private final Map<String, TextLookShelf.Item> offered = new ConcurrentHashMap<>();

    private JoyBrushTextLooks() { }

    public static void install() { JbTextLooks.install(new JoyBrushTextLooks()); }

    @NonNull
    @Override
    public View picker(@NonNull Context context, @NonNull String sample, @NonNull Function1<? super String, Unit> onPick) {
        LookChipRow row = new LookChipRow(context);
        List<TextLookShelf.Item> shelf = new ArrayList<>(TextLookShelf.builtIn(context));
        show(context, row, shelf, onPick);
        Context app = context.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            List<TextLookShelf.Item> mine = TextLookShelf.inFolder(app);
            if (mine.isEmpty()) return;
            main.post(() -> {
                if (!row.isAttachedToWindow()) return;
                String chosen = row.chosen() >= 0 && row.chosen() < shelf.size() ? shelf.get(row.chosen()).key : null;
                shelf.addAll(mine);
                show(context, row, shelf, onPick);
                for (int i = 0; i < shelf.size(); i++) if (shelf.get(i).key.equals(chosen)) row.choose(i);
            });
        });
        return row;
    }

    private void show(@NonNull Context context, @NonNull LookChipRow row, @NonNull List<TextLookShelf.Item> shelf,
                      @NonNull Function1<? super String, Unit> onPick) {
        List<LookChipRow.Chip> chips = new ArrayList<>();
        for (TextLookShelf.Item it : shelf) {
            chips.add(new LookChipRow.Chip(it.name));
            offered.put(it.key, it);
        }
        row.setChips(chips);
        row.setOnPick(i -> onPick.invoke(i >= 0 && i < shelf.size() ? shelf.get(i).key : null));
        // the look's own sample words, as the TextLab room asks: the same cached pictures, not one sheet per typing
        for (int i = 0; i < shelf.size(); i++) {
            final int at = i;
            JSONObject l = shelf.get(i).look;
            TextLabPreviews.get(context).chip(l, l.optString("sample", "TEXT"), f -> row.setSheet(at, f));
        }
        if (row.chosen() < 0 && !shelf.isEmpty()) {
            row.choose(0);
            onPick.invoke(shelf.get(0).key);
        }
    }

    @Override
    public void render(@NonNull Context context, @NonNull String lookKey, @NonNull String words, double letterPx,
                       @NonNull Function1<? super Bitmap, Unit> done) {
        TextLookShelf.Item item = offered.get(lookKey);
        Context app = context.getApplicationContext();
        worker.execute(() -> {
            Bitmap picture = null;
            try {
                JSONObject look = item != null ? item.look : TextLookShelf.load(app, lookKey);
                if (look != null) {
                    TitleLook t = TitleLook.of(lookKey, item != null ? item.name : lookKey, look.toString());
                    t.light = TitleLook.STILL;
                    StudioTextLab.Frame f = StudioTextLab.get(app).renderBlocking(RENDER_KEY, t, words,
                            Math.round(LookExport.PICTURE_AT * 1000), letterPx, PICTURE_WAIT_MS);
                    if (f != null) picture = f.bitmap;
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "JoyBrush text not drawn", e);
                picture = null;
            }
            Bitmap result = picture;
            main.post(() -> done.invoke(result));
        });
    }
}
