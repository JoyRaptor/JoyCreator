package com.fadcam.ui.remote;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.streaming.RemoteAuthManager;
import com.fadcam.streaming.RemoteStreamManager;
import com.fadcam.streaming.RemoteStreamService;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.capture.LensList;
import com.fadcam.ui.capture.LensRow;
import com.fadcam.ui.capture.LensRule;
import com.fadcam.ui.capture.LensRule.Lens;
import com.fadcam.ui.capture.Lenses;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.google.android.material.checkbox.MaterialCheckBox;

import cc.joycreator.fleet.AddPhoneSheet;
import cc.joycreator.fleet.FleetPanel;
import cc.joycreator.fleet.JoinCameraActivity;
import cc.joycreator.remote.RemoteStatus;

import java.util.ArrayList;
import java.util.List;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * The Remote screen, one card (owner 12-10, REB-REMOTE; replaces the old screen's debug panels): the power ring turns
 * Remote on and then reads out this phone's battery, storage and memory; under it the address, the pairing code with
 * New code, the row of camera icons (the shared {@link LensRow}, switched through the shared {@link Lenses}) and the
 * Trust this Wi-Fi tick box. Phones that joined as cameras sit on top ({@link FleetPanel}, REM-fleet).
 */
public class RemoteCardFragment extends BaseFragment {

    private static final long TICK_MS = 1000L;

    private RemoteRingView ring;
    private TextView note, address, code, legend, who;
    private TextView copy;
    private LensRow lensRow;
    private FleetPanel fleet;
    private TextView moreNote;
    private MaterialCheckBox trust;

    private RemoteStreamService service;
    private boolean bound;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, TICK_MS);
        }
    };
    private List<Lens> lenses = new ArrayList<>();
    private boolean settingTrust, trustShownOn;

    private final ActivityResultLauncher<String> askLocation =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    confirmTrust();
                } else {
                    untick();
                    toast(R.string.remote_card_trust_denied);
                }
            });

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((RemoteStreamService.LocalBinder) binder).getService();
            bound = true;
            refresh();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
            bound = false;
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        Context c = requireContext();
        float d = c.getResources().getDisplayMetrics().density;
        ScrollView scroll = new ScrollView(c);
        scroll.setBackgroundColor(Studio.GROUND);
        scroll.setFillViewport(true);

        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(18 * d);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC111114);                           // a card, never opaque
        bg.setCornerRadius(14 * d);
        bg.setStroke(Math.max(1, Math.round(d)), Studio.LINE);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        int m = Math.round(14 * d);
        cardLp.setMargins(m, m * 2, m, m);
        card.setBackground(bg);

        TextView title = text(c, getString(R.string.remote_card_title), 18f, Studio.INK, false);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        card.addView(title);

        fleet = new FleetPanel(c);
        fleet.setOnCount(this::layMore);
        card.addView(fleet, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ring = new RemoteRingView(c);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(Math.round(230 * d), Math.round(230 * d));
        rl.topMargin = Math.round(10 * d);
        card.addView(ring, rl);
        ring.setListener(this::onRingTap);

        // Information, not buttons: small mono text, no shapes.
        note = text(c, getString(R.string.remote_card_off_note), 12f, Studio.INK_FAINT, true);
        note.setGravity(Gravity.CENTER);
        card.addView(note, wrap(0, 6, d));
        legend = text(c, getString(R.string.remote_card_legend), 11f, Studio.INK_FAINT, true);
        card.addView(legend, wrap(0, 2, d));

        address = text(c, "", 14f, Studio.INK, true);
        card.addView(address, wrap(0, 10, d));
        copy = chip(c, getString(R.string.remote_card_copy_address), getString(R.string.remote_card_copy_address));
        copy.setOnClickListener(v -> copyAddress());
        card.addView(copy, wrap(0, 6, d));

        who = text(c, "", 12f, Studio.INK_FAINT, true);
        who.setGravity(Gravity.CENTER);
        card.addView(who, wrap(0, 12, d));

        // On or off: it has to be read before the ring is tapped too.
        TextView openAir = text(c, getString(R.string.remote_card_open_air), 12f, Studio.INK_FAINT, true);
        openAir.setGravity(Gravity.CENTER);
        card.addView(openAir, wrap(0, 12, d));

        TextView codeLabel = text(c, getString(R.string.remote_card_code_label), 11f, Studio.INK_FAINT, true);
        card.addView(codeLabel, wrap(0, 16, d));
        code = text(c, "", 26f, Studio.INK, true);
        code.setLetterSpacing(0.12f);
        card.addView(code, wrap(0, 2, d));
        TextView newCode = chip(c, getString(R.string.remote_card_new_code), getString(R.string.remote_card_new_code_hover));
        newCode.setOnClickListener(v -> {
            String fresh = RemoteAuthManager.getInstance(requireContext()).newPairingCode();
            code.setText(spaced(fresh));
            toast(R.string.remote_card_new_code_done);
        });
        card.addView(newCode, wrap(0, 6, d));

        lensRow = new LensRow(c);
        lensRow.setOnPick(this::onLensPick);
        TooltipCompat.setTooltipText(lensRow, getString(R.string.remote_card_cameras));
        lensRow.setContentDescription(getString(R.string.remote_card_cameras));
        card.addView(lensRow, wrap(0, 16, d));

        trust = SheetKit.tickBox(c);
        trust.setText(R.string.remote_card_trust);
        trust.setTextColor(Studio.INK);
        trust.setOnCheckedChangeListener((b, on) -> {
            if (settingTrust) return;
            if (on) askToTrust(); else RemoteAuthManager.getInstance(requireContext()).stopTrustingNetwork();
        });
        TooltipCompat.setTooltipText(trust, getString(R.string.remote_card_trust));
        card.addView(trust, wrap(0, 16, d));
        TextView warn = text(c, getString(R.string.remote_card_trust_warn), 11f, Studio.INK_FAINT, true);
        card.addView(warn, wrap(0, 2, d));

        // More phones: this one films with others, or is a camera for another (REM-fleet).
        View line = SheetKit.divider(c);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(d)));
        ll.topMargin = Math.round(18 * d);
        card.addView(line, ll);
        TextView more = text(c, getString(R.string.fleet_more), 14f, Studio.INK, false);
        card.addView(more, wrap(0, 14, d));
        moreNote = text(c, getString(R.string.fleet_more_note), 11f, Studio.INK_FAINT, true);
        moreNote.setGravity(Gravity.CENTER);
        card.addView(moreNote, wrap(0, 4, d));
        LinearLayout doors = new LinearLayout(c);
        doors.setGravity(Gravity.CENTER);
        doors.addView(SheetKit.pillButton(c, getString(R.string.fleet_add), false, v -> AddPhoneSheet.show(requireContext())));
        TextView join = SheetKit.pillButton(c, getString(R.string.fleet_join), false,
                v -> startActivity(JoinCameraActivity.intent(requireContext())));
        SheetKit.label(join, getString(R.string.fleet_join_hover));
        LinearLayout.LayoutParams jl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        jl.setMarginStart(Math.round(8 * d));
        doors.addView(join, jl);
        card.addView(doors, wrap(0, 10, d));

        scroll.addView(card, cardLp);
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isHidden()) return;
        start();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) stop(); else start();
    }

    @Override
    public void onPause() {
        stop();
        super.onPause();
    }

    private void start() {
        if (RemoteStreamManager.getInstance().isStreamingEnabled()) {
            requireContext().bindService(new Intent(requireContext(), RemoteStreamService.class), connection, 0);
        }
        Context c = requireContext();
        RemoteAuthManager auth = RemoteAuthManager.getInstance(c);
        auth.recheckTrust();
        code.setText(spaced(auth.getPairingCode()));
        settingTrust = true;
        trust.setChecked(auth.isTrustOn());
        settingTrust = false;
        lenses = readLenses();
        lensRow.setLenses(lenses);
        lensRow.setVisibility(LensRule.worthShowing(lenses) ? View.VISIBLE : View.GONE);
        handler.removeCallbacks(tick);
        handler.post(tick);
        fleet.open();
        layMore();
    }

    /** With phones joined, this one's camera icons sit under its own picture, so the row here would be a second one. */
    private void layMore() {
        boolean phones = fleet.hasPhones();
        moreNote.setVisibility(phones ? View.GONE : View.VISIBLE);
        lensRow.setVisibility(!phones && LensRule.worthShowing(lenses) ? View.VISIBLE : View.GONE);
    }

    private void stop() {
        handler.removeCallbacks(tick);
        if (fleet != null) fleet.close();
        if (bound) {
            try {
                requireContext().unbindService(connection);
            } catch (Exception ignored) {
                // already gone
            }
            bound = false;
            service = null;
        }
    }

    // ---- the ring: on, off, and the readout ----

    private void onRingTap(boolean turnOn) {
        Context c = requireContext();
        if (turnOn) {
            Intent i = new Intent(c, RemoteStreamService.class);
            RemoteStreamManager.getInstance().setStreamingMode(SharedPreferencesManager.getInstance(c).getStreamingMode());
            c.startForegroundService(i);
            c.bindService(i, connection, Context.BIND_AUTO_CREATE);
        } else {
            if (bound) {
                try {
                    c.unbindService(connection);
                } catch (Exception ignored) {
                    // already gone
                }
                bound = false;
            }
            service = null;
            c.stopService(new Intent(c, RemoteStreamService.class));
            RemoteStreamManager.getInstance().setStreamingEnabled(false);
        }
        ring.setOn(turnOn);
        refresh();
    }

    private void refresh() {
        if (!isAdded() || getView() == null) return;
        Context c = requireContext();
        boolean running = RemoteStreamManager.getInstance().isStreamingEnabled()
                || (service != null && bound && service.isServerRunning());
        ring.setOn(running);
        if (running) {
            BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            float level = bm == null ? 0f : bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) / 100f;
            ring.setLevels(level, 1f - RemoteStatus.storageFree(), 1f - RemoteStatus.memoryFree(c));
            String ip = service != null ? service.getDeviceIpWithPort() : null;
            say(address, ip == null ? "" : "http://" + ip);
            note.setVisibility(View.GONE);
            legend.setVisibility(View.VISIBLE);
        } else {
            say(address, "");
            note.setVisibility(View.VISIBLE);
            legend.setVisibility(View.GONE);
        }
        address.setVisibility(running && address.length() > 0 ? View.VISIBLE : View.GONE);
        copy.setVisibility(address.getVisibility());
        // Who is in: the owner should never have to wonder whether somebody is watching.
        int in = RemoteAuthManager.getInstance(c).signedInCount();
        int watching = RemoteStreamManager.getInstance().watchers.now(SystemClock.elapsedRealtime());
        who.setVisibility(running ? View.VISIBLE : View.GONE);
        say(who, getString(R.string.remote_card_who, watching == 0 ? getString(R.string.remote_card_nobody)
                        : getResources().getQuantityString(R.plurals.remote_watching, watching, watching),
                getResources().getQuantityString(R.plurals.remote_card_signed_in, in, in)));
        who.setTextColor(watching > 0 ? Studio.INK : Studio.INK_FAINT);
        // Cameras cannot change in the middle of a take (the recorder refuses it): grey the row.
        boolean take = SharedPreferencesManager.getInstance(c).isRecordingInProgress();
        lensRow.setEnabled(!take);
        Lens cur = Lenses.current(c, lenses);
        lensRow.setActive(cur == null ? null : cur.id);
        RemoteAuthManager auth = RemoteAuthManager.getInstance(c);
        if (trust.isChecked() && !auth.isTrustOn() && trustShownOn) {   // it turned itself off on another network
            settingTrust = true;
            trust.setChecked(false);
            settingTrust = false;
        }
        trustShownOn = auth.isTrustOn();
    }

    /** Only what changed: a screen that says itself again every second is never quiet for a screen reader. */
    private static void say(TextView t, String words) {
        if (!words.contentEquals(t.getText())) t.setText(words);
    }

    // ---- cameras: the shared row and the shared switch ----

    private List<Lens> readLenses() {
        try {
            return LensList.read(requireContext());
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private void onLensPick(@NonNull String cameraId) {
        Context c = requireContext();
        int i = LensRule.indexOf(lenses, cameraId);
        if (i < 0) return;
        Lens lens = lenses.get(i);
        boolean take = SharedPreferencesManager.getInstance(c).isRecordingInProgress();
        if (take && !Lenses.switchableDuringTake(Lenses.current(c, lenses), lens)) {
            toast(R.string.remote_card_lens_wait);
            return;
        }
        Lenses.switchTo(c, lens, false, take);
        refresh();
    }

    // ---- Trust this Wi-Fi: on the phone only; the location permission is asked only here ----

    private void askToTrust() {
        Context c = requireContext();
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            confirmTrust();
            return;
        }
        StudioDialog.builder(c).kind(DialogKind.PERMISSION)
                .setTitle(R.string.remote_card_trust_why_title)
                .setMessage(R.string.remote_card_trust_why)
                .setPositiveButton(R.string.remote_card_trust_go, (d, w) -> askLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION))
                .setNegativeButton(R.string.remote_card_trust_cancel, (d, w) -> untick())
                .setOnCancelListener(d -> untick())
                .show();
    }

    /** Names the network and says plainly who gets in; only Trust it switches it on. */
    private void confirmTrust() {
        Context c = requireContext();
        RemoteAuthManager auth = RemoteAuthManager.getInstance(c);
        String name = auth.networkName();
        if (name == null || auth.isOnOpenNetwork()) {
            untick();
            toast(name == null ? R.string.remote_card_trust_unknown : R.string.remote_card_trust_open);
            return;
        }
        StudioDialog.builder(c).kind(DialogKind.PERMISSION)
                .setTitle(getString(R.string.remote_card_trust_sure_title, name))
                .setMessage(R.string.remote_card_trust_sure)
                .setPositiveButton(R.string.remote_card_trust_yes, (d, w) -> turnTrustOn())
                .setNegativeButton(R.string.remote_card_trust_cancel, (d, w) -> untick())
                .setOnCancelListener(d -> untick())
                .show();
    }

    private void turnTrustOn() {
        if (!isAdded()) return;
        if (RemoteAuthManager.getInstance(requireContext()).trustThisNetwork()) {
            toast(R.string.remote_card_trust_on);
        } else {
            untick();
            toast(R.string.remote_card_trust_unknown);
        }
    }

    private void untick() {
        settingTrust = true;
        trust.setChecked(false);
        settingTrust = false;
    }

    // ---- small helpers ----

    private void copyAddress() {
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("address", address.getText()));
        toast(R.string.remote_card_copied);
    }

    private void toast(int res) {
        JoyToast.makeText(requireContext(), res, JoyToast.LENGTH_SHORT).show();
    }

    private static String spaced(String c) {
        return c != null && c.length() == 6 ? c.substring(0, 3) + " " + c.substring(3) : c;
    }

    private static LinearLayout.LayoutParams wrap(int left, int topDp, float d) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(topDp * d);
        lp.leftMargin = left;
        return lp;
    }

    private static TextView text(Context c, CharSequence words, float sp, int colour, boolean mono) {
        TextView t = new TextView(c);
        t.setText(words);
        t.setTextSize(sp);
        t.setTextColor(colour);
        if (mono) t.setTypeface(Typeface.MONOSPACE);
        return t;
    }

    /** A flat pill (a setting you can press), with its hover label. */
    private static TextView chip(Context c, CharSequence words, CharSequence hover) {
        float d = c.getResources().getDisplayMetrics().density;
        TextView t = text(c, words, 13f, Studio.INK, false);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Math.round(40 * d));
        t.setPadding(Math.round(16 * d), 0, Math.round(16 * d), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x733F3F46);
        g.setCornerRadius(999f);
        g.setStroke(Math.max(1, Math.round(d)), Studio.LINE);
        t.setBackground(g);
        t.setClickable(true);
        t.setContentDescription(hover);
        TooltipCompat.setTooltipText(t, hover);
        return t;
    }
}
