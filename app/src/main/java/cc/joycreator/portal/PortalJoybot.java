package cc.joycreator.portal;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.ai.RoomCard;
import com.fadcam.ui.faditor.ai.RoomChat;
import com.fadcam.ui.faditor.ai.joybot.FlowRow;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * Joybot's badge in Joy Portal: his chat over the page, with what this page can set as a card in the conversation (the owner, 12-27).
 * The page says which rows there are and does what a touch asks for (portal/LOOK.md, "What Joybot can set"); this only draws them.
 * Main thread only. The rows are not kept and no AI gets them.
 */
final class PortalJoybot implements RoomCard.Rows {

    /** So long a switch shows what was touched while the page has not answered. */
    private static final long ANSWER_MS = 3_000;

    interface Page { void event(@NonNull String name, @NonNull Object data); }

    private final Activity room;
    private final PortalHub hub;
    private final Page page;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final PortalJoybotRows rows = new PortalJoybotRows();
    final RoomChat chat;
    private boolean open;
    @Nullable private Intent shown;

    /** @param work what makes room for his chat; null: the page does that itself */
    PortalJoybot(@NonNull Activity room, @Nullable View work, @NonNull PortalHub hub, @NonNull Page page) {
        this.room = room;
        this.hub = hub;
        this.page = page;
        chat = new RoomChat(room, new RoomChat.Room() {
            @Nullable @Override public View workArea() { return work; }

            @Override public void chatClosed() { closed(); }

            @Override public void chatLeaves() { page.event("joybot_leaves", new JSONObject()); }
        });
        RoomCard.give(IdeaEngine.Room.PORTAL, this);
    }

    /** The page's {@code joybot}: opens his chat with these rows. {@code web} is where the page's own numbers count from. */
    void open(@NonNull JSONObject args, @NonNull View web) {
        RoomCard.give(IdeaEngine.Room.PORTAL, this);    // another of Portal's pages may have had him since
        rows.begin(args);
        if (!open) {
            open = true;
            hub.acquire();                        // on a phone held upright the chat is a screen of its own, and Portal stops under it
        }
        Intent go = new Intent(room, ChatAssistantActivity.class).putExtra(ChatAssistantActivity.EXTRA_ROOM, "PORTAL");
        shown = go;
        JSONArray from = args.optJSONArray("from");
        if (from != null && from.length() == 4) {
            float d = room.getResources().getDisplayMetrics().density;
            int[] at = new int[2];
            web.getLocationOnScreen(at);
            int x = at[0] + Math.round(from.optInt(0) * d), y = at[1] + Math.round(from.optInt(1) * d);
            go.setSourceBounds(new Rect(x, y, x + Math.round(from.optInt(2) * d), y + Math.round(from.optInt(3) * d)));
        }
        chat.open(null, go, 0f);
    }

    /** His sign stands somewhere else now: there he flies home to. */
    void seat(@NonNull View sign) {
        if (shown == null || sign.getWidth() == 0) return;
        int[] at = new int[2];
        sign.getLocationOnScreen(at);
        shown.setSourceBounds(new Rect(at[0], at[1], at[0] + sign.getWidth(), at[1] + sign.getHeight()));
    }

    /** The page's {@code joybot_rows}: how it is now. */
    void update(@NonNull JSONObject args) {
        rows.update(args);
        again();
    }

    /** Portal is in front again: a chat that was a screen of its own has gone. */
    void onResume() {
        chat.onResume();
        if (open && !chat.isOpen()) closed();
    }

    void onDestroy() {
        main.removeCallbacksAndMessages(null);
        chat.onDestroy();
        if (open) {
            open = false;
            hub.release();
        }
        RoomCard.gone(IdeaEngine.Room.PORTAL, this);
    }

    private void closed() {
        if (!open) return;
        open = false;
        hub.release();
        page.event("joybot_closed", new JSONObject());
    }

    private void again() { RoomCard.changed(IdeaEngine.Room.PORTAL); }

    private void set(@NonNull String id, @Nullable Object value) { set(id, value, null); }

    /** @param keep the ticks that were left in a question that had some */
    private void set(@NonNull String id, @Nullable Object value, @Nullable JSONArray keep) {
        try {
            page.event("joybot_set", new JSONObject().put("id", id).putOpt("value", value).putOpt("keep", keep));
        } catch (JSONException e) {
            com.fadcam.FLog.e("Portal", "Joybot's row", e);
        }
    }

    // ── the card ─────────────────────────────────────────────────────────────

    @NonNull @Override public CharSequence title(@NonNull Context c) { return rows.shown().say; }

    @Nullable @Override public View rows(@NonNull Context c, @NonNull RoomCard.Leave leave) {
        PortalJoybotRows.Card card = rows.shown();
        if (card.rows.isEmpty()) return null;
        LinearLayout box = column(c);
        box.setPadding(0, SheetKit.dp(c, 6), 0, 0);
        if (!rows.wrong.isEmpty()) {
            TextView w = text(c, rows.wrong, 13, Studio.CAREFUL);
            w.setPadding(0, 0, 0, SheetKit.dp(c, 6));
            w.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            box.addView(w);
        }
        RoomCard.Leave away = act -> leave.then(() -> RoomCard.whenInFront(room, act));
        if (rows.everything) {
            TextView back = line(c, "‹  " + c.getString(R.string.portal_joybot_back), Studio.INK);
            back.setContentDescription(c.getString(R.string.portal_joybot_back));
            back.setOnClickListener(v -> {
                rows.showPage();
                again();
            });
            box.addView(back);
        }
        fill(c, box, card.rows, away);
        if (rows.hasMore()) {
            LinearLayout more = pair(c, c.getString(R.string.portal_joybot_all), "›", "");
            more.setOnClickListener(v -> {
                rows.showAll();
                again();
            });
            box.addView(more);
        }
        return box;
    }

    private void fill(Context c, LinearLayout box, List<PortalJoybotRows.Row> list, RoomCard.Leave away) {
        for (PortalJoybotRows.Row r : list) {
            boolean unfolded = rows.open.contains(r.id);
            switch (r.kind) {
                case PortalJoybotRows.SWITCH:
                    box.addView(toggle(c, r));
                    break;
                case PortalJoybotRows.CHOICE:
                    box.addView(folding(c, r, list, unfolded));
                    if (unfolded) box.addView(choices(c, r));
                    break;
                case PortalJoybotRows.GROUP:
                    box.addView(folding(c, r, list, unfolded));
                    if (unfolded) {
                        LinearLayout in = column(c);
                        in.setPadding(SheetKit.dp(c, 14), 0, 0, SheetKit.dp(c, 6));
                        fill(c, in, r.rows, away);
                        box.addView(in);
                    }
                    break;
                case PortalJoybotRows.GO: {
                    LinearLayout go = pair(c, r.words, "›", r.note);
                    go.setOnClickListener(v -> away.then(() -> set(r.id, null)));
                    box.addView(go);
                    break;
                }
                case PortalJoybotRows.DO: {
                    TextView does = line(c, r.words, Studio.INK);
                    does.setOnClickListener(v -> set(r.id, null));
                    box.addView(does);
                    break;
                }
                case PortalJoybotRows.LEVEL:
                    box.addView(level(c, r));
                    break;
                case PortalJoybotRows.ASK:
                    if (unfolded) {
                        View q = question(c, r);
                        box.addView(q);
                        if (r.id.equals(asked)) q.post(() -> inSight(q));
                        asked = "";
                    } else {
                        TextView ask = line(c, r.words, Studio.INK);
                        ask.setOnClickListener(v -> {
                            asked = r.id;
                            rows.fold(r, list);
                            again();
                        });
                        box.addView(ask);
                    }
                    break;
                default: {                        // something is missing; its button leads to a page of Android's
                    TextView need = text(c, r.words, 13, Studio.INK_DIM);
                    need.setPadding(0, SheetKit.dp(c, 6), 0, SheetKit.dp(c, 6));
                    box.addView(need);
                    if (!r.yes.isEmpty()) box.addView(button(c, r.yes, false, v -> away.then(() -> set(r.id, null))));
                }
            }
        }
    }

    /** A slider, 0 to 100. What it sets is to be seen while the finger moves, so nothing is drawn anew here meanwhile. */
    private View level(Context c, PortalJoybotRows.Row r) {
        LinearLayout box = column(c);
        int at = 0;
        try {
            at = Integer.parseInt(r.now);
        } catch (NumberFormatException e) {
            com.fadcam.FLog.w("Portal", "a level without a number");
        }
        LinearLayout head = pair(c, r.words, at + "%", r.note);
        box.addView(head);
        TextView says = said(head, at + "%");
        android.widget.SeekBar s = new android.widget.SeekBar(c);
        s.setMax(100);
        s.setProgress(at);
        s.setContentDescription(r.words);
        s.setProgressTintList(ColorStateList.valueOf(Studio.ARMED));
        s.setThumbTintList(ColorStateList.valueOf(Studio.INK));
        s.setMinimumHeight(SheetKit.dp(c, 40));
        s.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar bar, int to, boolean his) {
                if (!his) return;
                r.now = String.valueOf(to);
                if (says != null) says.setText(to + "%");
                set(r.id, to);
            }

            @Override public void onStartTrackingTouch(android.widget.SeekBar bar) {
                bar.getParent().requestDisallowInterceptTouchEvent(true);
            }

            @Override public void onStopTrackingTouch(android.widget.SeekBar bar) { }
        });
        box.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SheetKit.dp(c, 40)));
        return box;
    }

    /** The words at the right of such a row, to be changed while a finger moves. */
    @Nullable private static TextView said(ViewGroup in, String words) {
        for (int i = 0; i < in.getChildCount(); i++) {
            View v = in.getChildAt(i);
            if (v instanceof TextView && words.contentEquals(((TextView) v).getText())) return (TextView) v;
            TextView deeper = v instanceof ViewGroup ? said((ViewGroup) v, words) : null;
            if (deeper != null) return deeper;
        }
        return null;
    }

    private View toggle(Context c, PortalJoybotRows.Row r) {
        boolean on = rows.isOn(r);
        LinearLayout row = pair(c, r.words, null, r.note);
        SwitchCompat s = new SwitchCompat(c);
        s.setChecked(on);
        s.setClickable(false);
        s.setFocusable(false);
        s.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        s.setThumbTintList(ColorStateList.valueOf(on ? Studio.INK : Studio.INK_DIM));
        s.setTrackTintList(ColorStateList.valueOf(on ? Studio.ARMED : Studio.OFF));
        row.addView(s);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(@NonNull View v, @NonNull AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(v, info);
                info.setClassName("android.widget.Switch");
                info.setCheckable(true);
                info.setChecked(on);
            }
        });
        row.setOnClickListener(v -> {
            rows.touch(r.id, !on);
            again();
            set(r.id, !on);
            main.postDelayed(() -> {
                if (rows.forget(r.id)) again();
            }, ANSWER_MS);
        });
        return row;
    }

    /** Words, what it is now, and an arrow: a tap unfolds or folds it. */
    private View folding(Context c, PortalJoybotRows.Row r, List<PortalJoybotRows.Row> beside, boolean unfolded) {
        String now = r.nowWords();
        LinearLayout row = pair(c, r.words, (now.isEmpty() ? "" : now + "  ") + (unfolded ? "⌃" : "⌄"), r.note);
        row.setContentDescription(now.isEmpty() ? r.words : r.words + ", " + now);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(@NonNull View v, @NonNull AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(v, info);
                info.setClassName("android.widget.Button");
                info.addAction(unfolded ? AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE
                        : AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND);
            }

            @Override public boolean performAccessibilityAction(@NonNull View v, int action, @Nullable android.os.Bundle a) {
                if (action == AccessibilityNodeInfo.ACTION_EXPAND || action == AccessibilityNodeInfo.ACTION_COLLAPSE) {
                    return v.performClick();
                }
                return super.performAccessibilityAction(v, action, a);
            }
        });
        row.setOnClickListener(v -> {
            rows.fold(r, beside);
            again();
        });
        return row;
    }

    private View choices(Context c, PortalJoybotRows.Row r) {
        FlowRow row = new FlowRow(c, SheetKit.dp(c, 6));
        row.setPadding(0, 0, 0, SheetKit.dp(c, 8));
        for (String[] v : r.choices) {
            boolean is = v[0].equals(r.now);
            TextView b = button(c, v[1], is, x -> {
                rows.open.remove(r.id);
                again();
                if (!is) set(r.id, v[0]);
            });
            b.setSelected(is);
            row.addView(b);
        }
        return row;
    }

    /** The question that was opened just now: the chat moves until all of it can be seen, once. */
    private String asked = "";

    /** All of {@code q} clear of Joybot, who stands at the foot of the chat, so that no answer lies under him. */
    private static void inSight(View q) {
        android.view.ViewParent p = q.getParent();
        while (p != null && !(p instanceof android.widget.ScrollView)) p = p.getParent();
        if (p == null) return;
        android.widget.ScrollView chat = (android.widget.ScrollView) p;
        Rect at = new Rect(0, 0, q.getWidth(), q.getHeight());
        chat.offsetDescendantRectToMyCoords(q, at);
        int bottom = at.bottom + chat.getChildAt(0).getPaddingBottom() + chat.getPaddingBottom() - chat.getHeight();
        if (bottom > chat.getScrollY()) chat.smoothScrollTo(0, Math.min(bottom, at.top));
    }

    /** What cannot be taken back is asked in its place, by name. */
    private View question(Context c, PortalJoybotRows.Row r) {
        LinearLayout box = column(c);
        box.setPadding(0, SheetKit.dp(c, 6), 0, SheetKit.dp(c, 8));
        TextView q = text(c, r.sure, 14, Studio.INK);
        q.setPadding(0, 0, 0, SheetKit.dp(c, 8));
        q.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(q);
        if (!r.ticks.isEmpty()) {
            TextView asks = text(c, r.asks, 14, Studio.INK);
            box.addView(asks);
            for (String[] t : r.ticks) box.addView(tick(c, t));
            box.addView(new View(c), new LinearLayout.LayoutParams(1, SheetKit.dp(c, 8)));
        }
        FlowRow row = new FlowRow(c, SheetKit.dp(c, 6));
        TextView yes = button(c, r.yes, false, v -> {
            rows.open.remove(r.id);
            again();
            set(r.id, "yes", rows.keeps(r));
        });
        yes.setTextColor(Studio.DANGER);
        // The safe one lies where the finger just was.
        row.addView(button(c, r.no, false, v -> {
            rows.open.remove(r.id);
            again();
        }));
        row.addView(yes);
        if (!r.other.isEmpty()) {
            TextView other = button(c, r.other, false, v -> {
                rows.open.remove(r.id);
                again();
                set(r.id, "other", rows.keeps(r));
            });
            other.setTextColor(Studio.DANGER);
            row.addView(other);
        }
        box.addView(row);
        return box;
    }

    /** One of those that came along: ticked, it stays. */
    private View tick(Context c, String[] t) {
        android.widget.CheckBox b = new android.widget.CheckBox(c);
        boolean on = rows.kept(t[0]);
        b.setText(t[1]);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTextColor(on ? Studio.INK : Studio.INK_DIM);
        b.setButtonTintList(ColorStateList.valueOf(on ? Studio.ARMED : Studio.INK_DIM));
        b.setMinHeight(SheetKit.dp(c, 44));
        b.setPadding(SheetKit.dp(c, 8), 0, 0, 0);
        b.setChecked(on);
        b.setOnCheckedChangeListener((v, is) -> {
            rows.tick(t[0]);
            v.setTextColor(is ? Studio.INK : Studio.INK_DIM);
            v.setButtonTintList(ColorStateList.valueOf(is ? Studio.ARMED : Studio.INK_DIM));
        });
        return b;
    }

    // ── its parts ────────────────────────────────────────────────────────────

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static TextView text(Context c, CharSequence words, int sp, int colour) {
        TextView t = new TextView(c);
        t.setText(words);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        return t;
    }

    /** A row that is only words, 48 dp high. */
    private static TextView line(Context c, CharSequence words, int colour) {
        TextView t = text(c, words, 14, colour);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        t.setMinHeight(SheetKit.dp(c, 48));
        t.setClickable(true);
        t.setFocusable(true);
        SheetKit.press(t);
        return t;
    }

    /** Words with a small line under them, and something short at the end. */
    private static LinearLayout pair(Context c, String words, @Nullable String end, String note) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(SheetKit.dp(c, 48));
        row.setClickable(true);
        row.setFocusable(true);
        LinearLayout left = column(c);
        left.setPadding(0, SheetKit.dp(c, 6), SheetKit.dp(c, 10), SheetKit.dp(c, 6));
        left.addView(text(c, words, 14, Studio.INK));
        if (!note.isEmpty()) left.addView(text(c, note, 12, Studio.INK_DIM));
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (end != null) {
            TextView e = text(c, end, 13, Studio.INK_DIM);
            e.setMaxWidth(SheetKit.dp(c, 150));
            e.setGravity(Gravity.END);
            row.addView(e);
        }
        SheetKit.press(row);
        return row;
    }

    private static TextView button(Context c, String words, boolean lit, View.OnClickListener tap) {
        TextView b = SheetKit.pillButton(c, words, false, tap);
        if (lit) {
            b.setBackground(SheetKit.pillBackground(c, Studio.ARMED));
            b.setTextColor(Studio.ON_GO);
        } else {
            b.setBackground(SheetKit.pillBackground(c, Studio.PRESSED));
        }
        b.setMinHeight(SheetKit.dp(c, 44));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMarginEnd(SheetKit.dp(c, 12));
        b.setLayoutParams(p);
        return b;
    }
}
