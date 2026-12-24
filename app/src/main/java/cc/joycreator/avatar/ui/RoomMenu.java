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
import com.fadcam.ui.dialogkit.DialogKind;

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

        /** One of the characters that come with the app (its asset, from {@code StarterSet}). */
        void openBuiltIn(String asset);

        void openFromFolder(CharacterStore.Entry entry);

        /** A classic Avatar Studio character (copied once into the folder, then opened; the classic files stay). */
        default void openClassic(String libraryDir) {
        }

        /** A classic character inside a Studio project (P056): copied once into the folder, then opened; the project stays. */
        default void openClassicProject(String projectId, String rigId) {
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

        /** "Cut out parts": one picture on a plain background; every drawing on it is found and ticked, keep or drop each. */
        default void newFromCutout() {
        }

        /** A character in the folder: "rename" (with the new name), "copy" or "remove". The room does it, says so, and opens the menu again. */
        default void characterAction(CharacterStore.Entry entry, String what, String arg) {
        }

        /** "Pin one whole drawing": pick a finished drawing in one piece, tap its head, hands and feet. */
        default void newFromWholeDrawing() {
        }

        /** "Update the art": bring in the repainted layered file; every pin and setting stays. */
        void updateTheArt();

        /** W1-P026: the JoyBrush drawing the open character was pinned from (a file in JoyBrush's list), or null. */
        default String joyBrushDrawing() {
            return null;
        }

        /** W1-P026 "Back to the drawing": save the character, then that drawing opens in JoyBrush. */
        default void backToDrawing() {
        }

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

        /** "Motion blur on the puppet" (W1-P055): a faint smear on fast moves, on unless the tick is cleared. */
        default boolean puppetBlur() {
            return true;
        }

        default void setPuppetBlur(boolean on) {
        }

        /** The Menu's Share icon (P054): the open character as one file, sent through the phone's share sheet. */
        default void shareNow() {
        }

        /** The Menu's Export icon: the export sheet for what is open. */
        default void exportNow() {
        }

        /** "Create new scene": which set it stands on, then it opens. */
        default void newScene() {
        }

        /** AVA-j: the open character's saved looks as a shelf ({@code LooksShelf}); {@code close} closes the Menu. Null: none. */
        default View looksShelf(Context c, Runnable close) {
            return null;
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
        box.setPadding(px(dp, 13), 0, px(dp, 13), px(dp, 18));
        // Studio's drawer (AVA look, 12-05): its one see-through fill (the owner's slider, about half; Frost adds blur only, never a
        // solid fill), a sheet's 20 dp top corners, the grab pill, the drawer's own ink and section labels
        box.setBackground(sheetGround(c, dp));                                   // (audit item 4: readable; see sheetGround)
        SheetFrost.apply(c, box, dp);                                           // (checklist 19: frost where the window cannot blur)
        box.addView(com.fadcam.ui.faditor.SheetKit.grab(c));

        // the header (the pilot's sheet header): "Avatar Studio", then Open, Save, Export and Close as round icons
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(px(dp, 3), px(dp, 4), 0, px(dp, 8));
        TextView title = RoomType.heading(text(c, c.getString(R.string.avatar_menu_title), 17, Studio.DRAWER_INK));
        com.fadcam.ui.WordFit.wholeWords(title, 12.5f);   // the biggest text read "Ava tar Stu dio"
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(headIcon(c, dp, "description", c.getString(R.string.avatar_hover_open), 0, v -> { d.dismiss(); host.openFromPicker(); }));
        head.addView(headIcon(c, dp, "save", c.getString(R.string.avatar_hover_save), 0, v -> { d.dismiss(); host.saveNow(); }));
        head.addView(headIcon(c, dp, "share", c.getString(R.string.avatar_hover_share), 0, v -> { d.dismiss(); host.shareNow(); }));
        head.addView(headIcon(c, dp, null, c.getString(R.string.avatar_hover_export), 0, v -> { d.dismiss(); host.exportNow(); }));
        View gap = new View(c);
        head.addView(gap, new LinearLayout.LayoutParams(px(dp, 14), 1));
        head.addView(headIcon(c, dp, "close", c.getString(R.string.avatar_hover_close), 0, v -> d.dismiss()));
        box.addView(head);

        // the shelf: Create new avatar, then each character once (a copy in the folder stands in for the built-in one of its name)
        HorizontalScrollView scroll = RoomChip.fadeEdges(new HorizontalScrollView(c));
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(c);
        row.setPadding(0, px(dp, 2), 0, px(dp, 4));
        final String nowName = host.characterName(), nowPath = host.openPath();
        final boolean nowUnsaved = host.openUnsaved();
        row.addView(MenuShelf.create(c, c.getString(R.string.avatar_new_avatar_card), c.getString(R.string.avatar_hover_new_avatar_card),
                MenuShelf.CARD_W_DP, MenuShelf.CARD_H_DP, v -> { d.dismiss(); createSheet(c, host); }));
        java.util.Set<String> mineNames = new java.util.HashSet<>();
        for (CharacterStore.Entry e : mine) mineNames.add(e.name.trim().toLowerCase(java.util.Locale.ROOT));
        for (CharacterStore.Entry e : mine) {
            boolean open = nowPath != null && nowPath.equals(e.path);
            View cardView = MenuShelf.character(c, e.name, caption(c, open, nowUnsaved, false), open, c.getString(R.string.avatar_hover_open_one, e.name),
                    "file:" + e.path + "@" + e.modified, () -> CharacterStore.read(c, e.path), v -> { d.dismiss(); host.openFromFolder(e); });
            cardView.setOnLongClickListener(v -> {                                    // hold a card: Rename, Copy, Remove
                String[] acts = {c.getString(R.string.avatar_card_rename), c.getString(R.string.avatar_card_copy), c.getString(R.string.avatar_card_remove),
                        c.getString(R.string.avatar_card_share)};
                com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.MENU).setTitle(e.name).setItems(acts, (dl, which) -> {
                    if (which == 3) {
                        d.dismiss();
                        host.characterAction(e, "share", null);
                    } else if (which == 1) {
                        d.dismiss();
                        host.characterAction(e, "copy", null);
                    } else if (which == 0) {
                        final android.widget.EditText name = new android.widget.EditText(c);
                        name.setText(e.name);
                        name.setSelectAllOnFocus(true);
                        com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.NAME).setTitle(R.string.avatar_card_rename_title).setView(name)
                                .setPositiveButton(android.R.string.ok, (d2, w) -> {
                                    d.dismiss();
                                    host.characterAction(e, "rename", name.getText().toString());
                                }).setNegativeButton(android.R.string.cancel, null).show();
                    } else {
                        com.fadcam.ui.faditor.StudioDialog.danger(c).kind(DialogKind.DELETE).setTitle(c.getString(R.string.avatar_card_remove_title, e.name))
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
            row.addView(MenuShelf.character(c, it.name, c.getString(R.string.avatar_card_classic), false, c.getString(R.string.avatar_hover_open_classic, it.name),
                    null, null, v -> {
                        d.dismiss();
                        if (it.project != null) host.openClassicProject(it.project, it.rig); else host.openClassic(it.dir);
                    }));
        }
        // the ones that come with the app stand after the person's own (as in the scene's picker): with six of them, their own were off the edge
        for (cc.joycreator.avatar.file.StarterSet.Entry e : cc.joycreator.avatar.file.CharacterAssets.set(c).characters()) {
            final String[] b = {cc.joycreator.avatar.file.CharacterAssets.name(c, e), e.asset};
            if (mineNames.contains(b[0].toLowerCase(java.util.Locale.ROOT))) continue;     // (Topps once: the user's copy wins)
            boolean open = nowPath == null && b[0].equals(nowName);
            row.addView(MenuShelf.character(c, b[0], caption(c, open, nowUnsaved, true), open, c.getString(R.string.avatar_hover_open_one, b[0]),
                    "asset:" + b[1], () -> {
                        try {
                            return cc.joycreator.avatar.file.CharacterAssets.load(c, b[1]);
                        } catch (Exception ex) {
                            return null;
                        }
                    }, true, v -> { d.dismiss(); host.openBuiltIn(b[1]); }));
        }
        scroll.addView(row);
        box.addView(scroll);
        box.addView(rule(c, dp));
        View looks = host.looksShelf(c, d::dismiss);                           // AVA-j: the open character's looks, "Save this look" first
        if (looks != null) {
            box.addView(looks);
            box.addView(rule(c, dp));
        }

        // Create new scene (the pilot's second gradient card)
        LinearLayout sceneRow = new LinearLayout(c);
        sceneRow.addView(MenuShelf.create(c, c.getString(R.string.avatar_new_scene_card), c.getString(R.string.avatar_hover_new_scene_card), 120, 112,
                v -> { d.dismiss(); host.newScene(); }));
        sceneRow.setPadding(0, px(dp, 6), 0, px(dp, 6));
        box.addView(sceneRow);

        box.addView(hinted(c, dp, "layers", c.getString(R.string.avatar_update_art), c.getString(R.string.avatar_menu_hint_update), c.getString(R.string.avatar_hover_update_art), v -> { d.dismiss(); host.updateTheArt(); }));
        box.addView(hinted(c, dp, "image", c.getString(R.string.avatar_add_pictures), c.getString(R.string.avatar_menu_hint_add), c.getString(R.string.avatar_hover_add_pictures), v -> { d.dismiss(); host.addPictures(); }));
        if (host.joyBrushDrawing() != null)                                     // W1-P026: a character pinned in JoyBrush goes back to its drawing
            box.addView(hinted(c, dp, "brush", c.getString(R.string.avatar_back_to_drawing), c.getString(R.string.avatar_menu_hint_back_to_drawing),
                    c.getString(R.string.avatar_hover_back_to_drawing), v -> { d.dismiss(); host.backToDrawing(); }));
        box.addView(rule(c, dp));
        box.addView(action(c, dp, "help_outline", c.getString(R.string.avatar_about_title), c.getString(R.string.avatar_hover_about), v -> about(c)));
        box.addView(WalkSections.tick(c, c.getString(R.string.avatar_long_card), host.longCard(), c.getString(R.string.avatar_hover_long_card), dp,
                on -> { d.dismiss(); host.setLongCard(on); }));
        box.addView(WalkSections.tick(c, c.getString(R.string.avatar_puppet_blur), host.puppetBlur(), c.getString(R.string.avatar_hover_puppet_blur), dp,
                on -> { d.dismiss(); host.setPuppetBlur(on); }));
        box.addView(section(c, R.string.avatar_menu_sec_more));
        box.addView(action(c, dp, "face", c.getString(R.string.avatar_face_test), c.getString(R.string.avatar_hover_face_test), v -> { d.dismiss(); host.openFaceTest(); }));
        box.addView(action(c, dp, "history", c.getString(R.string.avatar_classic_room), c.getString(R.string.avatar_hover_classic_room), v -> { d.dismiss(); host.openClassicRoom(); }));

        android.widget.ScrollView sheet = new android.widget.ScrollView(c);        // (more rows than a short or sideways screen holds: the sheet scrolls)
        sheet.setFillViewport(false);
        sheet.addView(box);
        d.setContentView(sheet);
        RoomAnim.sheetUp(sheet);                                             // it rises from the bottom edge
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);          // (the drawer's fill is the only darkening: never a second dim)
            blurBehind(w);
        }
        com.fadcam.ui.faditor.util.HoverLabels.watch(d);
        d.show();
    }

    /** "Create new avatar": a blank page or one of the four doors, folded under the one card (as the pilot's). */
    static void createSheet(Context c, Host host) {
        float dp = c.getResources().getDisplayMetrics().density;
        Dialog d = new Dialog(c, android.R.style.Theme_Translucent_NoTitleBar);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(dp, 16), 0, px(dp, 16), px(dp, 18));
        box.setBackground(sheetGround(c, dp));
        SheetFrost.apply(c, box, dp);
        box.addView(com.fadcam.ui.faditor.SheetKit.grab(c));
        TextView title = RoomType.heading(text(c, c.getString(R.string.avatar_new_avatar_card), 17, Studio.DRAWER_INK));
        title.setPadding(0, px(dp, 4), 0, px(dp, 8));
        box.addView(title);
        box.addView(door(c, dp, "note_add", c.getString(R.string.avatar_new_blank), c.getString(R.string.avatar_card_blank), c.getString(R.string.avatar_hover_new_blank), v -> { d.dismiss(); host.newBlank(); }));
        box.addView(door(c, dp, "layers", c.getString(R.string.avatar_new_from_psd), c.getString(R.string.avatar_door_psd), c.getString(R.string.avatar_hover_new_from_psd), v -> { d.dismiss(); host.newFromLayeredFile(); }));
        box.addView(door(c, dp, "grid_view", c.getString(R.string.avatar_new_sheet), c.getString(R.string.avatar_door_sheet), c.getString(R.string.avatar_hover_new_sheet), v -> { d.dismiss(); host.newFromSheet(); }));
        box.addView(door(c, dp, "content_cut", c.getString(R.string.avatar_new_cutout), c.getString(R.string.avatar_door_cutout), c.getString(R.string.avatar_hover_new_cutout), v -> { d.dismiss(); host.newFromCutout(); }));
        box.addView(door(c, dp, "accessibility_new", c.getString(R.string.avatar_new_whole), c.getString(R.string.avatar_door_whole), c.getString(R.string.avatar_hover_new_whole), v -> { d.dismiss(); host.newFromWholeDrawing(); }));
        box.addView(door(c, dp, "collections", c.getString(R.string.avatar_new_from_pictures), c.getString(R.string.avatar_door_pictures), c.getString(R.string.avatar_hover_new_from_pictures), v -> { d.dismiss(); host.newFromPictures(); }));
        android.widget.ScrollView sheet = new android.widget.ScrollView(c);
        sheet.addView(box);
        d.setContentView(sheet);
        RoomAnim.sheetUp(sheet);                                             // it rises from the bottom edge
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            blurBehind(w);
        }
        com.fadcam.ui.faditor.util.HoverLabels.watch(d);
        d.show();
    }

    /**
     * The sheet's ground, the pilot's #sheet: the panel grey at 72% (never less; more when the drawer slider asks for it), 18 dp top
     * corners and a hairline along the top. The pilot over the drawer rule here: at the slider's 50% the words printed over the
     * panel's words and could not be read (audit item 4); blur joins on Android 12 and later (window blur behind).
     */
    static android.graphics.drawable.Drawable sheetGround(Context c, float dp) {
        return ground(c, dp, blurs(c) ? RoomLook.SHEET_ALPHA : RoomLook.SHEET_ALPHA_NO_BLUR);
    }

    /** The ground at {@code alpha} (or the drawer slider's, if more): SheetFrost puts the pilot's 72% over its blurred copy. */
    static android.graphics.drawable.Drawable ground(Context c, float dp, float alpha) {
        int user = com.fadcam.ui.faditor.tools.DrawerFill.fill(c) >>> 24;
        int a = Math.max(user, Math.round(alpha * 255));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor((a << 24) | (Studio.PANEL & 0xFFFFFF));
        float r = com.fadcam.ui.faditor.SheetKit.SHEET_RADIUS_DP * dp;                     // Studio's sheet corner (look ruling 12-11: was a hand-set 18)
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        bg.setStroke(Math.max(1, px(dp, 1)), 0xFF3A3A46);
        return bg;
    }

    /** Whether a window over the room can blur what is behind it (Android 12 and later, with the device's blur on). */
    static boolean blurs(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 31) return false;
        WindowManager wm = c.getSystemService(WindowManager.class);
        return wm != null && wm.isCrossWindowBlurEnabled();
    }

    static void blurBehind(Window w) {
        if (blurs(w.getContext())) {
            w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            w.getAttributes().setBlurBehindRadius(Math.round(18 * w.getContext().getResources().getDisplayMetrics().density));
            w.setAttributes(w.getAttributes());
        }
    }

    /** A header icon (44 dp round): Studio's icon font in the drawer's ink, or the export mark in the Avatar colour when {@code ligature} is null. */
    private static View headIcon(Context c, float dp, String ligature, String hover, int unused, View.OnClickListener tap) {
        View v;
        if (ligature == null) {
            android.widget.ImageView i = new android.widget.ImageView(c);
            i.setImageResource(R.drawable.ic_export_studio);
            i.setColorFilter(Studio.ROOM_AVATAR);
            i.setPadding(px(dp, 11), px(dp, 11), px(dp, 11), px(dp, 11));
            v = i;
        } else {
            TextView t = new TextView(c);
            t.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
            t.setText(ligature);
            t.setTextSize(20);
            t.setTextColor(Studio.DRAWER_DIM);
            t.setGravity(Gravity.CENTER);
            t.setIncludeFontPadding(false);
            v = t;
        }
        android.util.TypedValue tv = new android.util.TypedValue();
        if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) v.setBackgroundResource(tv.resourceId);
        v.setOnClickListener(tap);
        TooltipCompat.setTooltipText(v, hover);
        v.setContentDescription(hover);
        v.setLayoutParams(new LinearLayout.LayoutParams(px(dp, 44), px(dp, 44)));
        return v;
    }

    /** A row with a quiet mono note at its right end (the pilot's "repainted .psd, rigging kept"). */
    private static View hinted(Context c, float dp, String ligature, String label, String note, String hover, View.OnClickListener tap) {
        LinearLayout row = (LinearLayout) action(c, dp, ligature, label, hover, tap);
        View label0 = row.getChildAt(1);
        label0.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView n = new TextView(c);
        n.setText(note);
        n.setTextSize(11);
        n.setTypeface(android.graphics.Typeface.MONOSPACE);
        n.setTextColor(Studio.INK_FAINT);
        n.setSingleLine(true);
        row.addView(n);
        return row;
    }

    /** The sheet's hairline between groups. */
    private static View rule(Context c, float dp) {
        View v = new View(c);
        v.setBackgroundColor(Studio.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(dp, 1)));
        lp.topMargin = px(dp, 8);
        lp.bottomMargin = px(dp, 4);
        v.setLayoutParams(lp);
        return v;
    }

    /** The line under a card's name: which one is open (and whether it has changed since it was saved), or that it comes with the app. */
    static String caption(Context c, boolean open, boolean unsaved, boolean builtIn) {
        if (open) return c.getString(unsaved ? R.string.avatar_card_open_unsaved : R.string.avatar_card_open_now);
        return builtIn ? c.getString(R.string.avatar_card_built_in) : null;
    }

    /** A drawer row (Studio's {@code .dr}, 46 dp): Studio's icon ({@code ligature}) dim, then the words in the drawer's ink. */
    private static View action(Context c, float dp, String ligature, String label, String hover, View.OnClickListener tap) {
        LinearLayout row = com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.row(c);
        row.addView(icon(c, dp, ligature));
        row.addView(text(c, label, (int) com.fadcam.ui.faditor.SheetKit.ROW_SP, Studio.DRAWER_INK));
        row.setOnClickListener(tap);
        com.fadcam.ui.faditor.SheetKit.label(row, hover);
        com.fadcam.ui.faditor.SheetKit.press(row);
        return row;
    }

    /** A door: its icon, its name, and under it one sentence that says what it takes (the pilot's door words). */
    private static View door(Context c, float dp, String ligature, String label, String sub, String hover, View.OnClickListener tap) {
        LinearLayout row = com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.row(c);
        row.addView(icon(c, dp, ligature));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(c, label, (int) com.fadcam.ui.faditor.SheetKit.ROW_SP, Studio.DRAWER_INK));
        TextView s = text(c, sub, 12, Studio.DRAWER_DIM);
        s.setTextSize(com.fadcam.ui.faditor.SheetKit.DESC_SP);
        words.addView(s);
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setPadding(0, px(dp, 6), 0, px(dp, 6));
        row.setOnClickListener(tap);
        TooltipCompat.setTooltipText(row, hover);
        row.setContentDescription(label + ". " + sub);
        com.fadcam.ui.faditor.SheetKit.press(row);
        return row;
    }

    /** A row's leading icon: Studio's icon font, 18 sp, the drawer's dim ink, a 40 dp column so the words line up. */
    private static TextView icon(Context c, float dp, String ligature) {
        TextView i = new TextView(c);
        i.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
        i.setText(ligature);
        i.setTextSize(com.fadcam.ui.faditor.SheetKit.ROW_ICON_SP);
        i.setTextColor(Studio.DRAWER_DIM);
        i.setGravity(Gravity.CENTER_VERTICAL);
        i.setIncludeFontPadding(false);
        i.setLayoutParams(new LinearLayout.LayoutParams(px(dp, 34), ViewGroup.LayoutParams.WRAP_CONTENT));
        return i;
    }

    /** Studio's drawer section label (mono, upper case, spaced) with the sheet's gap above it. */
    private static TextView section(Context c, int words) {
        TextView t = com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.sectionLabel(c, c.getString(words));
        t.setPadding(0, Math.round(10 * c.getResources().getDisplayMetrics().density), 0, Math.round(3 * c.getResources().getDisplayMetrics().density));
        return t;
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
