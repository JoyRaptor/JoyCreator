package cc.joycreator.scan;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.util.HoverLabels;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/** What a code says, and one button that does it. The same card fresh from the camera and for a scan in the Library. */
public final class ScanCard {

    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, FILL = ViewGroup.LayoutParams.MATCH_PARENT;

    private ScanCard() { }

    /** For a scan kept in the Library. */
    public static void open(@NonNull Context c, @NonNull Uri picture) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            Code code = ScanStore.of(app, picture);
            long when = ScanStore.when(picture);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (c instanceof android.app.Activity && (((android.app.Activity) c).isFinishing() || ((android.app.Activity) c).isDestroyed())) return;
                if (code == null) JoyToast.warn(c, R.string.qr_scanner_no_barcode, Toast.LENGTH_LONG).show();
                else show(c, code, when == 0 ? "" : DateUtils.formatDateTime(c, when,
                        DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_ABBREV_ALL), null);
            });
        }, "scan-card").start();
    }

    @NonNull
    static BottomSheetDialog show(@NonNull Context c, @NonNull Code code, @NonNull String foot, Runnable closed) {
        BottomSheetDialog d = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
        SheetKit.install(d, sheet -> {
            BottomSheetBehavior<View> b = BottomSheetBehavior.from(sheet);
            b.setSkipCollapsed(true);
            b.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, dp(c, 14));
        root.setId(R.id.scan_card);
        SheetKit.Header head = SheetKit.header(c, c.getString(code.kind), code.formatWords());
        head.addTrailing(SheetKit.closeButton(c, d::dismiss));
        root.addView(head.view);

        LinearLayout says = new LinearLayout(c);
        says.setGravity(Gravity.CENTER_VERTICAL);
        says.setPadding(dp(c, 16), dp(c, 4), dp(c, 16), dp(c, 4));
        TextView icon = new TextView(c);
        icon.setTypeface(SheetKit.icons(c));
        icon.setText(code.icon);
        icon.setTextSize(26);
        icon.setTextColor(Studio.ARMED);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(SheetKit.pillBackground(c, Studio.SUNK));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        says.addView(icon, new LinearLayout.LayoutParams(dp(c, 52), dp(c, 52)));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(c, 14), 0, 0, 0);
        boolean plain = code.big.equals(code.text);
        TextView big = text(c, code.big, plain && code.text.length() > 40 ? 15 : 19, Studio.INK);
        Type.display(big, Type.EXTRA);
        big.setMaxLines(plain ? 8 : 2);
        big.setTextIsSelectable(plain);
        big.setId(R.id.scan_card_big);
        words.addView(big);
        if (!plain) {
            TextView all = text(c, code.password == null ? code.text : c.getString(R.string.scan_password, code.password), 12.5f, Studio.INK_DIM);
            Type.mono(all, Type.REGULAR);
            all.setMaxLines(5);
            all.setTextIsSelectable(true);
            all.setPadding(0, dp(c, 3), 0, 0);
            words.addView(all);
        }
        says.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1f));
        root.addView(says);

        LinearLayout row = new LinearLayout(c);
        row.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 2));
        if (code.doing != null) {
            View go = SheetKit.pillButton(c, c.getString(code.does), true, v -> go(c, code));
            go.setId(R.id.scan_card_do);
            row.addView(go, new LinearLayout.LayoutParams(0, dp(c, 46), 1f));
        }
        String copied = code.password != null ? code.password : code.text;
        boolean only = code.doing == null;
        View copy = SheetKit.pillButton(c, c.getString(code.password != null ? R.string.scan_copy_password : R.string.scan_copy), only, v -> copy(c, copied, code.password != null));
        copy.setId(R.id.scan_card_copy);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(only ? 0 : WRAP, dp(c, 46), only ? 1f : 0);
        if (!only) lp.setMarginStart(dp(c, 8));
        row.addView(copy, lp);
        TextView share = SheetKit.iconButton(c, "share", Studio.INK, c.getString(R.string.scan_share));
        share.setOnClickListener(v -> start(c, Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code.text), null)));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(c, 46), dp(c, 46));
        sp.setMarginStart(dp(c, 6));
        row.addView(share, sp);
        root.addView(row, new LinearLayout.LayoutParams(FILL, WRAP));

        if (!foot.isEmpty()) {
            TextView f = text(c, foot, 11.5f, Studio.INK_FAINT);
            f.setPadding(dp(c, 18), dp(c, 8), dp(c, 16), 0);
            root.addView(f);
        }
        d.setContentView(SheetKit.fitNavBar(root));
        if (closed != null) d.setOnDismissListener(x -> closed.run());
        HoverLabels.watch(d);
        d.show();
        return d;
    }

    private static void go(Context c, Code code) {
        if (code.password != null && code.does == R.string.scan_do_wifi_page) {
            copy(c, code.password, true);
            JoyToast.makeText(c, c.getString(R.string.scan_wifi_pick, code.big), Toast.LENGTH_LONG).show();
        }
        start(c, code.doing);
    }

    private static void start(Context c, Intent i) {
        try {
            c.startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            JoyToast.warn(c, R.string.scan_no_app, Toast.LENGTH_LONG).show();
        }
    }

    private static void copy(Context c, String what, boolean secret) {
        ClipData clip = ClipData.newPlainText(c.getString(R.string.qr_result_scanned_label), what);
        if (secret && Build.VERSION.SDK_INT >= 33) {            // Android then hides it in its own preview
            PersistableBundle b = new PersistableBundle();
            b.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(b);
        }
        ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(clip);
        JoyToast.done(c, c.getString(R.string.scan_value_copied), Toast.LENGTH_SHORT).show();
    }

    private static TextView text(Context c, CharSequence words, float sp, int colour) {
        TextView t = new TextView(c);
        t.setText(words);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setTypeface(Typeface.DEFAULT);
        t.setEllipsize(TextUtils.TruncateAt.END);
        Type.body(t, Type.REGULAR);
        return t;
    }

    private static int dp(Context c, float v) { return SheetKit.dp(c, v); }
}
