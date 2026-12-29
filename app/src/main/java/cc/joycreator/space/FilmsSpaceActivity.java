package cc.joycreator.space;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.joyfolder.SpaceParts;
import com.fadcam.joyfolder.SpaceParts.Part;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.JoyFolderSetupActivity;
import com.fadcam.joyfolder.studio.MoveTakes;
import com.fadcam.joyfolder.studio.SpaceActivity;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.capture.CaptureRule;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.FreeRoom;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.trash.RecentlyDeletedFragment;
import com.fadcam.ui.trash.TrashRoom;
import com.fadcam.utils.RecordingStoragePaths;
import com.fadcam.utils.StorageInfoCache;

/**
 * "Films and space", the design "All in one" (tasks/screens/settings-pages-20261224/films-and-space-options.png): how much film
 * still fits, what takes the room, where films go, and freeing some up on the same page.
 */
public final class FilmsSpaceActivity extends AppCompatActivity implements OverlayNavUtil.Host {

    private SharedPreferencesManager prefs;
    private LivePage page;
    private SpaceLook look;
    private UnusedFilms films;
    @Nullable private SpaceFacts facts;
    private long free = -1L;
    private String builtFor = "";
    private boolean busy;

    private final ActivityResultLauncher<Uri> picker = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            filmsTo(uri);
        } catch (RuntimeException e) {
            FLog.w("FilmsSpace", "that folder may not be kept", e);
            JoyToast.warn(this, R.string.space_page_place_failed, JoyToast.LENGTH_LONG).show();
        }
    });

    @NonNull public static Intent intent(@NonNull Context c) {
        return new Intent(c, FilmsSpaceActivity.class);
    }

    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Studio.GROUND);
        prefs = SharedPreferencesManager.getInstance(this);
        films = new UnusedFilms(paths -> work(() -> SpaceFacts.toTrash(getApplicationContext(), paths)));
        facts = SpaceFacts.last;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Studio.GROUND);
        root.setFitsSystemWindows(true);
        page = new LivePage(this, getString(R.string.space_page_title), this::finish);
        page.setId(R.id.space_page);
        root.addView(page);
        FrameLayout over = new FrameLayout(this);               // the Trash opens over this page, and closes back to it
        over.setId(R.id.overlay_fragment_container);
        over.setVisibility(View.GONE);
        root.addView(over);
        setContentView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        look = new SpaceLook(this);
        page.stage.addView(look);
        page.straightOnPrint();
        choices();
        getSupportFragmentManager().addOnBackStackChangedListener(() -> {
            if (getSupportFragmentManager().getBackStackEntryCount() == 0) measure();       // something may be back from the Trash
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (!builtFor.equals(place())) {                       // the folder was changed in its own screen
            recreate();
            return;
        }
        show();
        measure();
    }

    // ── measuring and showing ───────────────────────────────────────────────

    private void measure() {
        FreeRoom.ask(this, bytes -> {
            free = bytes;
            show();
        });
        Context app = getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            SpaceFacts f = SpaceFacts.measure(app);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                facts = f;
                free = f.parts.of(Part.FREE);
                show();
            });
        });
    }

    private void show() {
        if (isFinishing() || isDestroyed()) return;
        long bits = (long) prefs.getCurrentBitrate() + prefs.getAudioBitrate();
        look.left(CaptureRule.secondsLeft(free, bits), getString(facts == null ? R.string.space_page_measuring
                : facts.away ? R.string.space_page_away : R.string.space_page_fits));
        if (facts != null) look.show(facts.parts);
        boolean stays = place().length() > 0;
        if (facts != null && facts.inside > 0) {
            look.promise(getResources().getQuantityString(R.plurals.space_page_inside, facts.inside, facts.inside,
                    size(facts.insideBytes)), true);
        } else {
            look.promise(getString(stays ? R.string.space_page_stays : R.string.space_page_goes), !stays);
        }
        page.snug();
        page.refresh();
    }

    private String size(long bytes) {
        return Formatter.formatShortFileSize(this, bytes);
    }

    /** The address of the folder films go to; empty: inside the app. */
    @NonNull private String place() {
        String uri = prefs.getCustomStorageUri();
        return SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(prefs.getStorageMode()) && uri != null ? uri : "";
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private void choices() {
        builtFor = place();
        String where = builtFor.isEmpty() ? getString(R.string.space_page_in_app) : JoyFolderHome.describe(Uri.parse(builtFor));
        String name = where.substring(where.lastIndexOf('/') + 1).trim();
        page.row(new Choice("folder", name, () -> getString(R.string.space_page_change), b -> folder(b, where)).id(R.id.space_page_folder));
        MoveTakes move = new MoveTakes(this, this::measure);
        page.row(new Choice("move_to_inbox", getString(R.string.space_page_bring), () -> facts == null ? "…" : move.inShort(facts.move), b -> {
            LinearLayout in = new LinearLayout(this);
            in.setOrientation(LinearLayout.VERTICAL);
            if (facts != null) move.fill(in, facts.move);
            b.put(in);
        }).id(R.id.space_page_bring).shown(() -> facts != null && facts.move.live()));
        page.section(getString(R.string.space_page_free_up));
        page.row(new Choice("delete", getString(R.string.space_page_empty), () -> amount(facts == null ? -1 : facts.parts.of(Part.TRASH),
                facts != null && facts.inTrash > 0), this::trash).id(R.id.space_page_empty)
                .cannot(() -> facts != null && facts.inTrash == 0 ? getString(R.string.space_page_trash_empty) : null));
        page.row(new Choice("cleaning_services", getString(R.string.space_page_clear), () -> amount(facts == null ? -1 : facts.parts.of(Part.PREVIEWS),
                false), this::previews).id(R.id.space_page_clear)
                .cannot(() -> facts != null && facts.parts.of(Part.PREVIEWS) == 0 ? getString(R.string.space_page_clear_none) : null));
        page.row(new Choice("movie", getString(R.string.space_page_unused), () -> amount(facts == null ? -1 : facts.unusedBytes,
                facts != null && !facts.unused.isEmpty()), b -> {
                    if (facts != null) films.fill(b, facts.unused);
                }).id(R.id.space_page_unused)
                .cannot(() -> facts != null && facts.unused.isEmpty() ? getString(R.string.space_page_unused_none) : null));
        page.foot(SheetKit.pillButton(this, getString(R.string.camera_page_old), false, v -> startActivity(SpaceActivity.old(this))));
    }

    /** @param some there is something, whatever it weighs */
    private CharSequence amount(long bytes, boolean some) {
        return bytes < 0 ? "…" : bytes == 0 && !some ? getString(R.string.space_page_nothing) : size(bytes);
    }

    private void folder(Body b, String where) {
        b.say(where);
        View change = SheetKit.pillButton(this, getString(R.string.space_page_folder), false, v -> startActivity(JoyFolderSetupActivity.intent(this)));
        change.setId(R.id.space_page_change);
        Uri home = JoyFolderHome.treeUri(this);
        boolean athome = home != null && home.toString().equals(builtFor);
        View other = athome || home == null
                ? SheetKit.pillButton(this, getString(R.string.space_page_elsewhere), false, v -> pick())
                : SheetKit.pillButton(this, getString(R.string.space_page_back_home), false, v -> filmsTo(home));
        other.setId(R.id.space_page_elsewhere);
        b.put(SpaceLook.pair(this, change, other));
        b.say(getString(athome || home == null ? R.string.space_page_elsewhere_say : R.string.space_page_back_home_say));
    }

    private void pick() {
        try {
            picker.launch(null);
        } catch (android.content.ActivityNotFoundException e) {
            JoyToast.warn(this, R.string.space_page_place_failed, JoyToast.LENGTH_LONG).show();
        }
    }

    private void filmsTo(Uri tree) {
        prefs.setCustomStorageUri(tree.toString());
        prefs.setStorageMode(SharedPreferencesManager.STORAGE_MODE_CUSTOM);
        StorageInfoCache.clearCache();
        sendBroadcast(new Intent(Constants.ACTION_STORAGE_LOCATION_CHANGED).setPackage(getPackageName()));
        if (!builtFor.equals(place())) recreate();
    }

    private void trash(Body b) {
        if (facts == null) return;
        b.say(getResources().getQuantityString(R.plurals.space_page_trash_say, facts.inTrash, facts.inTrash));
        View look = SheetKit.pillButton(this, getString(R.string.space_page_look), false, v -> RecentlyDeletedFragment.open(this));
        look.setId(R.id.space_page_look);
        View go = SheetKit.pillButton(this, getString(R.string.space_page_empty), true, v -> TrashRoom.empty(this, facts.inTrash, said -> {
            JoyToast.done(this, said, JoyToast.LENGTH_LONG).show();
            page.open(null);
            measure();
        }));
        go.setId(R.id.space_page_empty_now);
        b.put(SpaceLook.pair(this, look, go));
    }

    private void previews(Body b) {
        b.say(getString(R.string.space_page_clear_say));
        LinearLayout one = new LinearLayout(this);
        View go = SheetKit.pillButton(this, getString(R.string.space_page_clear), true, v -> {
            int why = Previews.inUse(this);
            if (why != 0) {
                JoyToast.warn(this, why, JoyToast.LENGTH_LONG).show();
                return;
            }
            work(() -> getString(R.string.space_freed, size(Previews.clear(getApplicationContext()))));
        });
        go.setId(R.id.space_page_clear_now);
        one.addView(go);
        b.put(one);
    }

    private interface Job { String run(); }

    /** One at a time, off the main thread; what it says is told, and everything is measured again. */
    private void work(Job job) {
        if (busy) return;
        busy = true;
        JoyFolderHome.io().execute(() -> {
            String said;
            try {
                said = job.run();
            } catch (RuntimeException e) {
                FLog.w("FilmsSpace", "that did not work", e);
                said = getString(R.string.space_page_failed);
            }
            String words = said;
            runOnUiThread(() -> {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                JoyToast.makeText(this, words, JoyToast.LENGTH_LONG).show();
                page.open(null);
                measure();
            });
        });
    }
}
