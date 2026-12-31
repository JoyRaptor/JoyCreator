package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.dialogkit.DialogBenchActivity;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.faditor.StudioDialog;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * A pop-up's card is kept as one ready picture once it has popped in, and that picture is never an old one: whatever changes in the
 * card is on the screen with the very next picture. Each change is held against the same card painted anew, which the test sets
 * from the outside; the picture from before the change must fail that same comparison, or the comparison would prove nothing.
 */
@RunWith(AndroidJUnit4.class)
public class PopupCardFollowsTest extends MessageChecks {
    /** Of a thousand places: what counts as the same card, and what a change must at least be. */
    private static final double SAME = .3, CHANGED = 1;

    private AlertDialog d;
    private PopupCards pop;

    @Test
    public void theCardShowsWhatIsInIt() throws Exception {
        Assume.assumeTrue("SKIPPED: needs Android 10", android.os.Build.VERSION.SDK_INT >= 29);
        Emu.turn();
        out = Emu.dir("popup-card-follows");
        a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "sheet_studio"));   // (it opens one sheet, and Back closes it)
        bare();
        drawnRight();
        for (int i = 0; i < 6; i++) step("look " + i, this::look);
        Assert.assertEquals(log.toString(), 0, fails);
    }

    /**
     * The emulator draws the first pop-up of a run wrongly, with or without a kept picture and for as long as it is open: no round
     * corners, and the soft edge filled in. The looks begin once a pop-up painted anew each time has its corners round.
     */
    private void drawnRight() throws Exception {
        for (int i = 1; i <= 5; i++) {
            d = mine(ui(() -> StudioDialog.builder(a).kind(DialogKind.EXPORT).setTitle("Holiday cut").setMessage("0:38 of 1:30").setNegativeButton("Cancel", null).show()));
            pop = PopupCards.open(PATIENCE);
            if (pop == null) throw new NotReached("a first pop-up");
            pop.drawn(View.LAYER_TYPE_NONE);
            Emu.sleep(3000);
            boolean right = pop.cornerRound(PopupCards.screen());
            log.append("pop-up ").append(i).append(right ? " has" : " has not").append(" its corners round\n");
            shot("first-" + i);
            ui(() -> { d.dismiss(); return null; });
            Emu.sleep(1500);
            if (right) return;
        }
        throw new NotReached("a pop-up with round corners");
    }

    private void look() throws Exception {
        d = mine(ui(() -> StudioDialog.builder(a).kind(DialogKind.EXPORT).setTitle("Holiday cut").setMessage("0:38 of 1:30").setNegativeButton("Cancel", null).setPositiveButton("Keep editing", null).show()));
        pop = PopupCards.open(PATIENCE);
        if (pop == null) throw new NotReached("the pop-up");
        Emu.sleep(3000);
        Bitmap one = PopupCards.screen();
        glass("kept");
        Emu.sleep(1500);
        Bitmap two = PopupCards.screen();
        pop.shown(() -> pop.card.setLayerType(View.LAYER_TYPE_NONE, null));
        Bitmap none = PopupCards.screen();
        glass("anew");
        Emu.sleep(1500);
        Bitmap late = PopupCards.screen();
        pop.shown(() -> pop.card.setLayerType(View.LAYER_TYPE_HARDWARE, null));
        Bitmap again = PopupCards.screen();
        Rect in = pop.place();
        double[] x = pop.apart(one, none, in);
        android.util.Log.i("PopLook", "kept/kept " + PopupCards.said(pop.apart(one, two, in)) + "; kept/anew " + PopupCards.said(x) + "; anew/later " + PopupCards.said(pop.apart(none, late, in)) + "; anew/kept again " + PopupCards.said(pop.apart(late, again, in)));
        send("one", one, in); send("none", none, in);
        ui(() -> { d.dismiss(); return null; });
        Emu.sleep(1000);
    }

    private void glass(String when) throws Exception {
        ui(() -> {
            StringBuilder s = new StringBuilder(when + " " + ((com.fadcam.ui.dialogkit.JoyDialogCard) pop.card).isSolid() + " " + pop.card.getScaleX());
            android.widget.ImageView g = (android.widget.ImageView) find(pop.card, v -> v instanceof android.widget.ImageView && ((View) v.getParent()).getClipToOutline());
            int[] at = new int[2];
            pop.card.getLocationOnScreen(at);
            s.append(" card ").append(at[0]).append(',').append(at[1]).append(' ').append(pop.card.getWidth()).append('x').append(pop.card.getHeight());
            if (g != null) s.append(" glass ").append(g.getImageMatrix().toShortString()).append(" alpha ").append(((View) g.getParent()).getAlpha());
            android.util.Log.i("PopLook", s.toString());
            return null;
        });
    }

    private static void send(String name, Bitmap b, Rect in) {
        Rect r = new Rect(in);
        if (!r.intersect(0, 0, b.getWidth(), b.getHeight())) return;
        Bitmap c = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height()), r.width() / 2, r.height() / 2, true);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        c.compress(Bitmap.CompressFormat.JPEG, 80, o);
        String t = android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP);
        for (int i = 0, n = 0; i < t.length(); i += 3000, n++) { android.util.Log.i("PopPic", name + " " + n + " " + t.substring(i, Math.min(t.length(), i + 3000))); Emu.sleep(5); }
        android.util.Log.i("PopPic", name + " end");
    }

    // ---- the rows ----------------------------------------------------------------------------------

    private void words() throws Exception {
        show("words", () -> StudioDialog.builder(a).kind(DialogKind.EXPORT).setTitle("Holiday cut").setMessage("0:38 of 1:30").setNegativeButton("Cancel", null).setPositiveButton("Keep editing", null).show());
        change("words-1", "new words", () -> d.setMessage("1:12 of 1:30, almost there"));
        change("words-2", "newer words", () -> d.setMessage("Your film is ready to share"));
        change("words-3", "a new title", () -> d.setTitle("Finished film"));
        change("words-4", "a button's new words", () -> d.getButton(AlertDialog.BUTTON_POSITIVE).setText("Watch it"));
    }

    private void grows() throws Exception {
        TextView[] more = {null};
        ProgressBar[] bar = {null};
        show("grows", () -> {
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            bar[0] = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            bar[0].setMax(100);
            bar[0].setProgress(10);
            col.addView(bar[0], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(24 * a.getResources().getDisplayMetrics().density)));
            more[0] = new TextView(a);
            more[0].setText("One more line that was not there before");
            more[0].setTextColor(0xFFFFFFFF);
            more[0].setTextSize(20);
            more[0].setVisibility(View.GONE);
            col.addView(more[0]);
            return StudioDialog.builder(a).kind(DialogKind.WORKING).setTitle("Working on it").setView(col).setNegativeButton("Cancel", null).show();
        });
        change("grows-1", "the bar at 80", () -> bar[0].setProgress(80, false));
        int was = pop.place().height();
        change("grows-2", "one more line", () -> more[0].setVisibility(View.VISIBLE));
        check(pop.place().height() > was, "the card has grown: " + was + " to " + pop.place().height() + " px");
        change("grows-3", "and gone again", () -> more[0].setVisibility(View.GONE));
        check(pop.place().height() == was, "the card is as it was");
    }

    private void name() throws Exception {
        EditText[] e = {null};
        show("name", () -> {
            e[0] = new EditText(a);
            e[0].setText("Chorus drop");
            e[0].setTextColor(0xFFFFFFFF);
            e[0].setCursorVisible(false);                                       // (it blinks: two looks at it differ by themselves)
            return StudioDialog.builder(a).kind(DialogKind.NAME).setTitle("Name this mark").setView(e[0]).setNegativeButton("Cancel", null).setPositiveButton("Save", null).show();
        });
        change("name-1", "another name", () -> e[0].setText("The quiet part before it"));
    }

    private void list() throws Exception {
        show("list", () -> StudioDialog.builder(a).setTitle("Frame rate").setSingleChoiceItems(new CharSequence[]{"24 fps", "25 fps", "30 fps", "60 fps"}, 2, null).show());
        ListView l = ui(() -> d.getListView());
        change("list-1", "another row chosen", () -> l.performItemClick(l.getChildAt(0), 0, l.getItemIdAtPosition(0)));
    }

    private void scrolled() throws Exception {
        StringBuilder s = new StringBuilder();
        for (int i = 1; i <= 90; i++) s.append("Line ").append(i).append(" of a long story about a small film.\n");
        show("scrolled", () -> StudioDialog.builder(a).kind(DialogKind.HELP).setTitle("A long story").setMessage(s).setPositiveButton("Got it", null).show());
        View box = ui(() -> find(pop.card, v -> v instanceof ScrollView));
        check(box != null, "long words scroll");
        change("scrolled-1", "further down", () -> box.scrollTo(0, 700));
    }

    private void awayAndBack() throws Exception {
        show("back", () -> StudioDialog.builder(a).kind(DialogKind.YES_NO).setTitle("Split the clip here?").setMessage("One undo puts it back.").setNegativeButton("No", null).setPositiveButton("Split", null).show());
        ui(() -> { d.hide(); return null; });
        Emu.sleep(1500);
        ui(() -> { d.setMessage("It was changed while it was away."); d.show(); return null; });
        Emu.sleep(1500);
        pop = PopupCards.open(PATIENCE);
        check(pop != null, "the pop-up is back");
        kept("back again");
        compare("back-1", "back again", PopupCards.screen(), null);
    }

    private void atRest(DialogKind k) throws Exception {
        String n = "rest-" + k.name().toLowerCase(java.util.Locale.ROOT);
        show(n, () -> {
            com.fadcam.ui.dialogkit.JoyDialogBuilder b = StudioDialog.builder(a).kind(k).eyebrow("Studio").setTitle("Split the clip here?");
            if (k == DialogKind.MENU) return b.setItems(new CharSequence[]{"Split", "Duplicate", "Speed", "Opacity", "Replace", "Delete"}, null).show();
            b.setMessage("The clip becomes two at 0:12.4. One undo puts it back.").setPositiveButton("Split", null);
            if (k != DialogKind.NOTICE) b.setNegativeButton("Keep it", null);
            if (k == DialogKind.FORK) b.setNeutralButton("Cancel", null);
            return b.show();
        });
        compare(n, "at rest", PopupCards.screen(), null);
    }

    // ---- what they share ---------------------------------------------------------------------------

    private void show(String name, java.util.concurrent.Callable<AlertDialog> make) throws Exception {
        d = mine(ui(make));
        pop = PopupCards.open(PATIENCE);
        if (pop == null) throw new NotReached("the pop-up");
        Emu.sleep(3000);                                                       // (his flight from his button, and the glass)
        kept(name);
        shot(name + "-0");
    }

    private void kept(String name) throws Exception {
        int is = ui(() -> pop.card.getLayerType());
        check(is == View.LAYER_TYPE_HARDWARE, name + ": once it stands still the card is kept as one ready picture (it is " + PopupCards.said(is) + ")");
        check(pop.bot == null || pop.bot.getLayerType() == View.LAYER_TYPE_NONE, name + ": Joybot is not in it");
    }

    /** Changes something in the open card: the next picture shows it, and shows it as a card painted anew does. */
    private void change(String name, String what, Runnable r) throws Exception {
        Bitmap before = PopupCards.screen();
        long ms = pop.shown(r);
        Bitmap now = PopupCards.screen();
        check(ms >= 0, what + ": the next picture came after " + ms + " ms");
        compare(name, what, now, before);
    }

    private void compare(String name, String what, Bitmap now, Bitmap before) throws Exception {
        Emu.save(now, new File(out, name + ".png"));
        int own = ui(() -> pop.card.getLayerType());
        Bitmap anew;
        try {
            pop.shown(() -> pop.card.setLayerType(View.LAYER_TYPE_NONE, null));
            anew = PopupCards.screen();
        } finally {
            pop.drawn(own);
        }
        Emu.save(anew, new File(out, name + "-anew.png"));
        Rect in = pop.place();
        double[] off = pop.apart(now, anew, in);
        check(off[0] <= SAME, what + ": the card looks as one painted anew does (" + PopupCards.said(off) + ")");
        if (before == null) return;
        double[] old = pop.apart(before, anew, in);
        check(old[0] >= CHANGED, what + ": and the picture from before the change does not (" + PopupCards.said(old) + ")");
    }
}