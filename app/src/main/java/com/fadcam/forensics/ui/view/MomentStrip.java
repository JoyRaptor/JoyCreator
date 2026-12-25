package com.fadcam.forensics.ui.view;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.fadcam.R;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.entity.AiEventSnapshotEntity;
import com.fadcam.forensics.service.FilmFiles;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;

/**
 * The pictures of one moment in a row, in the order they were taken; the one on screen has a cyan edge. Tap one to
 * see it large. Stays away when a moment has only one picture.
 */
public class MomentStrip extends HorizontalScrollView {

    /** The most a moment shows here (its limit while recording is lower). */
    private static final int MOST = 60;

    public interface OnPick { void onPick(@NonNull AiEventSnapshotEntity picture); }

    private final LinearLayout row;
    private final List<AiEventSnapshotEntity> pictures = new ArrayList<>();

    public MomentStrip(@NonNull Context context) { this(context, null); }

    public MomentStrip(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setHorizontalFadingEdgeEnabled(true);
        setFadingEdgeLength(SheetKit.dp(context, 20));
        row = new LinearLayout(context);
        addView(row);
        setVisibility(GONE);
    }

    /** Read the moment's pictures and show them when there is more than one. */
    public void show(@Nullable String moment, @NonNull Uri current, @NonNull OnPick pick) {
        if (moment == null || moment.isEmpty()) return;
        Context app = getContext().getApplicationContext();
        new Thread(() -> {
            List<AiEventSnapshotEntity> read = new ArrayList<>();
            try {
                for (AiEventSnapshotEntity p : ForensicsDatabase.getInstance(app).aiEventSnapshotDao().getByEventUid(moment, MOST)) {
                    if (p.imageUri != null && !FilmFiles.gone(app, p.imageUri)) read.add(p);
                }
            } catch (RuntimeException e) {
                com.fadcam.FLog.w("MomentStrip", "the moment's pictures could not be read", e);
            }
            post(() -> fill(read, current, pick));
        }, "MomentStrip").start();
    }

    private void fill(List<AiEventSnapshotEntity> read, Uri current, OnPick pick) {
        if (read.size() < 2) return;
        Context c = getContext();
        pictures.clear();
        pictures.addAll(read);
        row.removeAllViews();
        int edge = SheetKit.dp(c, 2);
        for (int i = 0; i < read.size(); i++) {
            AiEventSnapshotEntity p = read.get(i);
            ImageView v = new ImageView(c);
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            v.setPadding(edge, edge, edge, edge);
            v.setClipToOutline(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(SheetKit.dp(c, 72), SheetKit.dp(c, 48));
            lp.setMarginEnd(SheetKit.dp(c, 5));
            row.addView(v, lp);
            SheetKit.label(v, c.getString(R.string.detect_picture_of, i + 1, read.size(),
                    DateUtils.formatElapsedTime(Math.max(0L, p.timelineMs) / 1000L)));
            Glide.with(v).load(Uri.parse(p.imageUri)).centerCrop().into(v);
            v.setOnClickListener(x -> {
                mark(p.imageUri);
                pick.onPick(p);
            });
        }
        setVisibility(VISIBLE);
        mark(current.toString());
    }

    private void mark(String imageUri) {
        for (int i = 0; i < pictures.size(); i++) {
            boolean on = imageUri.equals(pictures.get(i).imageUri);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(SheetKit.dp(getContext(), 6));
            g.setColor(on ? Studio.ARMED : Studio.RAISED);
            android.view.View v = row.getChildAt(i);
            v.setBackground(g);
            v.setSelected(on);
            if (on) post(() -> smoothScrollTo(Math.max(0, v.getLeft() - getWidth() / 3), 0));
        }
    }
}
