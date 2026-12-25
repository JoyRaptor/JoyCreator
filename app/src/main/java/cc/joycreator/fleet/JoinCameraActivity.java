package cc.joycreator.fleet;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;
import com.fadcam.ui.capture.LensList;
import com.fadcam.ui.capture.LensRow;
import com.fadcam.ui.capture.LensRule;
import com.fadcam.ui.capture.LensRule.Lens;
import com.fadcam.ui.capture.Lenses;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;

import java.util.List;
import java.util.Map;

import cc.joycreator.net.LanAddress;

/**
 * "Join as a camera" (REM-fleet, FLD-e): this phone becomes a camera for another one on the same Wi-Fi. While this
 * screen is open the phone can be found, and a phone its owner let in can see its picture and start and stop takes.
 * Leaving the screen ends all of that at once, a running take included.
 */
public class JoinCameraActivity extends AppCompatActivity implements PhoneCamera.Listener {

    private static final long TICK_MS = 500L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final FleetGuard guard = new FleetGuard();
    private FleetStore store;
    private PhoneCamera camera;
    private FleetCamera fleet;
    private FleetFinder finder;
    @Nullable private FleetServer server;
    @Nullable private AlertDialog question;
    @Nullable private FleetGuard.Ask asked, answered;

    private TextureView picture;
    private TextView state, where, allow, forget;
    private LensRow lensRow;
    private boolean showing;

    private final ActivityResultLauncher<String[]> ask = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), this::onAnswered);

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            paint();
            main.postDelayed(this, TICK_MS);
        }
    };

    public static Intent intent(@NonNull Context c) {
        return new Intent(c, JoinCameraActivity.class);
    }

    @Override
    protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        store = FleetStore.of(this);
        picture = new TextureView(this);
        camera = new PhoneCamera(this, picture, this);
        fleet = new FleetCamera(this, camera);
        finder = new FleetFinder(this);
        guard.setKnown(store.bases());
        setContentView(build());
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Studio.GROUND);
        root.addView(picture, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(6), dp(6), dp(14), dp(6));
        TextView back = SheetKit.iconButton(this, "arrow_back", Studio.INK, getString(R.string.fleet_leave));
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView title = words(getString(R.string.fleet_join), 18f, Studio.INK);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(dp(8), 0, 0, 0);
        top.addView(title);

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        foot.setPadding(dp(16), dp(14), dp(16), dp(16));
        foot.setBackgroundColor(0x8C050507);                     // see-through, never opaque
        state = words("", 16f, Studio.INK);
        state.setGravity(Gravity.CENTER);
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        foot.addView(state);
        where = words("", 12f, Studio.INK_DIM);
        where.setGravity(Gravity.CENTER);
        where.setPadding(0, dp(4), 0, 0);
        foot.addView(where);
        allow = SheetKit.pillButton(this, getString(R.string.fleet_allow_camera), true, v -> askPermission());
        foot.addView(allow, below(12));
        lensRow = new LensRow(this);
        lensRow.setOnPick(this::onLens);
        foot.addView(lensRow, below(12));
        forget = SheetKit.pillButton(this, getString(R.string.fleet_forget_bases), false, v -> forgetAll());
        foot.addView(forget, below(12));

        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        root.addView(foot, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, in) -> {
            Insets b = in.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            top.setPadding(dp(6) + b.left, dp(6) + b.top, dp(14) + b.right, dp(6));
            foot.setPadding(dp(16) + b.left, dp(14), dp(16) + b.right, dp(16) + b.bottom);
            return in;
        });
        return root;
    }

    // ---- open only while the screen is in front ----

    @Override
    protected void onStart() {
        super.onStart();
        showing = true;
        camera.open();
        guard.setOpen(true);
        server = FleetServer.start(new FleetHost(guard, fleet, store.myId(), store.myName()));
        if (server != null) finder.say(store.myId(), store.myName(), server.getListeningPort());
        List<Lens> row = LensList.read(this);
        lensRow.setLenses(row);
        lensRow.setVisibility(LensRule.worthShowing(row) ? View.VISIBLE : View.GONE);
        main.post(tick);
        if (!camera.allowed()) askPermission();
    }

    @Override
    protected void onStop() {
        showing = false;
        guard.setOpen(false);                                     // first of all: nobody can ask for anything now
        keepNew();
        finder.hush();
        if (server != null) server.stop();
        server = null;
        main.removeCallbacks(tick);
        if (question != null) question.dismiss();
        question = null;
        asked = null;
        picture.setAlpha(1f);
        if (fleet.busy()) camera.stop();                          // nobody else could stop it any more
        if (!fleet.busy()) {
            camera.close();
        } else {
            main.postDelayed(this::closeWhenWritten, 1000L);
        }
        super.onStop();
    }

    /** The take that leaving stopped is still being written: keep listening until it is put away. */
    private void closeWhenWritten() {
        if (showing) return;
        if (fleet.busy()) main.postDelayed(this::closeWhenWritten, 1000L);
        else camera.close();
    }

    @Override
    public void onCameraChanged() {
        fleet.onCameraChanged();
        if (showing) paint();
    }

    @Override
    public void onTakeWritten() {
        fleet.onTakeWritten();
    }

    // ---- what the owner sees ----

    /** A phone is stored once both owners have said Yes: when it has come back with the secret. */
    private void keepNew() {
        if (guard.takeFresh()) store.saveBases(guard.known());
    }

    private void paint() {
        guard.tidy(System.currentTimeMillis());
        keepNew();
        List<FleetGuard.Known> known = guard.known();
        boolean ok = camera.allowed();
        allow.setVisibility(ok ? View.GONE : View.VISIBLE);
        forget.setVisibility(known.isEmpty() || fleet.busy() ? View.GONE : View.VISIBLE);
        String at = LanAddress.now();
        if (server == null || at == null) {
            state.setText(R.string.fleet_no_wifi);
            where.setText("");
        } else if (!ok) {
            state.setText(R.string.fleet_needs_camera);
            where.setText("");
        } else if (camera.dual()) {
            state.setText(R.string.fleet_dual);
            where.setText("");
        } else if (camera.filming()) {
            state.setText(R.string.fleet_filming);
            where.setText(R.string.fleet_filming_note);
        } else if (fleet.busy()) {
            state.setText(R.string.fleet_finishing);
            where.setText("");
        } else {
            state.setText(known.isEmpty() || guard.waitsForOther() ? getString(R.string.fleet_waiting)
                    : getString(R.string.fleet_ready, known.get(known.size() - 1).name));
            int port = server.getListeningPort();
            where.setText(getString(R.string.fleet_where, store.myName(),
                    port == FleetServer.FIRST_PORT ? at : at + ":" + port));
        }
        state.setTextColor(camera.filming() ? Studio.LIVE : Studio.INK);
        lensRow.setActive(Lenses.activeId(this, lensRow.lenses()));

        FleetGuard.Ask a = guard.pending();
        if (a != asked) {
            // It went away unanswered: its owner said No there, or left.
            if (a == null && asked != answered) JoyToast.makeText(this, R.string.fleet_ask_late, JoyToast.LENGTH_LONG).show();
            asked = a;
            if (question != null) question.dismiss();
            question = null;
            picture.setAlpha(a == null ? 1f : 0.12f);      // the number must read clearly over any picture
            camera.rest(a != null);
            // The card's glass is a still of the screen as it opens: let the dimmed picture be drawn first.
            if (a != null) picture.postDelayed(() -> {
                if (asked == a && question == null && !isFinishing() && !isDestroyed()) question = askOwner(a);
            }, 120L);
        }
    }

    /** The one question that matters. The answer goes to exactly the phone shown, never to one that came later. */
    private AlertDialog askOwner(FleetGuard.Ask a) {
        return StudioDialog.builder(this).kind(DialogKind.PERMISSION)
                .setTitle(getString(R.string.fleet_ask_title, a.name))
                .setMessage(getString(R.string.fleet_ask, a.number))
                .setPositiveButton(R.string.fleet_ask_yes, (d, w) -> answer(a, true))
                .setNegativeButton(R.string.fleet_ask_no, (d, w) -> answer(a, false))
                .setOnCancelListener(d -> answer(a, false))
                .show();
    }

    private void answer(FleetGuard.Ask a, boolean yes) {
        answered = a;
        if (guard.answer(a, yes, System.currentTimeMillis()) == null && yes) {
            JoyToast.warn(this, R.string.fleet_ask_late, JoyToast.LENGTH_LONG).show();
        }
        paint();
    }

    private void forgetAll() {
        for (FleetGuard.Known k : guard.known()) guard.forget(k.id);
        store.saveBases(guard.known());
        JoyToast.done(this, R.string.fleet_forgotten, JoyToast.LENGTH_SHORT).show();
        paint();
    }

    private void onLens(@NonNull String id) {
        if (!fleet.lens(id)) JoyToast.makeText(this, R.string.remote_card_lens_wait, JoyToast.LENGTH_SHORT).show();
        paint();
    }

    // ---- the camera permission: this phone's owner, on this phone ----

    private void askPermission() {
        ask.launch(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO});
    }

    private void onAnswered(Map<String, Boolean> got) {
        if (camera.allowed()) {
            camera.open();
        } else if (!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            allow.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null))));
        }
        paint();
    }

    // ---- small helpers ----

    private TextView words(CharSequence s, float sp, int colour) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        return t;
    }

    private LinearLayout.LayoutParams below(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private int dp(float v) {
        return SheetKit.dp(this, v);
    }
}
