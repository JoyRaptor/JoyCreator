package cc.joycreator.textlab;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The Look row in Studio's text drawer (TEXT-1, Studio step): pick a TextLab look by its picture, then how its light
 * moves (Still, Sway, or Record tilt: the owner's rulings) and, for looks that burn, blow away, grow or shatter,
 * whether they play by themselves or are pinned. Every change is one undo step through the {@link Host}.
 *
 * <p>Built in code like the rest of the drawer, in the house style: old black, zinc greys, ON = solid cyan with the
 * words cut out, a hover label on every control.</p>
 */
public final class TextLookRow extends LinearLayout {

    private static final int CYAN = com.fadcam.ui.faditor.Studio.ARMED, GROUND = 0xFF000000, CONTROL = 0xFF1F1F26, INK = 0xFFD4D4D8,
            DIM = 0xFF8A8A96;

    /** What the row needs from the editor. */
    public interface Host extends LightTake.Host {
        /** Put {@code after} on the title (null = plain words) as one undo step named {@code label}. */
        void apply(@Nullable TitleLook before, @Nullable TitleLook after, @NonNull String label);

        /**
         * While armed: catch the next hold on the preview. {@code down} runs when the thumb lands, {@code up} when it
         * lifts (or the gesture is taken away). Pass nulls to stop catching.
         */
        void catchHold(@Nullable Runnable down, @Nullable Runnable up, @Nullable String hint);

        /**
         * Open this title's look in the TextLab room ("Use on the title" brings it back as one undo step); run
         * {@code back} once it has, so the row lights the look the title now wears.
         */
        default void openInTextLab(@NonNull Runnable back) {}
    }

    private final TextOverlayItem item;
    private final Host host;
    private final LookChipRow chips;
    private final List<TextLookShelf.Item> shelf = new ArrayList<>();
    private final LinearLayout lightRow, progressRow, lettersRow;
    private final TextView still, sway, record, byItself, pinned, note, editIn, looksFont, myFont;
    private final TlLightPad pad;
    private final SeekBar progress;
    private final LightTake take;
    private boolean armed;

    public TextLookRow(@NonNull Context c, @NonNull TextOverlayItem item, @NonNull Host host) {
        super(c);
        this.item = item;
        this.host = host;
        this.take = new LightTake(c);
        setOrientation(VERTICAL);
        setPadding(0, dp(4), 0, dp(4));

        TextView label = new TextView(c);
        label.setText(c.getString(com.fadcam.R.string.textlab_look_label));
        label.setTextColor(DIM);
        label.setTextSize(11);
        label.setLetterSpacing(0.08f);
        icon(label, com.fadcam.R.drawable.ic_tl_look, DIM, 14);
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(label, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        editIn = pill(c, c.getString(com.fadcam.R.string.textlab_edit_in_textlab), c.getString(com.fadcam.R.string.textlab_hover_edit_in_textlab), com.fadcam.R.drawable.ic_tl_look);
        editIn.setOnClickListener(v -> host.openInTextLab(this::refresh));
        head.addView(editIn);
        addView(head);

        chips = new LookChipRow(c);
        chips.setPadding(0, dp(6), 0, dp(6));
        addView(chips, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        lettersRow = row(c);
        lettersRow.addView(small(c, c.getString(com.fadcam.R.string.textlab_letters), com.fadcam.R.drawable.ic_tl_look));
        looksFont = pill(c, c.getString(com.fadcam.R.string.textlab_letters_look), c.getString(com.fadcam.R.string.textlab_letters_look_tip),
                com.fadcam.R.drawable.ic_tl_look);
        myFont = pill(c, c.getString(com.fadcam.R.string.textlab_letters_mine), c.getString(com.fadcam.R.string.textlab_letters_mine_tip),
                com.fadcam.R.drawable.ic_tl_plain);
        lettersRow.addView(looksFont);
        lettersRow.addView(myFont);
        addView(lettersRow);

        lightRow = row(c);
        lightRow.addView(small(c, c.getString(com.fadcam.R.string.textlab_light), com.fadcam.R.drawable.ic_tl_light));
        still = pill(c, c.getString(com.fadcam.R.string.textlab_light_still), c.getString(com.fadcam.R.string.textlab_light_still_tip), com.fadcam.R.drawable.ic_tl_still);
        sway = pill(c, c.getString(com.fadcam.R.string.textlab_light_sway), c.getString(com.fadcam.R.string.textlab_light_sway_tip), com.fadcam.R.drawable.ic_tl_sway);
        record = pill(c, c.getString(com.fadcam.R.string.textlab_record_tilt), c.getString(com.fadcam.R.string.textlab_record_tilt_tip),
                com.fadcam.R.drawable.ic_tl_record_tilt);
        lightRow.addView(still);
        lightRow.addView(sway);
        lightRow.addView(record);
        pad = new TlLightPad(c);
        LayoutParams plp = new LayoutParams(dp(64), dp(40));
        plp.setMarginStart(dp(8));
        lightRow.addView(pad, plp);
        addView(lightRow);

        progressRow = row(c);
        progressRow.addView(small(c, c.getString(com.fadcam.R.string.textlab_plays), com.fadcam.R.drawable.ic_tl_plays));
        byItself = pill(c, c.getString(com.fadcam.R.string.textlab_by_itself), c.getString(com.fadcam.R.string.textlab_by_itself_tip),
                com.fadcam.R.drawable.ic_tl_by_itself);
        pinned = pill(c, c.getString(com.fadcam.R.string.textlab_pinned), c.getString(com.fadcam.R.string.textlab_pinned_tip), com.fadcam.R.drawable.ic_tl_pinned);
        progressRow.addView(byItself);
        progressRow.addView(pinned);
        progress = new SeekBar(c);
        progress.setMax(1000);
        progressRow.addView(progress, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        addView(progressRow);

        note = new TextView(c);
        note.setTextColor(DIM);
        note.setTextSize(11);
        addView(note);

        wire();
        loadShelf(c);
        refresh();
    }

    // ---- building -----------------------------------------------------------------------------------

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(4), 0, dp(4));
        return r;
    }

    private TextView small(Context c, String s, int iconRes) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(DIM);
        t.setTextSize(12);
        t.setMinWidth(dp(44));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(0, 0, dp(8), 0);
        icon(t, iconRes, DIM, 16);
        return t;
    }

    /** A TextLab icon before the words (owner-approved set, 11-12), tinted {@code colour}. */
    private void icon(TextView t, int res, int colour, int sizeDp) {
        android.graphics.drawable.Drawable d = getContext().getDrawable(res);
        if (d == null) return;
        d = d.mutate();
        d.setTint(colour);
        d.setBounds(0, 0, dp(sizeDp), dp(sizeDp));
        t.setCompoundDrawablesRelative(d, null, null, null);
        t.setCompoundDrawablePadding(dp(5));
    }

    private TextView pill(Context c, String text, String hover, int iconRes) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(12.5f);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(32));
        t.setPadding(dp(12), 0, dp(12), 0);
        t.setContentDescription(hover);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) t.setTooltipText(hover);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        lp.setMarginEnd(dp(6));
        t.setLayoutParams(lp);
        t.setTag(iconRes);
        t.setPadding(dp(10), 0, dp(12), 0);
        paint(t, false);
        return t;
    }

    /** ON = solid cyan with the words cut out (ground-coloured); off = a zinc pill. */
    private void paint(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(16));
        g.setColor(on ? CYAN : CONTROL);
        t.setBackground(g);
        t.setTextColor(on ? GROUND : INK);
        // the icon is cut out with the words: ground-coloured on cyan
        if (t.getTag() instanceof Integer) icon(t, (Integer) t.getTag(), on ? GROUND : INK, 16);
        t.setSelected(on);
    }

    private void loadShelf(Context c) {
        shelf.clear();
        shelf.addAll(TextLookShelf.builtIn(c));
        showChips();
        JoyFolderHome.io().execute(() -> {
            List<TextLookShelf.Item> more = TextLookShelf.inFolder(c);
            if (more.isEmpty()) return;
            // the person's own copy of a built-in look stands in its place (the user's copy wins)
            List<TextLookShelf.Item> all = TlLookFiles.merged(TextLookShelf.builtIn(c), more);
            post(() -> {
                shelf.clear();
                shelf.addAll(all);
                showChips();
            });
        });
    }

    /** "Plain" first, then every look on the shelf; the title's own look chosen. */
    private void showChips() {
        List<LookChipRow.Chip> list = new ArrayList<>();
        list.add(new LookChipRow.Chip(getContext().getString(com.fadcam.R.string.textlab_chip_plain)).withIcon(com.fadcam.R.drawable.ic_tl_plain));
        for (TextLookShelf.Item it : shelf) list.add(new LookChipRow.Chip(it.name));
        chips.setChips(list);
        for (int i = 0; i < shelf.size(); i++) {
            final int at = i + 1;
            JSONLook l = new JSONLook(shelf.get(i));
            TextLabPreviews.get(getContext()).chip(l.look, l.words, f -> chips.setSheet(at, f));
        }
        chips.choose(chosenIndex());
    }

    /** A shelf item's look and the words its chip shows. */
    private static final class JSONLook {
        final org.json.JSONObject look;
        final String words;

        JSONLook(TextLookShelf.Item it) {
            look = it.look;
            words = it.look.optString("sample", "TEXT");
        }
    }

    private int chosenIndex() {
        TitleLook t = item.getTextLook();
        if (t == null) return 0;
        for (int i = 0; i < shelf.size(); i++) if (shelf.get(i).key.equals(t.key)) return i + 1;
        return -1;   // a look from a pack no longer installed: the title keeps it, no chip lights
    }

    // ---- behaviour ----------------------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private void wire() {
        chips.setOnPick(i -> {
            TitleLook before = item.getTextLook() == null ? null : item.getTextLook().copy();
            TitleLook after = null;
            if (i > 0) {
                TextLookShelf.Item it = shelf.get(i - 1);
                after = TitleLook.of(it.key, it.name, it.look.toString());
                if (before != null) {   // keep the light the person set; knobs belonged to the old look
                    after.ownLetters = before.ownLetters;
                    after.light = before.light;
                    after.stillX = before.stillX;
                    after.stillY = before.stillY;
                    after.keys.copyFrom(before.keys);
                    after.keys.removeProperty(TitleLook.PROGRESS);
                }
            }
            disarm();
            host.apply(before, after, after == null ? getContext().getString(com.fadcam.R.string.textlab_undo_plain_text)
                    : getContext().getString(com.fadcam.R.string.textlab_undo_look, after.name));
            refresh();
        });
        looksFont.setOnClickListener(v -> setLetters(false));
        myFont.setOnClickListener(v -> setLetters(true));
        still.setOnClickListener(v -> setLight(TitleLook.STILL));
        sway.setOnClickListener(v -> setLight(TitleLook.SWAY));
        record.setOnClickListener(v -> {
            if (armed) disarm();
            else arm();
            refresh();
        });
        pad.onMoved = (x, y, done) -> {
            TitleLook t = item.getTextLook();
            if (t == null) return;
            if (!done) {   // live while dragging; one undo step on release
                if (padBefore == null) padBefore = t.copy();
                t.stillX = x;
                t.stillY = y;
                host.changed();
                return;
            }
            TitleLook before = padBefore != null ? padBefore : t.copy();
            padBefore = null;
            t.stillX = x;
            t.stillY = y;
            host.apply(before, t.copy(), getContext().getString(com.fadcam.R.string.textlab_undo_move_light));
        };
        byItself.setOnClickListener(v -> {
            TitleLook t = item.getTextLook();
            if (t == null || !t.progressPinned()) return;
            TitleLook before = t.copy(), after = t.copy();
            after.keys.removeProperty(TitleLook.PROGRESS);
            host.apply(before, after, getContext().getString(com.fadcam.R.string.textlab_undo_plays_by_itself));
            refresh();
        });
        pinned.setOnClickListener(v -> pinAtPlayhead(progress.getProgress() / 1000f));
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (!user) return;
                TitleLook t = item.getTextLook();
                if (t == null) return;
                if (progressBefore == null) progressBefore = t.copy();
                t.pinProgress(host.playheadLocalMs(), p / 1000f);
                host.changed();
            }

            @Override public void onStartTrackingTouch(SeekBar s) {
            }

            @Override public void onStopTrackingTouch(SeekBar s) {
                TitleLook t = item.getTextLook();
                if (t == null || progressBefore == null) return;
                host.apply(progressBefore, t.copy(), getContext().getString(com.fadcam.R.string.textlab_undo_set_progress));
                progressBefore = null;
                refresh();
            }
        });
    }

    @Nullable private TitleLook padBefore, progressBefore;

    private void setLetters(boolean mine) {
        TitleLook t = item.getTextLook();
        if (t == null || t.ownLetters == mine) {
            refresh();
            return;
        }
        TitleLook before = t.copy(), after = t.copy();
        after.ownLetters = mine;
        host.apply(before, after, getContext().getString(mine ? com.fadcam.R.string.textlab_undo_letters_mine
                : com.fadcam.R.string.textlab_undo_letters_look));
        refresh();
    }

    private void setLight(String mode) {
        TitleLook t = item.getTextLook();
        if (t == null) return;
        disarm();
        if (mode.equals(t.light)) {
            refresh();
            return;
        }
        TitleLook before = t.copy(), after = t.copy();
        after.light = mode;
        host.apply(before, after, getContext().getString(mode.equals(TitleLook.STILL) ? com.fadcam.R.string.textlab_undo_light_still
                : com.fadcam.R.string.textlab_undo_light_sway));
        refresh();
    }

    private void pinAtPlayhead(float value) {
        TitleLook t = item.getTextLook();
        if (t == null) return;
        TitleLook before = t.copy(), after = t.copy();
        after.pinProgress(host.playheadLocalMs(), value);
        host.apply(before, after, getContext().getString(com.fadcam.R.string.textlab_undo_pin_progress));
        refresh();
    }

    private void arm() {
        if (item.getTextLook() == null || !take.available()) return;
        armed = true;
        host.catchHold(() -> {
            TitleLook t = item.getTextLook();
            if (t != null) take.start(t, host);
        }, () -> {
            take.stop();
            refresh();
        }, getContext().getString(com.fadcam.R.string.textlab_hold_to_record));
    }

    private void disarm() {
        if (take.recording()) take.stop();
        if (!armed) return;
        armed = false;
        host.catchHold(null, null, null);
    }

    /** The drawer closed or moved on: never leave a take running or the preview catching holds. */
    @Override
    protected void onDetachedFromWindow() {
        disarm();
        super.onDetachedFromWindow();
    }

    /** Show the title's state. */
    public void refresh() {
        TitleLook t = item.getTextLook();
        if (chips.chosen() != chosenIndex()) chips.choose(chosenIndex());   // a look picked in TextLab
        boolean on = t != null;
        lightRow.setVisibility(on ? VISIBLE : GONE);
        lettersRow.setVisibility(on ? VISIBLE : GONE);
        if (on) {
            paint(looksFont, !t.ownLetters);
            paint(myFont, t.ownLetters);
        }
        editIn.setVisibility(on ? VISIBLE : GONE);   // a plain title has no look to edit
        progressRow.setVisibility(on && t.hasProgress() ? VISIBLE : GONE);
        if (on) {
            paint(still, TitleLook.STILL.equals(t.light) && !armed);
            paint(sway, TitleLook.SWAY.equals(t.light) && !armed);
            paint(record, armed || TitleLook.TAKE.equals(t.light));
            record.setText(getContext().getString(armed ? com.fadcam.R.string.textlab_armed : TitleLook.TAKE.equals(t.light)
                    ? com.fadcam.R.string.textlab_recorded_tilt : com.fadcam.R.string.textlab_record_tilt));
            pad.set(t.stillX, t.stillY);
            pad.setVisibility(TitleLook.TAKE.equals(t.light) && !armed ? GONE : VISIBLE);
            boolean pin = t.progressPinned();
            paint(byItself, !pin);
            paint(pinned, pin);
            progress.setEnabled(true);
            progress.setProgress(Math.round(1000 * t.keys.valueAt(TitleLook.PROGRESS, host.playheadLocalMs(), 0f)));
        }
        record.setEnabled(take.available());
        note.setText(!on ? "" : !take.available() ? getContext().getString(com.fadcam.R.string.textlab_no_tilt)
                : armed ? getContext().getString(com.fadcam.R.string.textlab_note_hold) : "");
        note.setVisibility(note.getText().length() > 0 ? VISIBLE : GONE);
    }

    // ---- the little pad where the light sits ---------------------------------------------------------

    /** A small pad: the dot is where the light is (the middle = straight on); drag it. */
}
