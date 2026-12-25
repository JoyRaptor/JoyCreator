package cc.joycreator.fleet;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.library.LibraryViews;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adding a phone (pick A3): the ones nearby by name, and a place to type the number a phone shows when the Wi-Fi does
 * not let phones find each other. Then the four figures both phones show: this owner is asked whether they are the same,
 * as the other one is, and the sheet waits for the other answer.
 */
public final class AddPhoneSheet implements FleetJoin.Told {

    /** A phone keypad has no colon: whatever it does have may stand before the last part. */
    private static final Pattern NUMBER = Pattern.compile("(\\d{1,3}(?:\\.\\d{1,3}){3})(?:[:;,*#_/ -]+(\\d{1,5}))?");

    private final Context c;
    private final FleetBase base;
    private final BottomSheetDialog sheet;
    private final LinearLayout list, looking, asking;
    private final TextView askingWords, number;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String shown = "\n";
    private boolean busy;
    @Nullable private AlertDialog question;

    public static void show(@NonNull Context c) {
        new AddPhoneSheet(c).open();
    }

    private AddPhoneSheet(Context c) {
        this.c = c;
        base = FleetBase.of(c);
        sheet = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
        LinearLayout all = column();
        all.setPadding(dp(16), 0, dp(16), dp(20));
        all.addView(SheetKit.grab(c));
        TextView title = words(c.getString(R.string.fleet_near_title), 16f, Studio.INK);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, dp(6), 0, dp(8));
        all.addView(title);

        looking = column();
        list = column();
        looking.addView(list);
        LinearLayout typed = new LinearLayout(c);
        typed.setGravity(Gravity.CENTER_VERTICAL);
        EditText box = new EditText(c);
        box.setSingleLine(true);
        box.setHint(R.string.fleet_type_hint);
        box.setInputType(InputType.TYPE_CLASS_PHONE);
        box.setTextSize(14);
        box.setTextColor(Studio.INK);
        box.setHintTextColor(Studio.INK_FAINT);
        box.setBackground(LibraryViews.fill(Studio.RAISED, dp(99)));
        box.setPadding(dp(16), dp(10), dp(16), dp(10));
        typed.addView(box, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView go = SheetKit.pillButton(c, c.getString(R.string.fleet_near_let), false, v -> {
            Matcher m = NUMBER.matcher(box.getText().toString().trim());
            int port = m.matches() && m.group(2) != null ? Integer.parseInt(m.group(2)) : FleetServer.FIRST_PORT;
            if (!m.matches() || port < 1 || port > 65535) {
                JoyToast.warn(c, R.string.fleet_type_bad, JoyToast.LENGTH_LONG).show();
                return;
            }
            ask(m.group(1), port);
        });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2);
        gl.setMarginStart(dp(8));
        typed.addView(go, gl);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = dp(14);
        looking.addView(typed, tl);
        all.addView(looking);

        asking = column();
        asking.setGravity(Gravity.CENTER_HORIZONTAL);
        askingWords = words("", 14f, Studio.INK_DIM);
        askingWords.setGravity(Gravity.CENTER);
        askingWords.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        asking.addView(askingWords);
        number = words("", 34f, Studio.INK);
        number.setLetterSpacing(0.16f);
        number.setGravity(Gravity.CENTER);
        number.setPadding(0, dp(6), 0, dp(10));
        asking.addView(number);
        asking.addView(SheetKit.pillButton(c, c.getString(R.string.fleet_cancel), false, v -> back()),
                new LinearLayout.LayoutParams(-2, -2));
        asking.setVisibility(View.GONE);
        all.addView(asking);

        sheet.setContentView(SheetKit.fitNavBar(all));
        SheetKit.install(sheet, null);
        sheet.setOnDismissListener(d -> {
            main.removeCallbacksAndMessages(null);
            closeQuestion();
            base.stopJoining();
        });
    }

    private void open() {
        sheet.show();
        main.post(new Runnable() {
            @Override
            public void run() {
                paint();
                main.postDelayed(this, 500L);
            }
        });
    }

    private void paint() {
        if (busy) return;
        List<FleetBase.Near> near = base.near();
        StringBuilder now = new StringBuilder();
        for (FleetBase.Near n : near) now.append(n.id).append(n.name).append(n.host).append(n.port).append(' ');
        if (now.toString().equals(shown)) return;                    // rows stay put under a finger
        shown = now.toString();
        list.removeAllViews();
        if (near.isEmpty()) {
            TextView none = words(c.getString(R.string.fleet_near_none), 13f, Studio.INK_FAINT);
            none.setLineSpacing(0, 1.2f);
            list.addView(none);
            return;
        }
        for (FleetBase.Near n : near) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(SheetKit.ROW_MIN_H_DP));
            row.addView(words(n.name, SheetKit.ROW_SP, Studio.INK), new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(SheetKit.pillButton(c, c.getString(R.string.fleet_near_let), false, v -> ask(n.host, n.port)));
            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void ask(String host, int port) {
        if (base.full()) {
            onNot("full");
            return;
        }
        busy = true;
        android.view.inputmethod.InputMethodManager keys = c.getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (keys != null) keys.hideSoftInputFromWindow(looking.getWindowToken(), 0);
        looking.setVisibility(View.GONE);
        asking.setVisibility(View.VISIBLE);
        askingWords.setText(R.string.fleet_asking);
        number.setText("");
        base.join(host, port, this);
    }

    private void closeQuestion() {
        if (question != null) question.dismiss();
        question = null;
    }

    private void back() {
        closeQuestion();
        base.stopJoining();
        busy = false;
        asking.setVisibility(View.GONE);
        looking.setVisibility(View.VISIBLE);
    }

    @Override
    public void onNumber(@NonNull FleetJoin join) {
        question = StudioDialog.builder(c).kind(DialogKind.PERMISSION)
                .setTitle(R.string.fleet_same_title)
                .setMessage(c.getString(R.string.fleet_same, join.number(), join.name()))
                .setPositiveButton(R.string.fleet_same_yes, (d, w) -> same(join))
                .setNegativeButton(R.string.fleet_ask_no, (d, w) -> back())
                .setOnCancelListener(d -> back())
                .show();
    }

    /** Yes, about exactly the number that was asked about. The figures stay in sight until the other phone answers. */
    private void same(FleetJoin join) {
        question = null;
        if (!join.yes()) return;                              // too late: the word about that is on its way
        askingWords.setText(c.getString(R.string.fleet_number, join.name()));
        number.setText(join.number());
    }

    @Override
    public void onJoined(@NonNull String name) {
        sheet.dismiss();
        JoyToast.done(c, c.getString(R.string.fleet_joined, name), JoyToast.LENGTH_SHORT).show();
    }

    @Override
    public void onNot(@NonNull String why) {
        int w;
        switch (why) {
            case "no": w = R.string.fleet_not_no; break;
            case "busy": w = R.string.fleet_not_busy; break;
            case "late": w = R.string.fleet_not_late; break;
            case "slow": w = R.string.fleet_not_slow; break;
            case "changed": w = R.string.fleet_not_changed; break;
            case "full": w = R.string.fleet_not_full; break;
            case "closed": w = R.string.fleet_not_closed; break;
            default: w = R.string.fleet_not_away; break;
        }
        back();
        JoyToast.makeText(c, w, JoyToast.LENGTH_LONG).show();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return l;
    }

    private TextView words(CharSequence s, float sp, int colour) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        return t;
    }

    private int dp(float v) {
        return SheetKit.dp(c, v);
    }
}
