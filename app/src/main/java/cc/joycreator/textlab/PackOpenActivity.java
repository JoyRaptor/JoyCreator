package cc.joycreator.textlab;


import com.fadcam.ui.dialogkit.JoyToast;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.Formatter;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyPack;
import com.fadcam.joyfolder.PackManager;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * Opening a {@code .joypack} (job PACK-1): from a file manager, a download, or a share. Shows what the pack is and
 * what it holds, and installs it on one tap into {@code Supplies/Packs/<pack name>/}. Nothing is written before the
 * person says Install. Plain words only: a pack that cannot be used says why, never an error code.
 */
public final class PackOpenActivity extends Activity {

    /** P092: the pack manager's Update on a row asks for a file first; {@link #EXTRA_PACK_ID} says which pack it must be. */
    public static final String ACTION_PICK_UPDATE = "com.fadcam.action.PICK_PACK_UPDATE";
    public static final String EXTRA_PACK_ID = "pack_id";
    private static final int REQ_PICK = 41;
    @Nullable private String expectedId;
    /** The file picked for an update, while this screen is about it: kept when Android closes and reopens the screen. */
    @Nullable private Uri picked;
    private static final String STATE_PICKED = "picked";

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        expectedId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PACK_ID);
        if (getIntent() != null && ACTION_PICK_UPDATE.equals(getIntent().getAction())) {
            if (state != null) {   // reopened: on with the picked file; with none yet, the picker's result still arrives
                picked = state.getParcelable(STATE_PICKED);
                if (picked != null) begin(picked);
                return;
            }
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try {
                startActivityForResult(pick, REQ_PICK);
            } catch (RuntimeException e) {
                finish();
            }
            return;
        }
        Uri handed = uriOf(getIntent());
        if (handed != null && !com.fadcam.joyfolder.studio.OutsideDoor.mayRead(this, handed)) {
            // Checked here too: this screen passes drawings and projects on to the share screen as this app itself.
            say(getString(R.string.textlab_pack_not_openable, getString(R.string.textlab_pack_file_not_opened)));
            return;
        }
        begin(handed);
    }

    @Override
    protected void onActivityResult(int request, int result, @Nullable Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQ_PICK) return;
        picked = result == RESULT_OK && data != null ? data.getData() : null;
        if (picked == null) finish();
        else begin(picked);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putParcelable(STATE_PICKED, picked);
    }

    private void begin(@Nullable Uri uri) {
        if (uri == null) {
            finish();
            return;
        }
        // BAK-1: Open with on a drawing or a project sent from another device (Quick Share, Files) reaches this screen,
        // the one that opens Joy Creator's own files; those are saved as new work by share-in, never installed as packs.
        if (expectedId == null && forwardedToShareIn(uri)) return;
        JoyFolderHome.io().execute(() -> {
            PackInstaller.Read r = null;
            String problem = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException(getString(R.string.textlab_pack_file_not_opened));
                r = PackInstaller.read(in);
            } catch (Exception e) {
                problem = cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(e.getMessage(), getString(R.string.textlab_pack_not_readable));
            } catch (OutOfMemoryError tooBig) {
                // A pack is read into memory whole; one too big for this phone must say so, not close the app.
                r = null;
                problem = getString(R.string.textlab_pack_not_readable);
            }
            PackInstaller.Read got = r;
            String why = problem;
            // PACK-1 pack manager: say whether this is new, an update, the same or an older version of an installed pack
            PackManager.Change ch = PackManager.Change.NEW;
            String have = null;
            if (got != null) {
                try {
                    JoyFolder jf = JoyFolderHome.open(this);
                    if (jf != null) {
                        ch = PackManager.change(jf.fs, got.pack);
                        have = PackManager.installedVersion(jf.fs, got.pack);
                    }
                } catch (RuntimeException ignored) {
                    // the folder could not be read: treat as new, the install itself reports a real problem
                }
            }
            PackManager.Change change = ch;
            String haveVersion = have;
            runOnUiThread(() -> {
                // Turned or closed while the pack was read: this screen is gone and cannot show a dialog.
                if (isFinishing() || isDestroyed()) return;
                if (got == null) say(getString(R.string.textlab_pack_not_openable, why));
                else if (expectedId != null && !expectedId.equals(got.pack.id)) say(getString(R.string.packs_update_other_pack, got.pack.name));
                else ask(got, change, haveVersion);
            });
        });
    }

    private boolean forwardedToShareIn(Uri uri) {
        String name = null;
        try (android.database.Cursor c = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (RuntimeException ignored) {
        }
        if (name == null) name = uri.getLastPathSegment();
        com.fadcam.joyfolder.ShareInRoute.Home h = com.fadcam.joyfolder.ShareInRoute.of(name, getContentResolver().getType(uri));
        if (h != com.fadcam.joyfolder.ShareInRoute.Home.PROJECT && h != com.fadcam.joyfolder.ShareInRoute.Home.DRAWING) return false;
        Intent in = new Intent(Intent.ACTION_SEND, null, this, com.fadcam.joyfolder.studio.ShareInActivity.class)
                .setType(getContentResolver().getType(uri))
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        in.setClipData(android.content.ClipData.newRawUri(name, uri));   // carries the read grant on
        try {
            startActivity(in);
        } catch (RuntimeException e) {
            return false;
        }
        finish();
        return true;
    }

    @Nullable
    private static Uri uriOf(Intent in) {
        if (in == null) return null;
        if (Intent.ACTION_SEND.equals(in.getAction())) return in.getParcelableExtra(Intent.EXTRA_STREAM);
        return in.getData();
    }

    private void ask(PackInstaller.Read r, PackManager.Change change, @Nullable String haveVersion) {
        JoyPack p = r.pack;
        if (!p.usable()) {
            say(getString(R.string.textlab_pack_needs_newer, p.name));
            return;
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (JoyPack.Entry e : p.contents) counts.merge(e.known() ? e.socket : "later", 1, Integer::sum);
        StringBuilder what = new StringBuilder();
        for (Map.Entry<String, Integer> c : counts.entrySet()) {
            if (c.getKey().equals("later")) continue;
            if (what.length() > 0) what.append(", ");
            what.append(counted(this, c.getKey(), c.getValue()));
        }
        StringBuilder msg = new StringBuilder();
        if (!p.author.isEmpty()) msg.append(p.version.isEmpty() ? getString(R.string.textlab_pack_by, p.author)
                : getString(R.string.textlab_pack_by_version, p.author, p.version)).append("\n\n");
        if (!p.about.isEmpty()) msg.append(p.about).append("\n\n");
        msg.append(what.length() > 0 ? what : getString(R.string.textlab_pack_nothing_usable)).append("  ·  ")
                .append(Formatter.formatShortFileSize(this, r.bytes));
        Integer later = counts.get("later");
        if (later != null) msg.append("\n").append(getString(later == 1 ? R.string.textlab_pack_waits_one : R.string.textlab_pack_waits_many, later));
        String note = changeNote(change, haveVersion, p.version);
        if (note != null) msg.append("\n\n").append(note);
        msg.append("\n\n").append(getString(R.string.textlab_pack_goes_to));
        com.fadcam.ui.faditor.StudioDialog.builder(this).kind(com.fadcam.ui.dialogkit.DialogKind.INSTALL)
                .setTitle(change == PackManager.Change.UPDATE ? getString(R.string.packs_update_title, p.name) : p.name)
                .setMessage(msg)
                .setPositiveButton(change == PackManager.Change.UPDATE ? R.string.packs_install_update
                        : change == PackManager.Change.SAME ? R.string.packs_install_again
                        : change == PackManager.Change.OLDER ? R.string.packs_install_older : R.string.textlab_pack_install, (d, w) -> install(r))
                .setNegativeButton(R.string.textlab_pack_cancel, (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    /** What installing does to an installed pack of the same id, in plain words; null for a new pack. */
    @Nullable
    private String changeNote(PackManager.Change change, @Nullable String have, String incoming) {
        boolean known = have != null && !have.isEmpty();
        switch (change) {
            case UPDATE:
                return known ? getString(R.string.packs_update_from, have, incoming.isEmpty() ? "?" : incoming)
                        : getString(R.string.packs_update_unknown);
            case SAME:
                return getString(R.string.packs_same_version, known ? have : "?");
            case OLDER:
                return getString(R.string.packs_older_version, known ? have : "?", incoming.isEmpty() ? "?" : incoming);
            default:
                return null;
        }
    }

    private void install(PackInstaller.Read r) {
        JoyFolderHome.io().execute(() -> {
            String done, problem = null;
            try {
                JoyFolder jf = JoyFolderHome.open(this);
                if (jf == null) throw new java.io.IOException(getString(R.string.textlab_pack_choose_folder));
                done = PackInstaller.install(jf, r);
                // Every wing that reads packs sees this one now (PACK-1): Studio's fonts, grades and caption
                // styles are copied into the app; VisLab offers its looks and parts.
                com.fadcam.joyfolder.studio.PackSuppliesSync.sync(this);
                com.fadcam.vislab.room.VisLabSession.packsChanged(this);
            } catch (Exception e) {
                android.util.Log.w("TextLab", "pack not installed", e);
                done = null;
                problem = cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(e.getMessage(), getString(R.string.textlab_pack_not_readable));
            }
            String where = done, why = problem;
            runOnUiThread(() -> {
                JoyToast.done(getApplicationContext(), where != null ? getString(R.string.textlab_pack_installed, r.pack.name, where)
                        : getString(R.string.textlab_pack_not_installed, why), Toast.LENGTH_LONG).show();
                finish();
            });
        });
    }

    private void say(String text) {
        com.fadcam.ui.faditor.StudioDialog.builder(this).kind(DialogKind.ERROR_FILE).setMessage(text).setPositiveButton(R.string.textlab_pack_ok, (d, w) -> finish())
                .setOnCancelListener(d -> finish()).show();
    }

    /** So many of a socket, in the person's words ("1 title look", "3 fonts"). */
    public static String counted(android.content.Context c, String socket, int n) {
        switch (socket) {
            case "text-look": return c.getResources().getQuantityString(R.plurals.textlab_pack_count_text_look, n, n);
            case "vis-look": return c.getResources().getQuantityString(R.plurals.textlab_pack_count_vis_look, n, n);
            case "vis-part": return c.getResources().getQuantityString(R.plurals.textlab_pack_count_vis_part, n, n);
            case "vis-element": return c.getResources().getQuantityString(R.plurals.vl_pack_count_element, n, n);
            case "brush": return c.getResources().getQuantityString(R.plurals.textlab_pack_count_brush, n, n);
            case "paper": return c.getResources().getQuantityString(R.plurals.textlab_pack_count_paper, n, n);
            case "palette": return c.getResources().getQuantityString(R.plurals.textlab_pack_count_palette, n, n);
            case "font": return c.getResources().getQuantityString(R.plurals.textlab_pack_count_font, n, n);
            case "grade": return c.getResources().getQuantityString(R.plurals.textlab_pack_count_grade, n, n);
            case "caption-style": return c.getResources().getQuantityString(R.plurals.textlab_pack_count_caption_style, n, n);
            case "template": return c.getResources().getQuantityString(R.plurals.template_pack_count, n, n);
            case "theme": return c.getResources().getQuantityString(R.plurals.theme_pack_count, n, n);
            default: return n + " " + socket;
        }
    }
}
