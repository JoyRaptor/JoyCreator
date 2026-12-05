package cc.joycreator.avatar.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterStore;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import java.util.List;

/**
 * The Menu (spec A3): the character's name, a row of characters (Topps first, then the ones in the folder, one always
 * cut off at the edge), Open, Save, Close. About 55% see-through, never solid. Only what works is here: Send, scenes,
 * the older room and "Create new avatar" join as they are built.
 */
public final class RoomMenu {

    /** What the menu asks of the room. */
    public interface Host {
        String characterName();

        /** Where the open character is saved in the folder (null: not saved yet, or one of the built-in ones). */
        default String openPath() {
            return null;
        }

        /** Has the open character changed since it was saved? */
        default boolean openUnsaved() {
            return false;
        }

        /** One of the characters that come with the app ({@code CharacterAssets.TOPPS} or {@code PIP}). */
        void openBuiltIn(String asset);

        void openFromFolder(CharacterStore.Entry entry);

        /** A classic Avatar Studio character (copied once into the folder, then opened; the classic files stay). */
        default void openClassic(String libraryDir) {
        }

        /** The face test bench (FACE-1): every expression the camera reads and the direction check, on a test face. */
        default void openFaceTest() {
        }

        /** The classic Avatar Studio room itself, kept selectable here only. */
        default void openClassicRoom() {
        }

        void openFromPicker();

        void saveNow();

        /** The "separate pictures" door: pick pictures, get a new character. */
        void newFromPictures();

        /** The "layered file" door: pick a .psd or .psb, get a new character. */
        void newFromLayeredFile();

        /** "Cut parts from a sheet": one picture with the parts laid out; tap each one. */
        default void newFromSheet() {
        }

        /** A character in the folder: "rename" (with the new name), "copy" or "remove". The room does it, says so, and opens the menu again. */
        default void characterAction(CharacterStore.Entry entry, String what, String arg) {
        }

        /** "Pin one whole drawing": pick a finished drawing in one piece, tap its head, hands and feet. */
        default void newFromWholeDrawing() {
        }

        /** "Update the art": bring in the repainted layered file; every pin and setting stays. */
        void updateTheArt();

        /** "Create new avatar": a blank page (the one on the stage is kept first). */
        default void newBlank() {
        }

        /** "Add pictures": drawings into the open character, to be told what they are. */
        default void addPictures() {
        }

        /** "One long card per part": is it on? */
        default boolean longCard() {
            return false;
        }

        default void setLongCard(boolean on) {
        }
    }

    private RoomMenu() {}

    public static void show(Context c, Host host, List<CharacterStore.Entry> mine) {
        show(c, host, mine, java.util.Collections.emptyList());
    }

    public static void show(Context c, Host host, List<CharacterStore.Entry> mine, List<cc.joycreator.avatar.file.ClassicImport.Item> classic) {
        float dp = c.getResources().getDisplayMetrics().density;
        Dialog d = new Dialog(c, android.R.style.Theme_Translucent_NoTitleBar);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(dp, 16), px(dp, 14), px(dp, 16), px(dp, 18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x8C09090B);               // about 55% see-through; Frost would add blur, never a solid fill
        float r = 18 * dp;
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);

        TextView title = text(c, host.characterName(), 16, Studio.INK);
        box.addView(title);

        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(c);
        row.setPadding(0, px(dp, 12), 0, px(dp, 12));
        final String nowName = host.characterName(), nowPath = host.openPath();
        final boolean nowUnsaved = host.openUnsaved();
        row.addView(card(c, dp, c.getString(R.string.avatar_new_blank), c.getString(R.string.avatar_hover_new_blank),
                v -> { d.dismiss(); host.newBlank(); }, c.getString(R.string.avatar_card_blank)));
        row.addView(card(c, dp, c.getString(R.string.avatar_topps), c.getString(R.string.avatar_hover_open_one, c.getString(R.string.avatar_topps)),
                v -> { d.dismiss(); host.openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.TOPPS); },
                caption(c, nowPath == null && c.getString(R.string.avatar_topps).equals(nowName), nowUnsaved, true)));
        row.addView(card(c, dp, c.getString(R.string.avatar_pip), c.getString(R.string.avatar_hover_open_one, c.getString(R.string.avatar_pip)),
                v -> { d.dismiss(); host.openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.PIP); },
                caption(c, nowPath == null && c.getString(R.string.avatar_pip).equals(nowName), nowUnsaved, true)));
        for (CharacterStore.Entry e : mine) {
            View cardView = card(c, dp, e.name, c.getString(R.string.avatar_hover_open_one, e.name), v -> { d.dismiss(); host.openFromFolder(e); },
                    caption(c, nowPath != null && nowPath.equals(e.path), nowUnsaved, false));
            cardView.setOnLongClickListener(v -> {                                    // hold a card: Rename, Copy, Remove
                String[] acts = {c.getString(R.string.avatar_card_rename), c.getString(R.string.avatar_card_copy), c.getString(R.string.avatar_card_remove)};
                com.fadcam.ui.faditor.StudioDialog.builder(c).setTitle(e.name).setItems(acts, (dl, which) -> {
                    if (which == 1) {
                        d.dismiss();
                        host.characterAction(e, "copy", null);
                    } else if (which == 0) {
                        final android.widget.EditText name = new android.widget.EditText(c);
                        name.setText(e.name);
                        name.setSelectAllOnFocus(true);
                        com.fadcam.ui.faditor.StudioDialog.builder(c).setTitle(R.string.avatar_card_rename_title).setView(name)
                                .setPositiveButton(android.R.string.ok, (d2, w) -> {
                                    d.dismiss();
                                    host.characterAction(e, "rename", name.getText().toString());
                                }).setNegativeButton(android.R.string.cancel, null).show();
                    } else {
                        com.fadcam.ui.faditor.StudioDialog.danger(c).setTitle(c.getString(R.string.avatar_card_remove_title, e.name))
                                .setMessage(R.string.avatar_card_remove_body).setPositiveButton(R.string.avatar_card_remove, (d2, w) -> {
                                    d.dismiss();
                                    host.characterAction(e, "remove", null);
                                }).setNegativeButton(android.R.string.cancel, null).show();
                    }
                }).show();
                return true;
            });
            row.addView(cardView);
        }
        for (cc.joycreator.avatar.file.ClassicImport.Item it : classic) {        // the classic room's characters, until they are copied
            row.addView(card(c, dp, it.name, c.getString(R.string.avatar_hover_open_classic, it.name), v -> { d.dismiss(); host.openClassic(it.dir); },
                    c.getString(R.string.avatar_card_classic)));
        }
        scroll.addView(row);
        box.addView(scroll);

        box.addView(action(c, dp, c.getString(R.string.avatar_update_art), c.getString(R.string.avatar_hover_update_art), v -> { d.dismiss(); host.updateTheArt(); }));
        box.addView(action(c, dp, c.getString(R.string.avatar_add_pictures), c.getString(R.string.avatar_hover_add_pictures), v -> { d.dismiss(); host.addPictures(); }));
        box.addView(door(c, dp, c.getString(R.string.avatar_new_from_psd), c.getString(R.string.avatar_door_psd), c.getString(R.string.avatar_hover_new_from_psd), v -> { d.dismiss(); host.newFromLayeredFile(); }));
        box.addView(door(c, dp, c.getString(R.string.avatar_new_sheet), c.getString(R.string.avatar_door_sheet), c.getString(R.string.avatar_hover_new_sheet), v -> { d.dismiss(); host.newFromSheet(); }));
        box.addView(door(c, dp, c.getString(R.string.avatar_new_whole), c.getString(R.string.avatar_door_whole), c.getString(R.string.avatar_hover_new_whole), v -> { d.dismiss(); host.newFromWholeDrawing(); }));
        box.addView(door(c, dp, c.getString(R.string.avatar_new_from_pictures), c.getString(R.string.avatar_door_pictures), c.getString(R.string.avatar_hover_new_from_pictures), v -> { d.dismiss(); host.newFromPictures(); }));
        box.addView(action(c, dp, c.getString(R.string.avatar_about_title), c.getString(R.string.avatar_hover_about), v -> about(c)));
        box.addView(WalkSections.tick(c, c.getString(R.string.avatar_long_card), host.longCard(), c.getString(R.string.avatar_hover_long_card), dp,
                on -> { d.dismiss(); host.setLongCard(on); }));
        box.addView(action(c, dp, c.getString(R.string.avatar_open), c.getString(R.string.avatar_hover_open), v -> { d.dismiss(); host.openFromPicker(); }));
        box.addView(action(c, dp, c.getString(R.string.avatar_save), c.getString(R.string.avatar_hover_save), v -> { d.dismiss(); host.saveNow(); }));
        box.addView(action(c, dp, c.getString(R.string.avatar_face_test), c.getString(R.string.avatar_hover_face_test), v -> { d.dismiss(); host.openFaceTest(); }));
        box.addView(action(c, dp, c.getString(R.string.avatar_classic_room), c.getString(R.string.avatar_hover_classic_room), v -> { d.dismiss(); host.openClassicRoom(); }));
        box.addView(action(c, dp, c.getString(R.string.avatar_close), c.getString(R.string.avatar_hover_close), v -> d.dismiss()));

        android.widget.ScrollView sheet = new android.widget.ScrollView(c);        // (more rows than a short or sideways screen holds: the sheet scrolls)
        sheet.setFillViewport(false);
        sheet.addView(box);
        d.setContentView(sheet);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.4f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        d.show();
    }

    /** The line under a card's name: which one is open (and whether it has changed since it was saved), or that it comes with the app. */
    static String caption(Context c, boolean open, boolean unsaved, boolean builtIn) {
        if (open) return c.getString(unsaved ? R.string.avatar_card_open_unsaved : R.string.avatar_card_open_now);
        return builtIn ? c.getString(R.string.avatar_card_built_in) : null;
    }

    private static View card(Context c, float dp, String name, String hover, View.OnClickListener tap, String caption) {
        TextView t = text(c, name, 12, Studio.LABEL);
        if (caption != null) {
            android.text.SpannableString s = new android.text.SpannableString(name + "\n" + caption);
            s.setSpan(new android.text.style.RelativeSizeSpan(0.75f), name.length() + 1, s.length(), 0);
            s.setSpan(new android.text.style.ForegroundColorSpan(Studio.INK_DIM), name.length() + 1, s.length(), 0);
            t.setText(s);
        }
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(3);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(10 * dp);
        g.setColor(Studio.RAISED);
        t.setBackground(g);
        t.setMinHeight(px(dp, 52));
        t.setMinWidth(px(dp, 58));
        t.setPadding(px(dp, 6), 0, px(dp, 6), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = px(dp, 8);
        t.setLayoutParams(lp);
        t.setOnClickListener(tap);
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        return t;
    }

    private static View action(Context c, float dp, String label, String hover, View.OnClickListener tap) {
        TextView t = text(c, label, 14, Studio.INK);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(px(dp, 44));
        t.setOnClickListener(tap);
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        return t;
    }

    /** A door: its name, and under it one sentence that says what it takes (the pilot's door words). */
    private static View door(Context c, float dp, String label, String sub, String hover, View.OnClickListener tap) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setMinimumHeight(px(dp, 52));
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(text(c, label, 14, Studio.INK));
        box.addView(text(c, sub, 11, Studio.INK_FAINT));
        box.setPadding(0, px(dp, 4), 0, px(dp, 4));
        box.setOnClickListener(tap);
        TooltipCompat.setTooltipText(box, hover);
        box.setContentDescription(label + ". " + sub);
        return box;
    }

    /** "What can this do?": what the room does, in plain words. */
    private static void about(Context c) {
        TextView t = new TextView(c);
        t.setText(c.getString(R.string.avatar_about_body));
        t.setTextColor(Studio.LABEL);
        t.setTextSize(14);
        int p = Math.round(20 * c.getResources().getDisplayMetrics().density);
        t.setPadding(p, p / 2, p, 0);
        android.widget.ScrollView sv = new android.widget.ScrollView(c);
        sv.addView(t);
        com.fadcam.ui.faditor.StudioDialog.builder(c).kind(com.fadcam.ui.dialogkit.DialogKind.HELP).setTitle(R.string.avatar_about_title).setView(sv)
                .setPositiveButton(R.string.avatar_done, null).show();
    }

    private static TextView text(Context c, String s, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return RoomType.body(t);
    }

    private static int px(float dp, float v) {
        return Math.round(v * dp);
    }
}
