package com.fadcam.forensics.ui;

import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.library.LibraryViews;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Draws a {@link MomentWall}: headings over the whole width, and cards. A tap opens, a long press begins to choose. */
final class MomentWallAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface Hand {
        void open(@NonNull MomentSieve.Card card);
        /** A card or a whole heading was chosen or let go. */
        void choiceChanged();
    }

    private static final int HEADING = 0, CARD = 1;
    private static final Object CHOICE = new Object();

    private final MomentWall wall;
    private final SeenMoments seen;
    private final Hand hand;
    private WallLook look;
    private int across = 1;
    private boolean byMonth, headed;

    MomentWallAdapter(@NonNull MomentWall wall, @NonNull SeenMoments seen, @NonNull WallLook look, @NonNull Hand hand) {
        this.wall = wall;
        this.seen = seen;
        this.look = look;
        this.hand = hand;
        setHasStableIds(true);
    }

    /** Another look, or another number across: every card is built anew. */
    void look(@NonNull WallLook look, int across, @NonNull RecyclerView list) {
        this.look = look;
        this.across = across;
        list.setRecycledViewPool(new RecyclerView.RecycledViewPool());
        list.setAdapter(null);
        list.setAdapter(this);
    }

    void refill(@NonNull MomentWall.Bands bands) {
        byMonth = bands == MomentWall.Bands.MONTH;
        headed = bands == MomentWall.Bands.DAY;
        notifyDataSetChanged();
    }

    void choice() {
        notifyItemRangeChanged(0, getItemCount(), CHOICE);
    }

    @NonNull GridLayoutManager.SpanSizeLookup spans(@NonNull GridLayoutManager grid) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int at) {
                return getItemViewType(at) == HEADING ? grid.getSpanCount() : 1;
            }
        };
    }

    @Override public int getItemCount() {
        return wall.size();
    }

    @Override public int getItemViewType(int at) {
        return wall.at(at).card == null ? HEADING : CARD;
    }

    @Override public long getItemId(int at) {
        MomentWall.Line l = wall.at(at);
        if (l.card == null) return ~Math.abs(l.band);            // below zero, where no card is
        long h = 0xcbf29ce484222325L;                             // FNV-1a
        String id = MomentWall.id(l.card);
        for (int i = 0; i < id.length(); i++) h = (h ^ id.charAt(i)) * 0x100000001b3L;
        return h & Long.MAX_VALUE;
    }

    /** The heading a line belongs to, for the bubble at the scroll bar. */
    @NonNull String heading(@NonNull Context c, int at) {
        if (at < 0 || at >= wall.size() || wall.at(at).band == 0) return "";
        return band(c, wall.at(at).band, byMonth);
    }

    @NonNull static String band(@NonNull Context c, long at, boolean month) {
        Locale l = Locale.getDefault();
        if (month) return new SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "LLLLyyyy"), l).format(new Date(at));
        if (DateUtils.isToday(at)) return c.getString(R.string.library_band_today);
        Calendar day = Calendar.getInstance(), next = Calendar.getInstance();
        day.setTimeInMillis(at);
        boolean thisYear = day.get(Calendar.YEAR) == next.get(Calendar.YEAR);
        next.setTimeInMillis(at);
        next.add(Calendar.DAY_OF_YEAR, 1);                       // not 24 hours: the clocks change twice a year
        if (DateUtils.isToday(next.getTimeInMillis())) return c.getString(R.string.library_band_yesterday);
        return new SimpleDateFormat(DateFormat.getBestDateTimePattern(l, thisYear ? "EEEEdMMMM" : "EEEEdMMMMyyyy"), l).format(day.getTime());
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        Context c = parent.getContext();
        if (type == HEADING) return new Heading(c);
        MomentCard card = new MomentCard(c, look, across);
        int m = SheetKit.dp(c, look.look == WallLook.Look.PICTURES ? 1.5f : across > 2 ? 3 : 4);
        RecyclerView.LayoutParams p = new RecyclerView.LayoutParams(-1, -2);
        p.setMargins(m, m, m, m);
        card.setLayoutParams(p);
        RecyclerView.ViewHolder h = new RecyclerView.ViewHolder(card) {};
        card.setOnClickListener(v -> {
            MomentSieve.Card it = cardOf(h);
            if (it == null) return;
            if (wall.choosing()) toggle(it); else hand.open(it);
        });
        card.setOnLongClickListener(v -> {
            MomentSieve.Card it = cardOf(h);
            if (it == null) return false;
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            toggle(it);
            return true;
        });
        return h;
    }

    private MomentSieve.Card cardOf(RecyclerView.ViewHolder h) {
        int at = h.getBindingAdapterPosition();
        return at == RecyclerView.NO_POSITION ? null : wall.at(at).card;
    }

    private void toggle(MomentSieve.Card card) {
        wall.toggle(card);
        hand.choiceChanged();
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int at, @NonNull List<Object> what) {
        if (!what.contains(CHOICE)) {
            super.onBindViewHolder(h, at, what);
            return;
        }
        MomentWall.Line l = wall.at(at);
        if (l.card == null) ((Heading) h).show(l.band);
        else if (wall.choosing()) ((MomentCard) h.itemView).choice(true, wall.chosen(l.card));
        else onBindViewHolder(h, at);                            // the marks for what is new come back
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int at) {
        MomentWall.Line l = wall.at(at);
        if (l.card == null) {
            ((Heading) h).show(l.band);
            return;
        }
        boolean fresh = false;
        for (com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia r : l.card.pictures) fresh |= seen.isNew(r);
        ((MomentCard) h.itemView).show(l.card, fresh, !headed, wall.choosing(), wall.chosen(l.card));
    }

    /** "Today · 12", and while choosing a tick for all of it. */
    private final class Heading extends RecyclerView.ViewHolder {
        private final TextView words, tick;
        private long band;

        Heading(Context c) {
            super(new LinearLayout(c));
            LinearLayout row = (LinearLayout) itemView;
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(SheetKit.dp(c, 44));
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            LinearLayout label = SheetKit.sectionLabel(c, "", 0);
            label.setPadding(SheetKit.dp(c, 6), SheetKit.dp(c, 14), SheetKit.dp(c, 6), SheetKit.dp(c, 6));
            words = (TextView) label.getChildAt(label.getChildCount() - 1);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            tick = LibraryViews.glyph(c, 15, Studio.GROUND);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(SheetKit.dp(c, 22), SheetKit.dp(c, 22));
            p.setMarginEnd(SheetKit.dp(c, 10));
            row.addView(tick, p);
            row.setOnClickListener(v -> all());
            row.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                all();
                return true;
            });
        }

        private void all() {
            wall.toggleBand(band);
            hand.choiceChanged();
        }

        void show(long band) {
            this.band = band;
            Context c = itemView.getContext();
            words.setText(c.getString(R.string.library_band_count, band(c, band, byMonth), wall.in(band)));
            boolean choosing = wall.choosing(), on = choosing && wall.bandChosen(band);
            tick.setVisibility(choosing ? View.VISIBLE : View.GONE);
            itemView.setClickable(choosing);                     // only while choosing: a stray tap must not begin it
            MomentCard.paintTick(tick, on);
            itemView.setContentDescription(!choosing ? null
                    : c.getString(on ? R.string.library_chosen_desc : R.string.library_not_chosen_desc, words.getText()));
        }
    }
}
