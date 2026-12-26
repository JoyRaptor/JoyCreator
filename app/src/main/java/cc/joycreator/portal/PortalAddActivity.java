package cc.joycreator.portal;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Adds to the omniclip without opening Joy Portal: "Joy Portal" in the text selection menu (the selected text, only
 * read), and {@link Read} for the Quick Settings tile (what is on the clipboard). It shows nothing but a short line.
 */
public class PortalAddActivity extends Activity {

    /** How long a just-started engine gets to reach somebody, as for Share. */
    private static final long LOOK_MS = 2500;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    /** See-through: once it has focus it may read the clipboard. Only the tile opens it. */
    public static final class Read extends PortalAddActivity {
        private boolean read;

        @Override
        public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (!focused || read) return;
            read = true;
            add(PortalCopy.read(this, false));
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (this instanceof Read) return;                       // waits for focus
        CharSequence selected = getIntent().getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        add(PortalCopy.Found.text(selected == null ? "" : selected.toString()));
    }

    /** The screen goes at once when there is no picture to read; the sending carries on. */
    void add(@NonNull PortalCopy.Found found) {
        Context app = getApplicationContext();
        if (!found.sendable()) {
            say(app, getString(found.kind == PortalCopyRules.Kind.SECRET
                    ? R.string.portal_add_secret : R.string.portal_add_nothing));
            finish();
            return;
        }
        PortalHub hub = PortalHub.of(app);
        hub.acquire();
        Handler main = new Handler(Looper.getMainLooper());
        boolean picture = found.kind == PortalCopyRules.Kind.PICTURE;
        WORK.execute(() -> {
            String words;
            try {
                words = send(app, hub.engine, found);
            } catch (JSONException | RuntimeException e) {
                FLog.e("Portal", "add failed: " + e.getClass().getSimpleName());
                words = app.getString(R.string.portal_add_failed);
            }
            String said = words;
            main.post(() -> {
                say(app, said);
                if (picture) finish();          // it had to stay until the picture was read
                hub.release();
            });
        });
        if (!picture) finish();
    }

    private static String send(Context app, PortalEngine engine, PortalCopy.Found found) throws JSONException {
        long until = System.currentTimeMillis() + LOOK_MS;
        boolean reached;
        while (true) {
            JSONObject reply = new JSONObject(engine.command("{\"cmd\":\"devices\",\"args\":{}}"));
            if (!reply.optBoolean("ok")) return app.getString(R.string.portal_add_no_start, reply.optString("error"));
            reached = reachable(reply.getJSONArray("data"));
            if (reached || reply.getJSONArray("data").length() == 0 || System.currentTimeMillis() > until) break;
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                break;
            }
        }
        String answer = PortalCopy.give(app, engine, found);
        if (answer == null || !new JSONObject(answer).optBoolean("ok")) return app.getString(R.string.portal_add_failed);
        return app.getString(reached ? R.string.portal_add_done : R.string.portal_add_alone);
    }

    private static boolean reachable(JSONArray devices) {
        for (int i = 0; i < devices.length(); i++) {
            JSONObject d = devices.optJSONObject(i);
            if (d != null && d.optBoolean("mine") && "online".equals(d.optString("state"))) return true;
        }
        return false;
    }

    private static void say(Context app, String words) {
        JoyToast.makeText(app, words, Toast.LENGTH_LONG).show();
    }
}
