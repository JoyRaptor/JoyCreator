package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.Looks;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * The saved looks shelf (AVA-j, the owner's decision of 12-10, "looks A"): "Save this look" first, then a card per look (the Menu's own
 * cards, 96 x 124 dp, {@link MenuShelf}), each a picture of the character wearing it. Tap a card: the character wears it (one undo
 * step); hold it: Rename, Remove. ONE component in two places: open in the Menu, and folded on the stage behind a caret that twirls
 * it open and shut (not a separate chip row).
 */
public final class LooksShelf extends LinearLayout {

    /** What the shelf asks of the room. */
    public interface Host {
        /** The character on the stage (null: none). */
        CharacterDoc character();

        /** The buttons on now and the mood (a card is ringed while the character wears its look). */
        List<String> buttonsOn();

        String mood();

        /** "Save this look": the character as it is now, a new look (one undo step). */
        void saveLook();

        /** Wear a look (one undo step). */
        void wear(String lookId);

        void renameLook(String lookId, String name);

        void removeLook(String lookId);
    }

    private static final String CARET_SHUT = "chevron_right", CARET_OPEN = "expand_more";

    private final Host host;
    private final boolean foldable;
    private final Runnable afterWear;
    private final float dp;
    private final TextView caret;
    private final LinearLayout head;
    private final HorizontalScrollView scroll;
    private final LinearLayout row;
    private boolean open;

    /**
     * @param foldable  true on the stage: folded behind the caret until tapped; false in the Menu: always open
     * @param afterWear run after a card is worn (the Menu closes so the stage shows it); may be null
     */
    public LooksShelf(Context c, Host host, boolean foldable, Runnable afterWear) {
        super(c);
        this.host = host;
        this.foldable = foldable;
        this.afterWear = afterWear;
        dp = c.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);

        head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        caret = new TextView(c);
        caret.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
        caret.setTextSize(18);
        caret.setIncludeFontPadding(false);
        caret.setTextColor(Studio.INK);
        caret.setGravity(Gravity.CENTER);
        head.addView(caret, new LinearLayout.LayoutParams(px(22), px(22)));
        TextView words = RoomType.heading(new TextView(c));
        words.setText(c.getString(R.string.avatar_kl_looks));
        words.setTextSize(foldable ? RoomLook.CHIP_SP : 13);
        words.setTextColor(foldable ? Studio.INK : Studio.DRAWER_INK);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wl.leftMargin = px(2);
        head.addView(words, wl);
        if (foldable) {                                                       // a flat grey pill on the picture (greys fade, colour guides)
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xCC000000 | (Studio.RAISED & 0x00FFFFFF));
            g.setCornerRadius(px(RoomLook.CHIP_H_DP / 2f));
            head.setBackground(g);
            head.setPadding(px(8), 0, px(12), 0);
            head.setMinimumHeight(px(RoomLook.CHIP_H_DP));
            head.setOnClickListener(v -> setOpen(!open));
            RoomChip.press(head);
            addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(RoomLook.CHIP_H_DP)));
        } else {
            caret.setVisibility(GONE);                                        // (the Menu's shelf is always open: a title, no caret)
            head.setPadding(px(3), px(8), 0, px(6));
            addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        scroll = RoomChip.fadeEdges(new HorizontalScrollView(c));
        scroll.setHorizontalScrollBarEnabled(false);
        row = new LinearLayout(c);
        row.setPadding(0, px(foldable ? 6 : 2), 0, px(4));
        scroll.addView(row);
        addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        open = !foldable;
        paintOpen();
        if (open) refresh();
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    public boolean isOpen() {
        return open;
    }

    /** Twirls the stage's shelf open or shut (the Menu's is always open). */
    public void setOpen(boolean on) {
        if (!foldable || on == open) return;
        open = on;
        paintOpen();
        if (open) refresh();
        else row.removeAllViews();
    }

    private void paintOpen() {
        caret.setText(open ? CARET_OPEN : CARET_SHUT);
        String hover = getContext().getString(open ? R.string.avatar_kl_hover_close_looks : R.string.avatar_kl_hover_open_looks);
        TooltipCompat.setTooltipText(head, foldable ? hover : null);
        head.setContentDescription(foldable ? hover : getContext().getString(R.string.avatar_kl_looks));
        scroll.setVisibility(open ? VISIBLE : GONE);
    }

    /** The cards again (a look saved, worn, renamed or removed, an undo, another character); nothing is built while folded. */
    public void refresh() {
        if (!open) return;
        row.removeAllViews();
        Context c = getContext();
        row.addView(MenuShelf.create(c, c.getString(R.string.avatar_kl_save_look), c.getString(R.string.avatar_kl_hover_save_look),
                MenuShelf.CARD_W_DP, MenuShelf.CARD_H_DP, v -> host.saveLook()));
        CharacterDoc doc = host.character();
        if (doc == null) return;
        JSONArray looks = Looks.list(doc.json);
        if (looks.length() == 0) return;
        final String base = doc.json.toString();                              // (read once on this thread; the pictures are drawn off it)
        JSONObject root = doc.json.optJSONObject("root");
        String art = doc.name + ":" + doc.pictures.size() + ":" + (root == null ? 0 : root.toString().hashCode());
        List<String> on = host.buttonsOn();
        String mood = host.mood();
        for (int i = 0; i < looks.length(); i++) {
            final JSONObject look = looks.optJSONObject(i);
            if (look == null) continue;
            final String id = look.optString("id"), name = look.optString("name", id);
            boolean worn = Looks.wearing(doc.json, look, on, mood);
            View card = MenuShelf.character(c, name, c.getString(worn ? R.string.avatar_kl_look_wearing : R.string.avatar_kl_look_caption), worn,
                    c.getString(R.string.avatar_kl_hover_wear, name), "look:" + art + ":" + look.toString().hashCode(), () -> wornPicture(base, look), true, onList(look),
                    v -> {
                        host.wear(id);
                        if (afterWear != null) afterWear.run();
                    });
            card.setOnLongClickListener(v -> {
                actions(id, name);
                return true;
            });
            row.addView(card);
        }
    }

    /** The buttons the look has on (its colour sets show on its card). */
    private static java.util.List<String> onList(JSONObject look) {
        java.util.List<String> out = new java.util.ArrayList<>();
        org.json.JSONArray on = look.optJSONArray("on");
        for (int i = 0; on != null && i < on.length(); i++) out.add(on.optString(i));
        return out;
    }

    /** The character wearing {@code look}, for its card's picture (off the main thread, on a copy). */
    private static CharacterDoc wornPicture(String base, JSONObject look) {
        try {
            CharacterDoc d = CharacterDoc.parse(base);
            Looks.wear(d.json, look);
            return d.reread();
        } catch (Exception e) {
            return null;
        }
    }

    /** Hold a card: Rename, Remove. */
    private void actions(String id, String name) {
        Context c = getContext();
        String[] acts = {c.getString(R.string.avatar_kl_look_rename), c.getString(R.string.avatar_kl_look_remove)};
        com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.MENU).setTitle(name).setItems(acts, (dl, which) -> {
            if (which == 1) {
                host.removeLook(id);
                return;
            }
            final android.widget.EditText box = new android.widget.EditText(c);
            box.setText(name);
            box.setSelectAllOnFocus(true);
            com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.NAME).setTitle(R.string.avatar_kl_look_rename).setView(box)
                    .setPositiveButton(android.R.string.ok, (d2, w) -> host.renameLook(id, box.getText().toString()))
                    .setNegativeButton(android.R.string.cancel, null).show();
        }).show();
    }
}
