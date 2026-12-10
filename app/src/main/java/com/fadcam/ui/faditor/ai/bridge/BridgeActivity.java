package com.fadcam.ui.faditor.ai.bridge;


import com.fadcam.ui.dialogkit.JoyToast;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;

/**
 * "Connect your computer" (BOT-6): opens the bridge and shows how to point Claude Code, Codex or any
 * MCP client at it. Nothing goes through us.
 *
 * <p>Open, it is drawn in the owner's picks (BOT6-e, 12-10; tasks/design/UI-Joybot-pairing-flight-sends-options.html,
 * phone A): a row of AI tabs (A3), the code and one copy line leading (A1), the command and the sentence to say
 * (A4), the round-dot gradient QR with Joybot's face in it (A2, A6), and the tablet note (A7). Once a computer is
 * connected Joybot's orb wears a plug ({@link BridgePlugBadge}, A5) whose tap offers Stop. Stop and New code stay
 * at the foot of this screen and on the notification.</p>
 */
public class BridgeActivity extends AppCompatActivity implements BridgeService.Watcher {

    public static final String EXTRA_PROJECT = "project_id";
    public static final String EXTRA_ROOM = "room";

    /** The QR's size as drawn (A1: the code leads, the QR sits under it), and its size after a tap. */
    private static final int QR_DP = 150;
    private static final int QR_BIG_DP = 260;

    private LinearLayout col;
    private BridgePairViews views;
    @Nullable private String projectId;
    @NonNull private IdeaEngine.Room room = IdeaEngine.Room.LOBBY;
    private boolean showMore;
    private boolean bigQr;
    @Nullable private String qrKey;
    @Nullable private Bitmap qrBitmap;

    public static Intent intent(@NonNull Context c, @Nullable String projectId, @NonNull IdeaEngine.Room room) {
        return new Intent(c, BridgeActivity.class).putExtra(EXTRA_PROJECT, projectId).putExtra(EXTRA_ROOM, room.name());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BridgePairViews.GROUND);
        projectId = getIntent().getStringExtra(EXTRA_PROJECT);
        try {
            String r = getIntent().getStringExtra(EXTRA_ROOM);
            if (r != null) room = IdeaEngine.Room.valueOf(r);
        } catch (IllegalArgumentException ignored) { }
        views = new BridgePairViews(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BridgePairViews.GROUND);
        scroll.setFillViewport(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(20), dp(18), dp(18));
        scroll.addView(col);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        BridgeService.watch(this);
    }

    @Override
    protected void onPause() {
        BridgeService.watch(null);
        super.onPause();
    }

    @Override
    public void changed(@NonNull BridgeService.State s) {
        if (isFinishing()) return;
        col.removeAllViews();
        header();
        if (!s.on) {
            off(s);
        } else {
            on(s);
        }
    }

    private void header() {
        TextView back = text("‹  Back", 14, Studio.INK_DIM, false);
        back.setPadding(0, 0, 0, dp(10));
        back.setOnClickListener(v -> finish());
        TooltipCompat.setTooltipText(back, "Back to Joybot");
        col.addView(back);
        col.addView(text("Connect your computer", 22, BridgePairViews.INK, true));
        TextView sub = text(getString(R.string.bridge_pair_sub), 13, Studio.INK_DIM, false);
        sub.setPadding(0, dp(2), 0, dp(12));
        col.addView(sub);
    }

    private void off(@NonNull BridgeService.State s) {
        if (s.problem != null) {
            TextView p = text(s.problem, 14, Studio.CAREFUL, false);
            p.setPadding(0, 0, 0, dp(12));
            col.addView(p);
        }
        String addr = BridgeAddress.wifi(this);
        if (addr == null) {
            TextView w = text("Your phone isn't on Wi-Fi right now. Join the same Wi-Fi as your computer, or plug in a USB "
                    + "cable (see “More ways” once it's open).", 14, Studio.CAREFUL, false);
            w.setPadding(0, 0, 0, dp(12));
            col.addView(w);
        }
        // The emulator scripts tap this button by its words: keep "Open the door".
        col.addView(goButton("Open the door", "Let your computer's AI use Joybot's tools until you tap Stop",
                v -> BridgeService.start(this, projectId, room)));
        TextView note = text("While it's open, a notification shows it, with Stop on it, and Joybot wears a plug once "
                + "your computer is in. Locked things stay locked, deletes wait for your tap here, and every burst of "
                + "changes is one Undo.", 13, Studio.INK_FAINT, false);
        note.setPadding(0, dp(14), 0, 0);
        col.addView(note);
    }

    private void on(@NonNull BridgeService.State s) {
        String addr = BridgeAddress.wifi(this);
        String host = addr == null ? "localhost" : addr;
        String url = "http://" + host + ":" + s.port + "/mcp";
        String say = BridgeWords.sayThis(url, s.code);

        // A3: which AI (remembered; most people use one and never switch).
        ComputerAi.Kind ai = chosenAi();
        col.addView(views.tabs(ai, k -> { keepAi(k); changed(BridgeService.state()); }));

        // A1: the code leads, then where things stand.
        col.addView(views.code(s.code));
        boolean in = s.connectedTo != null;
        String status = in ? getString(R.string.bridge_pair_connected, s.connectedTo)
                : getString(R.string.bridge_pair_waiting) + "  ·  "
                + (addr == null ? getString(R.string.bridge_pair_no_wifi) : host + ":" + s.port);
        TextView st = text(status, 12.5f, in ? Studio.GO : Studio.INK_FAINT, in);
        st.setGravity(Gravity.CENTER_HORIZONTAL);
        st.setPadding(0, 0, 0, dp(6));
        col.addView(st);

        // A4: the line to paste for the chosen AI, and the sentence any AI can act on.
        String[] paste = BridgeWords.pasteFor(ai, url, s.port, s.code);
        col.addView(views.line(paste[1], v -> copy(paste[1])));
        col.addView(views.where(paste[0]));
        col.addView(views.tell(BridgeWords.tellShort(url, s.code), v -> copy(say)));

        // A2 + A6: the QR (it holds the sentence), Joybot in its middle.
        int size = bigQr ? Math.min(QR_BIG_DP, Math.round(getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density) - 36) : QR_DP;
        col.addView(views.qr(qr(say, size), size, bigQr, v -> { bigQr = !bigQr; changed(BridgeService.state()); }));

        // A7: the phone shows the QR, a tablet would scan it; the tablet's scanner isn't built, and the note says so.
        col.addView(views.card(getString(R.string.bridge_pair_tablet)));

        // More ways: the USB cable, and what the computer did.
        TextView more = text((showMore ? "▾  " : "▸  ") + getString(R.string.bridge_pair_more), 13, Studio.INK_DIM, true);
        more.setPadding(0, dp(14), 0, dp(4));
        more.setOnClickListener(v -> { showMore = !showMore; changed(BridgeService.state()); });
        BridgePairViews.label(more, getString(R.string.bridge_pair_more_hover));
        col.addView(more);
        if (showMore) more(s);

        // Pushes Stop and the foot to the bottom of a tall screen (the page's foot sits at the bottom).
        col.addView(new View(this), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setPadding(0, dp(16), 0, dp(10));
        bottom.addView(pill("Stop", "Close the door: your computer can't use Joybot's tools any more", v -> BridgeService.stop(this)));
        bottom.addView(pill("New code", "A new code; your computer will need the new words", v -> {
            BridgeService.forgetCode(this);
            BridgeService.stop(this);
            JoyToast.makeText(this, com.fadcam.R.string.bridge_new_code, Toast.LENGTH_SHORT).show();
        }));
        bottom.addView(pill(getString(R.string.bridge_pair_send), getString(R.string.bridge_pair_send_hover), v -> share(say)));
        HorizontalScrollView bs = new HorizontalScrollView(this);
        bs.setHorizontalScrollBarEnabled(false);
        bs.addView(bottom);
        col.addView(bs);
        col.addView(text(getString(R.string.bridge_pair_foot), 11.5f, Studio.INK_FAINT, false));
    }

    private void more(@NonNull BridgeService.State s) {
        String[] usb = BridgeWords.usb(s.port);
        TextView h = text(usb[0], 13, Studio.LABEL, true);
        h.setPadding(0, dp(8), 0, dp(4));
        col.addView(h);
        TextView cmd = text(usb[1], 12, Studio.DRAWER_INK, false);
        cmd.setTypeface(Typeface.MONOSPACE);
        cmd.setTextIsSelectable(true);
        GradientDrawable cb = new GradientDrawable();
        cb.setColor(BridgePairViews.S2);
        cb.setCornerRadius(dp(8));
        cmd.setBackground(cb);
        cmd.setPadding(dp(10), dp(8), dp(10), dp(8));
        cmd.setOnLongClickListener(v -> { copy(usb[1]); return true; });
        col.addView(cmd);
        if (!s.lines.isEmpty()) {
            TextView w = text("What happened", 13, Studio.LABEL, true);
            w.setPadding(0, dp(14), 0, dp(4));
            col.addView(w);
            for (int i = s.lines.size() - 1; i >= Math.max(0, s.lines.size() - 12); i--) {
                col.addView(text(s.lines.get(i), 13, Studio.INK_DIM, false));
            }
        }
    }

    /** The QR, drawn once per sentence and size (the screen redraws on every bridge event). */
    @Nullable
    private Bitmap qr(@NonNull String say, int sizeDp) {
        String key = sizeDp + "|" + say;
        if (!key.equals(qrKey) || qrBitmap == null) {
            qrBitmap = BridgeQr.draw(this, say, dp(sizeDp), BridgePairViews.GROUND);
            qrKey = key;
        }
        return qrBitmap;
    }

    @NonNull
    private ComputerAi.Kind chosenAi() {
        ComputerAi.Kind k = ComputerAi.Kind.named(getSharedPreferences("joy_bridge_pair", MODE_PRIVATE).getString("ai", null));
        return k == null ? BridgeWords.TABS[0] : k;
    }

    private void keepAi(@NonNull ComputerAi.Kind k) {
        getSharedPreferences("joy_bridge_pair", MODE_PRIVATE).edit().putString("ai", k.name()).apply();
    }

    // ── small views ──

    @NonNull
    private TextView text(@NonNull String s, float sp, int color, boolean bold) {
        return views.text(s, sp, color, bold);
    }

    @NonNull
    private TextView pill(@NonNull String label, @NonNull String hint, @NonNull View.OnClickListener l) {
        TextView b = text(label, 14, Studio.INK, true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Studio.PRESSED);
        bg.setCornerRadius(dp(18));
        b.setBackground(bg);
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
        lp.setMarginEnd(dp(8));
        b.setLayoutParams(lp);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(l);
        TooltipCompat.setTooltipText(b, hint);
        b.setContentDescription(label + ". " + hint);
        return b;
    }

    @NonNull
    private TextView goButton(@NonNull String label, @NonNull String hint, @NonNull View.OnClickListener l) {
        TextView b = text(label, 16, Studio.ON_GO, true);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Studio.GO, Studio.GO_END});
        bg.setCornerRadius(dp(24));
        b.setBackground(bg);
        b.setGravity(Gravity.CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
        b.setOnClickListener(l);
        TooltipCompat.setTooltipText(b, hint);
        b.setContentDescription(label + ". " + hint);
        return b;
    }

    private void copy(@NonNull String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Joy Creator bridge", s));
        JoyToast.done(this, com.fadcam.R.string.bridge_copied, Toast.LENGTH_SHORT).show();
    }

    private void share(@NonNull String s) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s);
        try {
            startActivity(Intent.createChooser(send, "Send to your computer"));
        } catch (Exception e) {
            copy(s);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
