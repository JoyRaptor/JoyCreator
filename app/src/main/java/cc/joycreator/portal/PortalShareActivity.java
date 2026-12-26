package cc.joycreator.portal;

import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Joy Portal" in other apps' Share list: the person picks a device, and {@link PortalService} reads the files and
 * sends them.
 */
public final class PortalShareActivity extends AppCompatActivity {

    /** How long a just-started engine gets to reach somebody before the list is shown. */
    private static final long LOOK_MS = 2500;

    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private PortalHub hub;
    @Nullable private AlertDialog dialog;
    private volatile boolean closed;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        hub = PortalHub.of(this);
        hub.acquire();
        List<Uri> shared = shared(getIntent());
        if (shared.isEmpty()) {
            sorry(getString(R.string.portal_share_nothing));
            return;
        }
        work.execute(() -> {
            try {
                JSONArray devices;
                long until = System.currentTimeMillis() + LOOK_MS;
                while (true) {
                    JSONObject reply = new JSONObject(hub.engine.command("{\"cmd\":\"devices\",\"args\":{}}"));
                    if (!reply.optBoolean("ok")) {
                        String why = reply.optString("error");
                        runOnUiThread(() -> sorry(why));
                        return;
                    }
                    devices = reply.getJSONArray("data");
                    if (devices.length() == 0 || anyOnline(devices) || closed
                            || System.currentTimeMillis() > until) break;
                    Thread.sleep(200);
                }
                JSONArray list = devices;
                runOnUiThread(() -> pick(shared, list));
            } catch (JSONException | RuntimeException | InterruptedException e) {
                FLog.e("Portal", "share failed", e);
                runOnUiThread(() -> sorry(getString(R.string.portal_share_failed)));
            }
        });
    }

    private static boolean anyOnline(JSONArray devices) {
        for (int i = 0; i < devices.length(); i++) {
            JSONObject d = devices.optJSONObject(i);
            if (d != null && "online".equals(d.optString("state"))) return true;
        }
        return false;
    }

    /** Only content another app hands over; a file path could point into Joy Creator's own private files. */
    @SuppressWarnings("deprecation")
    private List<Uri> shared(@NonNull Intent in) {
        List<Uri> out = new ArrayList<>();
        if (Intent.ACTION_SEND_MULTIPLE.equals(in.getAction())) {
            ArrayList<Uri> many = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (many != null) out.addAll(many);
        } else if (Intent.ACTION_SEND.equals(in.getAction())) {
            Uri one = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (one != null) out.add(one);
        }
        out.removeIf(u -> u == null || !ContentResolver.SCHEME_CONTENT.equals(u.getScheme())
                || u.getAuthority() == null || u.getAuthority().startsWith(getPackageName()));
        return out;
    }

    private void pick(List<Uri> shared, JSONArray devices) {
        if (closed) return;
        if (devices.length() == 0) {
            sorry(getString(R.string.portal_share_no_devices));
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
                .setItems(rows, (d, which) -> send(devices.optJSONObject(which), shared))
                .setNegativeButton(R.string.portal_cancel, (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    private void send(JSONObject device, List<Uri> shared) {
        boolean started = false;
        try {
            started = hub.startService(PortalService.send(this, device.optString("id"), shared));
        } catch (RuntimeException e) {
            FLog.e("Portal", "send failed", e);
        }
        if (!started) {
            sorry(getString(R.string.portal_share_failed));
            return;
        }
        JoyToast.makeText(getApplicationContext(),
                getString(R.string.portal_sending, device.optString("name")), Toast.LENGTH_SHORT).show();
        finish();
    }

    private void sorry(String words) {
        if (!closed) JoyToast.error(getApplicationContext(), words, Toast.LENGTH_LONG).show();
        finish();
    }

    @Override
    protected void onDestroy() {
        closed = true;
        if (dialog != null) dialog.dismiss();
        dialog = null;
        work.shutdown();
        hub.release();
        super.onDestroy();
    }
}
