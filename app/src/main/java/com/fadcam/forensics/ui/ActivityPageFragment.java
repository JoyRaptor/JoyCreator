package com.fadcam.forensics.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.forensics.data.local.model.SeenAt;
import com.fadcam.forensics.ui.view.SlantChip;
import com.fadcam.ui.ClockWords;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.type.Type;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** What Detect saw when: the day's hours on top, and under them the chosen hour's pictures and where in the picture it was (FR1-d6). */
public final class ActivityPageFragment extends Fragment {
    private static final String TAG = "ActivityPage";
    private static final long DAY = 24 * 3600_000L;
    private static final long[] SPANS = {DAY, 7 * DAY, 30 * DAY, 0};
    private static final int[] SPAN_NAMES = {R.string.detect_hours_day, R.string.detect_hours_week, R.string.detect_hours_month, R.string.detect_hours_all};
    private static final int[] KIND_NAMES = {R.string.forensics_filter_person, R.string.forensics_filter_vehicle, R.string.forensics_filter_pet, R.string.forensics_filter_object};
    private static final int[] PLACE_NAMES = {R.string.detect_place_1, R.string.detect_place_2, R.string.detect_place_3, R.string.detect_place_4,
            R.string.detect_place_5, R.string.detect_place_6, R.string.detect_place_7, R.string.detect_place_8, R.string.detect_place_9};
    private static final int MOST_PICTURES = 40;

    private HoursView hours;
    private PlacesView places;
    private ChipGroup spans, kinds;
    private TextView hourWords, about;
    private LinearLayout pictures;
    private View picturesRow, below;

    private int span, kind = MomentHours.ALL, hour = -1, asked;
    private List<SeenAt> seen = Collections.emptyList();
    /** The surest picture of each moment that has one. */
    private Map<String, ForensicsSnapshotWithMedia> picture = Collections.emptyMap();
    private MomentHours sums = new MomentHours();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        if (state != null) {
            span = state.getInt("span");
            kind = state.getInt("kind", MomentHours.ALL);
            hour = state.getInt("hour", -1);
        }
        LivePage page = new LivePage(c, getString(R.string.forensics_insights_title), () -> OverlayNavUtil.popLevel(requireActivity()));
        page.setId(R.id.detect_hours);
        page.stage.setBackgroundColor(Studio.PANEL);
        hours = new HoursView(c, h -> {
            hour = h;
            hour();
        });
        hours.setId(R.id.detect_hours_bars);
        page.stage.addView(hours, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout all = new LinearLayout(c);
        all.setOrientation(LinearLayout.VERTICAL);
        spans = chips(c);
        for (int i = 0; i < SPANS.length; i++) {
            int which = i;
            chip(spans, getString(SPAN_NAMES[i]), i == span, v -> {
                span = which;
                hour = -1;
                read();
            });
        }
        all.addView(spans);
        kinds = chips(c);
        all.addView(kinds);
        hourWords = words(c, 14.5f, Studio.INK, Type.SEMIBOLD);
        hourWords.setId(R.id.detect_hours_words);
        all.addView(hourWords, under(16));
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        pictures = new LinearLayout(c);
        scroll.addView(pictures);
        picturesRow = scroll;
        all.addView(scroll, under(8));
        LinearLayout rest = new LinearLayout(c);
        rest.setOrientation(LinearLayout.VERTICAL);
        TextView where = words(c, 14.5f, Studio.INK, Type.SEMIBOLD);
        where.setText(R.string.detect_hours_where);
        rest.addView(where, under(20));
        places = new PlacesView(c);
        rest.addView(places, under(8));
        about = words(c, 13f, Studio.INK_DIM, Type.REGULAR);
        about.setLineSpacing(0, 1.35f);
        rest.addView(about, under(14));
        below = rest;
        all.addView(rest);
        page.foot(all);
        ViewGroup.LayoutParams p = all.getLayoutParams();
        p.width = ViewGroup.LayoutParams.MATCH_PARENT;
        ((LinearLayout.LayoutParams) p).topMargin = dp(8);
        below.setVisibility(View.GONE);
        return page;
    }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        out.putInt("span", span);
        out.putInt("kind", kind);
        out.putInt("hour", hour);
    }

    /** Again when one comes back from a picture: it may have been deleted. */
    @Override public void onResume() {
        super.onResume();
        read();
    }

    private void read() {
        Context app = requireContext().getApplicationContext();
        long since = SPANS[span] == 0 ? 0 : System.currentTimeMillis() - SPANS[span];
        int mine = ++asked;
        new Thread(() -> {
            List<SeenAt> moments = new ArrayList<>();
            Map<String, ForensicsSnapshotWithMedia> surest = new HashMap<>();
            try {
                ForensicsDatabase db = ForensicsDatabase.getInstance(app);
                moments = db.aiEventDao().seenSince(since);
                for (ForensicsSnapshotWithMedia r : db.aiEventSnapshotDao().getGallerySnapshots(null, 0f, null, since, Integer.MAX_VALUE)) {
                    if (r.imageUri == null || r.imageUri.isEmpty()) continue;
                    ForensicsSnapshotWithMedia was = surest.get(r.eventUid);
                    if (was == null || r.confidence > was.confidence) surest.put(r.eventUid, r);
                }
            } catch (RuntimeException e) {
                FLog.w(TAG, "could not be read", e);
            }
            List<SeenAt> got = moments;
            View v = getView();
            if (v != null) v.post(() -> {
                if (mine != asked || !isAdded() || getView() == null) return;       // another span was asked for meanwhile
                seen = got;
                picture = surest;
                show();
            });
        }, TAG).start();
    }

    private void show() {
        sums = MomentHours.of(seen, kind, TimeZone.getDefault());
        if (hour < 0 || sums.hours[hour] == 0) hour = sums.busiest();
        String n = String.format(Locale.getDefault(), "%,d", sums.count);
        hours.show(sums.hours, n, getResources().getQuantityString(R.plurals.detect_hours_moments, sums.count), hour);

        kinds.removeAllViews();
        kinds.setVisibility(sums.everything == 0 ? View.GONE : View.VISIBLE);
        kindChip(getString(R.string.forensics_filter_all), sums.everything, MomentHours.ALL);
        for (int k = 0; k < 4; k++) if (sums.kinds[k] > 0 || k == kind) kindChip(getString(KIND_NAMES[k]), sums.kinds[k], k);

        below.setVisibility(sums.count == 0 ? View.GONE : View.VISIBLE);
        if (sums.count > 0) {
            places.show(sums.places);
            int most = MomentHours.most(sums.places);
            places.setVisibility(most < 0 ? View.GONE : View.VISIBLE);
            if (most >= 0) places.setContentDescription(getString(R.string.detect_hours_where_most, getString(PLACE_NAMES[most])));
            about.setText(about());
        }
        hour();
    }

    private String about() {
        Context c = requireContext();
        StringBuilder s = new StringBuilder();
        int busy = sums.busiest();
        s.append(getString(R.string.detect_hours_busiest, HoursView.name(c, busy), HoursView.name(c, busy + 1)));
        int[] quiet = sums.quiet();
        if (quiet != null) s.append('\n').append(getString(R.string.detect_hours_quiet, HoursView.name(c, quiet[0]), HoursView.name(c, quiet[0] + quiet[1])));
        java.text.SimpleDateFormat f = ClockWords.dayAndTime(c, "MMMd");
        if (sums.last > sums.first) s.append('\n').append(getString(R.string.detect_hours_first_last, f.format(new Date(sums.first)), f.format(new Date(sums.last))));
        s.append('\n').append(getString(R.string.detect_hours_sure, sums.sure, sums.count));
        return s.toString();
    }

    /** The chosen hour: how many, and a picture of each. */
    private void hour() {
        Context c = requireContext();
        pictures.removeAllViews();
        if (hour < 0) {
            hourWords.setText(R.string.detect_hours_nothing);
            hours.setContentDescription(hourWords.getText());
            picturesRow.setVisibility(View.GONE);
            return;
        }
        int n = sums.hours[hour];
        String span = getString(R.string.detect_hours_from_to, HoursView.name(c, hour), HoursView.name(c, hour + 1));
        hourWords.setText(n == 0 ? getString(R.string.detect_hours_none, span) : getResources().getQuantityString(R.plurals.detect_hours_in, n, span, n));
        hours.setContentDescription(hourWords.getText());
        boolean covered = SharedPreferencesManager.getInstance(c).isLabHideThumbnailsEnabled();
        Calendar k = Calendar.getInstance();
        int there = 0;
        for (SeenAt s : seen) {                                     // newest first
            if (there >= MOST_PICTURES) break;
            if (MomentHours.hour(s.at, k) != hour || kind != MomentHours.ALL && MomentHours.KINDS.indexOf(s.type) != kind) continue;
            ForensicsSnapshotWithMedia r = picture.get(s.uid);
            if (r == null) continue;
            pictures.addView(tile(c, r, covered));
            there++;
        }
        picturesRow.setVisibility(there == 0 ? View.GONE : View.VISIBLE);
        picturesRow.scrollTo(0, 0);
    }

    private View tile(Context c, ForensicsSnapshotWithMedia r, boolean covered) {
        FrameLayout box = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Studio.RAISED);
        g.setCornerRadius(dp(10));
        box.setBackground(g);
        box.setClipToOutline(true);
        if (covered) {
            TextView eye = new TextView(c);
            eye.setTypeface(SheetKit.icons(c));
            eye.setText("visibility_off");
            eye.setTextSize(20);
            eye.setTextColor(Studio.INK_FAINT);
            box.addView(eye, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        } else {
            ImageView v = new ImageView(c);
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            box.addView(v, new FrameLayout.LayoutParams(-1, -1));
            Glide.with(this).load(Uri.parse(r.imageUri)).centerCrop().into(v);
        }
        String what = r.className == null ? "" : r.className;
        SheetKit.label(box, what + ", " + ClockWords.dayAndTime(c, "MMMd").format(new Date(r.capturedEpochMs)));
        SheetKit.press(box);
        box.setOnClickListener(v -> startActivity(MomentOpen.intent(requireContext(), r, r.mediaMissing)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(96), dp(96));
        p.setMarginEnd(dp(6));
        box.setLayoutParams(p);
        return box;
    }

    private void kindChip(String name, int count, int k) {
        chip(kinds, getString(R.string.forensics_filter_with_count, name, count), k == kind, v -> {
            kind = k;
            show();
        });
    }

    private ChipGroup chips(Context c) {
        ChipGroup g = new ChipGroup(c);
        g.setSingleSelection(true);
        g.setSelectionRequired(true);
        g.setChipSpacingHorizontal(dp(3));
        g.setChipSpacingVertical(dp(6));
        g.setPadding(0, dp(4), 0, dp(6));
        return g;
    }

    private void chip(ChipGroup g, String text, boolean on, View.OnClickListener tap) {
        SlantChip chip = (SlantChip) getLayoutInflater().inflate(R.layout.detect_sheet_chip, g, false);
        chip.setId(View.generateViewId());
        chip.setText(text);
        chip.setCheckable(true);
        SheetKit.label(chip, text);
        g.addView(chip);
        if (on) g.check(chip.getId());
        chip.setOnClickListener(tap);
    }

    private static TextView words(Context c, float size, int colour, int weight) {
        TextView t = new TextView(c);
        t.setTextSize(size);
        t.setTextColor(colour);
        Type.body(t, weight);
        return t;
    }

    private LinearLayout.LayoutParams under(int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(gap);
        return p;
    }

    private int dp(float v) {
        return SheetKit.dp(requireContext(), v);
    }
}
