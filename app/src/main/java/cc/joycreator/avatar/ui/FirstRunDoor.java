package cc.joycreator.avatar.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import cc.joycreator.avatar.RoomDoor;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.FirstRunRule;

/**
 * AVA-i, door C (owner 12-10): on the person's FIRST visit Topps comes first, ready to play ("so that you can see the power of it"),
 * with one frosted card over the panel holding three upright cards, each with its own picture: Draw it in JoyBrush, Bring pictures
 * or a PSD, Play with Topps. No big "Start a blank page" card ("takes up a lot of space for doing nothing"). Under them, one quiet
 * line opens Joybot's walk-through for someone with no art ({@link GuidedWalkView}, path B).
 *
 * <p>Draw it opens a new JoyBrush drawing (as the lobby's JoyBrush door: pin it there, then JoyBrush's Send to Avatar Studio brings
 * it back as a character); Bring pictures opens the room's own Create new avatar doors (the PSD, pictures, sheet, cut-out and whole
 * drawing doors, unchanged); Play with Topps only closes the card. Later visits never show it (a one-time flag in the room's prefs,
 * set when it shows), nor does any door that asked for something (a character, a scene, the lobby's New, which opens blank).</p>
 *
 * <p>The card lies over the room in the window's own content frame, so the stage behind it keeps playing and stays touchable.</p>
 */
public final class FirstRunDoor {
    /** The door's and the walk-through's pictures: drawn off the folder queue ({@link CardPictures}). */
    static final java.util.concurrent.ExecutorService PICTURES = CardPictures.RUN;

    private static final String TAG = "AvatarRoom";
    /** The card's layer is found by this tag (the emulator test too). */
    public static final String LAYER_TAG = "avatar_first_run_door";

    /** What the door and the walk-through borrow from the room. */
    public interface Room {
        /** The character on the stage. */
        CharacterDoc doc();

        /** The room's one way to change it: a named, checked step, one press of Undo ({@link RoomEdit#apply}). */
        boolean step(String name, RoomEdit.Change change);

        /** The Menu's host: its Create new avatar doors. */
        RoomMenu.Host menu();
    }

    /** Test seam (androidTest only): when set, the intent that opens JoyBrush is handed here instead of being started. */
    public static volatile java.util.function.Consumer<Intent> onOpen;

    private FirstRunDoor() {}

    /** The room has opened on {@code i}: shows the card when this is the first visit (the folder is read off the main thread). */
    public static void maybeShow(final Activity a, final Intent i, final Room room) {
        RoomDoor door = RoomDoor.read(name -> i == null ? null : i.getStringExtra(name));
        final boolean plain = door.kind == RoomDoor.Kind.TOPPS;
        final boolean launcher = i != null && Intent.ACTION_MAIN.equals(i.getAction()) && i.hasCategory(Intent.CATEGORY_LAUNCHER);
        final SharedPreferences p = a.getSharedPreferences(FirstRunRule.PREFS, Context.MODE_PRIVATE);
        if (!FirstRunRule.showDoor(plain, launcher, p.getBoolean(FirstRunRule.SHOWN, false), 0)) return;
        final Context app = a.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            int own = 0;
            try {
                own = cc.joycreator.avatar.file.CharacterStore.list(app).size() + cc.joycreator.avatar.file.ClassicImport.notCopied(app).size();
            } catch (RuntimeException e) {
                Log.w(TAG, "first-run door: characters not counted", e);
            }
            final int n = own;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (!FirstRunRule.showDoor(plain, launcher, p.getBoolean(FirstRunRule.SHOWN, false), n)) return;
                p.edit().putBoolean(FirstRunRule.SHOWN, true).apply();          // one time: set as it shows
                show(a, room);
            });
        });
    }

    /** The card itself (also what the emulator test reads). */
    public static void show(final Activity a, final Room room) {
        final ViewGroup content = a.findViewById(android.R.id.content);
        if (content == null || content.findViewWithTag(LAYER_TAG) != null) return;
        final float dp = a.getResources().getDisplayMetrics().density;
        final FrameLayout layer = new FrameLayout(a);                       // not clickable: Topps behind it stays live
        layer.setTag(LAYER_TAG);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(dp, 16), px(dp, 10), px(dp, 12), px(dp, 12));
        card.setBackground(glass(a, dp, RoomLook.SHEET_ALPHA_NO_BLUR));                          // (until the frost is under it)
        card.setClickable(true);                                            // (a tap on the card's own ground stays on the card)

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = RoomType.heading(words(a, a.getString(R.string.avatar_door_title), 17, Studio.DRAWER_INK));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(iconButton(a, dp, "close", a.getString(R.string.avatar_door_close_hover, CharacterAssets.name(a, CharacterAssets.set(a).characters().get(0))), v -> close(layer)));
        card.addView(head);
        final String who = CharacterAssets.name(a, CharacterAssets.set(a).characters().get(0));   // (the default character)
        TextView sub = words(a, a.getString(R.string.avatar_door_sub, who), 12.5f, Studio.DRAWER_DIM);
        sub.setPadding(0, 0, px(dp, 8), px(dp, 10));
        card.addView(sub);

        LinearLayout row = new LinearLayout(a);
        row.addView(door(a, dp, joyBrushIcon(a, dp), a.getString(R.string.avatar_door_joybrush), a.getString(R.string.avatar_door_joybrush_hover), v -> {
            close(layer);
            openJoyBrush(a);
        }), cell(dp, false));
        row.addView(door(a, dp, ligature(a, "move_to_inbox", 34, Studio.DRAWER_DIM), a.getString(R.string.avatar_firstrun_pictures),
                a.getString(R.string.avatar_door_pictures_hover), v -> {
                    close(layer);
                    RoomMenu.createSheet(a, room.menu());                    // the room's own doors, exactly as the Menu opens them
                }), cell(dp, false));
        row.addView(door(a, dp, toppsPicture(a, dp), a.getString(R.string.avatar_door_topps, who), a.getString(R.string.avatar_door_topps_hover, who),
                v -> close(layer)), cell(dp, true));
        card.addView(row);

        LinearLayout walk = new LinearLayout(a);                            // path B: the quiet line under the three
        walk.setGravity(Gravity.CENTER_VERTICAL);
        walk.setPadding(px(dp, 2), px(dp, 10), 0, px(dp, 2));
        ImageView bot = new ImageView(a);
        bot.setImageResource(R.drawable.joybot_neutral);
        walk.addView(bot, new LinearLayout.LayoutParams(px(dp, 22), px(dp, 22)));
        TextView line = words(a, a.getString(R.string.avatar_door_walk), 12.5f, Studio.ARMED);
        line.setPadding(px(dp, 8), 0, 0, 0);
        walk.addView(line);
        walk.setOnClickListener(v -> {
            close(layer);
            GuidedWalkView.start(a, room);
        });
        SheetKit.label(walk, a.getString(R.string.avatar_door_walk_hover));
        SheetKit.press(walk);
        walk.setMinimumHeight(px(dp, 40));
        card.addView(walk);

        boolean land = a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(land ? px(dp, 420) : ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | (land ? Gravity.END : Gravity.CENTER_HORIZONTAL));
        lp.leftMargin = lp.rightMargin = lp.bottomMargin = px(dp, 12);
        layer.addView(card, lp);
        content.addView(layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // The panel's words printed through the card ("No take yet" under "Topps is ready to play"): blurred, as behind the room's sheets.
        frostUp(a, card, dp);
    }

    /** Brings an unseen card (or Joybot's walk-through bubble) up with the room blurred behind it. */
    static void frostUp(Context c, View card, float dp) {
        card.setAlpha(0f);
        SheetFrost.card(c, card, dp, () -> glass(c, dp, RoomLook.SHEET_ALPHA), () -> {
            card.setAlpha(1f);
            RoomAnim.sheetUp(card);
        });
    }

    /** Is the card on the screen? */
    public static boolean showing(Activity a) {
        View content = a.findViewById(android.R.id.content);
        return content != null && content.findViewWithTag(LAYER_TAG) != null;
    }

    /** How long the card takes to fade. */
    static final int CLOSE_MS = 160;

    static void close(final View layer) {
        if (!(layer.getParent() instanceof ViewGroup)) return;
        layer.setTag(null);                                                 // (gone at once for anyone asking; the fade is only the look)
        layer.animate().alpha(0f).setDuration(CLOSE_MS).withEndAction(() -> {
            if (layer.getParent() instanceof ViewGroup) ((ViewGroup) layer.getParent()).removeView(layer);
        }).start();
    }

    /** A new JoyBrush drawing, opened as the lobby's JoyBrush door opens one. */
    private static void openJoyBrush(Activity a) {
        String f = null;
        try {
            f = cc.joycreator.joybrush.android.library.DrawingLibrary.create(a);
        } catch (RuntimeException e) {
            Log.w(TAG, "first-run door: no new drawing", e);
        }
        if (f == null) {
            JoyToast.error(a, R.string.avatar_door_no_drawing, Toast.LENGTH_LONG).show();
            return;
        }
        Intent go = cc.joycreator.joybrush.android.library.DrawingLibrary.openIntent(a, f);
        java.util.function.Consumer<Intent> hook = onOpen;
        if (hook != null) hook.accept(go);                                  // the emulator test reads the intent instead of leaving
        else a.startActivity(go);
    }

    // ── the look ──

    /**
     * The room's frosted glass: the panel grey at the sheets' see-through (never solid; the drawer slider's fill if more), 18 dp all
     * round, the sheets' hairline.
     */
    static GradientDrawable glass(Context c, float dp, float see) {
        int user = com.fadcam.ui.faditor.tools.DrawerFill.fill(c) >>> 24;
        int alpha = Math.max(user, Math.round(see * 255));
        GradientDrawable g = new GradientDrawable();
        g.setColor((alpha << 24) | (Studio.PANEL & 0xFFFFFF));
        g.setCornerRadius(com.fadcam.ui.faditor.SheetKit.SHEET_RADIUS_DP * dp);                  // Studio's sheet corner (look ruling 12-11: was a hand-set 18)
        g.setStroke(Math.max(1, px(dp, 1)), 0xFF3A3A46);
        return g;
    }

    /** One of the three upright cards: its picture above, its name under it; the hover label says what it does. */
    static View door(Context c, float dp, View icon, String label, String hover, View.OnClickListener tap) {
        FrameLayout card = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(dp, RoomLook.CARD_RADIUS_DP));
        g.setColor(Studio.RAISED);
        card.setBackground(g);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(px(dp, 6), px(dp, 14), px(dp, 6), px(dp, 10));
        FrameLayout pic = new FrameLayout(c);
        ViewGroup.LayoutParams own = icon.getLayoutParams();               // (the icon's own size, e.g. the little Topps' 56 dp, kept)
        pic.addView(icon, new FrameLayout.LayoutParams(own != null ? own.width : ViewGroup.LayoutParams.WRAP_CONTENT,
                own != null ? own.height : ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        col.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(dp, 56)));
        TextView n = RoomType.heading(words(c, label, 12.5f, Studio.DRAWER_INK));
        n.setGravity(Gravity.CENTER);
        com.fadcam.ui.WordFit.wholeWords(n, 12.5f);
        n.setMaxLines(3);                                                   // ("Bring pictures or a PSD" takes three lines on a phone)
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = px(dp, 10);
        col.addView(n, nl);
        card.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.setOnClickListener(tap);
        card.setMinimumHeight(px(dp, 148));                                 // taller only when bigger words need it
        SheetKit.label(card, hover);
        SheetKit.press(card);
        return card;
    }

    private static LinearLayout.LayoutParams cell(float dp, boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);   // (all three as tall as the tallest)
        if (!last) lp.rightMargin = px(dp, 8);
        return lp;
    }

    /** The JoyBrush icon with an import mark: the room icon in zinc, a small cyan badge with the arrow cut out. */
    private static View joyBrushIcon(Context c, float dp) {
        FrameLayout f = new FrameLayout(c);
        ImageView brush = new ImageView(c);
        brush.setImageResource(com.fadcam.studiokit.R.drawable.ic_room_joybrush);
        brush.setColorFilter(Studio.DRAWER_DIM);
        f.addView(brush, new FrameLayout.LayoutParams(px(dp, 40), px(dp, 40), Gravity.CENTER));
        TextView badge = ligature(c, "download", 12, Studio.GROUND);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(Studio.ARMED);
        badge.setBackground(dot);
        badge.setGravity(Gravity.CENTER);
        f.addView(badge, new FrameLayout.LayoutParams(px(dp, 18), px(dp, 18), Gravity.END | Gravity.BOTTOM));
        f.setLayoutParams(new FrameLayout.LayoutParams(px(dp, 50), px(dp, 50)));
        return f;
    }

    /** A little Topps: the built-in character standing, drawn small off the main thread. */
    private static View toppsPicture(final Context c, float dp) {
        final ImageView pic = new ImageView(c);
        pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pic.setLayoutParams(new FrameLayout.LayoutParams(px(dp, 56), px(dp, 56)));
        final int size = px(dp, 56);
        final Context app = c.getApplicationContext();
        PICTURES.execute(() -> {
            Bitmap b = null;
            try {
                CharacterDoc d = CharacterAssets.first(app);
                if (d == null) return;
                Thumbs t = new Thumbs();
                t.use(d);
                b = t.ofDrawing(d.root, size);
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "first-run door: no little Topps", e);
            }
            if (b == null) Log.w(TAG, "first-run door: the little Topps drew nothing");
            else Log.i(TAG, "first-run door: the little Topps is " + b.getWidth() + "x" + b.getHeight() + ", " + opaque(b) + " pixels showing");
            final Bitmap fb = b;
            if (fb != null) pic.post(() -> pic.setImageBitmap(fb));
        });
        return pic;
    }

    /** How many pixels of {@code b} show at all (a picture that drew nothing is all see-through). */
    public static int opaque(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), n = 0;
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int p : px) if ((p >>> 24) > 16) n++;
        return n;
    }

    static TextView ligature(Context c, String name, float sp, int colour) {
        TextView t = new TextView(c);
        t.setTypeface(SheetKit.icons(c));
        t.setText(name);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    static View iconButton(Context c, float dp, String ligature, String hover, View.OnClickListener tap) {
        TextView t = ligature(c, ligature, 20, Studio.DRAWER_DIM);
        android.util.TypedValue tv = new android.util.TypedValue();
        if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) t.setBackgroundResource(tv.resourceId);
        t.setOnClickListener(tap);
        SheetKit.label(t, hover);
        t.setLayoutParams(new LinearLayout.LayoutParams(px(dp, 40), px(dp, 40)));
        return t;
    }

    static TextView words(Context c, String s, float sp, int colour) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        return t;
    }

    static int px(float dp, float v) {
        return Math.round(v * dp);
    }
}
