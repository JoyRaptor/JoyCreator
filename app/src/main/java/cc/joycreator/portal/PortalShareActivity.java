package cc.joycreator.portal;

import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Joy Portal" in other apps' Share list: the files are streamed into the room's own cache, the person picks a
 * device, and the engine is told to send them.
 */
public final class PortalShareActivity extends AppCompatActivity {

    /** Copies older than this are cleared the next time something is shared. */
    private static final long KEEP_MILLIS = 3L * 24 * 60 * 60 * 1000;

    private final PortalEngine engine = PortalEngines.get();
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    @Nullable private AlertDialog dialog;
    /** This share's copies; removed again unless they are handed to the engine. */
    private File folder;
    private volatile boolean handedOver;
    private volatile boolean closed;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        List<Uri> shared = shared(getIntent());
        if (shared.isEmpty()) {
            sorry(R.string.portal_share_nothing);
            return;
        }
        File all = new File(getCacheDir(), "portal/outgoing");
        folder = new File(all, UUID.randomUUID().toString());
        dialog = StudioDialog.builder(this)
                .setTitle(R.string.portal_title)
                .setMessage(R.string.portal_share_copying)
                .setNegativeButton(R.string.portal_cancel, (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
        work.execute(() -> {
            clearOld(all);
            try {
                JSONArray paths = copy(shared);
                JSONArray devices = ask("devices", new JSONObject()).getJSONArray("data");
                runOnUiThread(() -> pick(paths, devices));
            } catch (IOException | JSONException | RuntimeException e) {
                FLog.e("Portal", "share failed", e);
                runOnUiThread(() -> sorry(R.string.portal_share_failed));
            }
        });
    }

    /** Only content another app hands over; a file path could point into Joy Creator's own private files. */
    @SuppressWarnings("deprecation")
    private static List<Uri> shared(@NonNull Intent in) {
        List<Uri> out = new ArrayList<>();
        if (Intent.ACTION_SEND_MULTIPLE.equals(in.getAction())) {
            ArrayList<Uri> many = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (many != null) out.addAll(many);
        } else if (Intent.ACTION_SEND.equals(in.getAction())) {
            Uri one = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (one != null) out.add(one);
        }
        out.removeIf(u -> u == null || !ContentResolver.SCHEME_CONTENT.equals(u.getScheme()));
        return out;
    }

    private JSONArray copy(List<Uri> shared) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no room for the copies");
        JSONArray paths = new JSONArray();
        Set<String> taken = new HashSet<>();
        byte[] buffer = new byte[64 * 1024];
        for (Uri uri : shared) {
            File to = new File(folder, PortalNames.safe(nameOf(uri), taken));
            try (InputStream in = getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(to)) {
                if (in == null) throw new IOException("nothing to read");
                for (int n; (n = in.read(buffer)) != -1; ) {
                    if (closed) throw new IOException("cancelled");
                    out.write(buffer, 0, n);
                }
            }
            paths.put(to.getAbsolutePath());
        }
        return paths;
    }

    private String nameOf(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (RuntimeException e) {
            FLog.w("Portal", "no name for a shared file: " + e);
        }
        return uri.getLastPathSegment();
    }

    private void pick(JSONArray paths, JSONArray devices) {
        if (closed) return;
        dismiss();
        if (devices.length() == 0) {
            sorry(R.string.portal_share_no_devices);
            return;
        }
        CharSequence[] rows = new CharSequence[devices.length()];
        for (int i = 0; i < rows.length; i++) {
            JSONObject d = devices.optJSONObject(i);
            String state = d.optString("state");
            int words = "online".equals(state) ? R.string.portal_online
                    : "asleep".equals(state) ? R.string.portal_asleep : R.string.portal_offline;
            rows[i] = getString(R.string.portal_device_row, d.optString("name"), getString(words));
        }
        dialog = StudioDialog.builder(this)
                .setTitle(R.string.portal_share_to)
                .setItems(rows, (d, which) -> send(devices.optJSONObject(which), paths))
                .setNegativeButton(R.string.portal_cancel, (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    private void send(JSONObject device, JSONArray paths) {
        handedOver = true;
        work.execute(() -> {
            boolean ok = false;
            try {
                ok = ask("send_files", new JSONObject().put("to", device.getString("id")).put("paths", paths))
                        .optBoolean("ok");
            } catch (JSONException | RuntimeException e) {
                FLog.e("Portal", "send failed", e);
            }
            final boolean sent = ok;
            if (!sent) handedOver = false;
            runOnUiThread(() -> {
                if (sent) {
                    JoyToast.makeText(getApplicationContext(),
                            getString(R.string.portal_sending, device.optString("name")), Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    sorry(R.string.portal_share_failed);
                }
            });
        });
    }

    private JSONObject ask(String cmd, JSONObject args) throws JSONException {
        return new JSONObject(engine.command(new JSONObject().put("cmd", cmd).put("args", args).toString()));
    }

    private void sorry(int words) {
        if (!closed) JoyToast.error(getApplicationContext(), words, Toast.LENGTH_LONG).show();
        finish();
    }

    private void dismiss() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
    }

    private static void clearOld(File all) {
        File[] old = all.listFiles();
        if (old == null) return;
        for (File f : old) if (System.currentTimeMillis() - f.lastModified() > KEEP_MILLIS) delete(f);
    }

    private static void delete(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File child : in) delete(child);
        if (!f.delete() && f.exists()) FLog.w("Portal", "could not clear " + f.getName());
    }

    @Override
    protected void onDestroy() {
        closed = true;
        dismiss();
        File mine = folder;
        // Queued behind the copy, so it runs once the copying has stopped.
        if (mine != null) work.execute(() -> {
            if (!handedOver) delete(mine);
        });
        work.shutdown();
        super.onDestroy();
    }
}
