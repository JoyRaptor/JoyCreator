package com.fadcam.ui.dialogkit;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** What a {@link JoyBanner} is laid out with, so that its buttons always have their room first and its words get all that is left. */
final class BannerParts {

    private BannerParts() { }

    /** The message: as many lines as there is room for, and "\u2026" only when it still does not fit. */
    static final class Words extends TextView {
        /** The tallest it may be, px: a message has only its share of the screen, and what is under it needs room too. */
        int most = Integer.MAX_VALUE;
        /** The tallest it may be so as not to lie on a field being typed in, px. Two lines it gets all the same: less says nothing. */
        int near = Integer.MAX_VALUE;

        Words(@NonNull Context c) {
            super(c);
            setEllipsize(TextUtils.TruncateAt.END);
            setMaxLines(Integer.MAX_VALUE);
        }

        private int madeForWidth = -1, madeForRoom = -1, madeNear = -1;

        @Override
        protected void onMeasure(int w, int h) {
            int room = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? most : Math.min(most, MeasureSpec.getSize(h));
            int any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            // (only when the room is another: a new limit asks for a new layout, and would ask again on every frame)
            boolean again = w != madeForWidth || room != madeForRoom || near != madeNear;
            madeForWidth = w;
            madeForRoom = room;
            madeNear = near;
            if (again && getMaxLines() != Integer.MAX_VALUE) setMaxLines(Integer.MAX_VALUE);
            super.onMeasure(w, any);
            if (!again || getLayout() == null) return;
            int round = getCompoundPaddingTop() + getCompoundPaddingBottom();
            int two = getLayout().getLineBottom(Math.min(2, getLayout().getLineCount()) - 1) + round;
            // A window made exactly as tall as two lines came out a few pixels under what this counts, and one line was all it
            // said: less than half a line short of two is two.
            if (near != Integer.MAX_VALUE && room < two && two - room < getLineHeight() / 2) room = two;
            room = Math.min(room, Math.max(near, two));
            if (getMeasuredHeight() <= room) return;
            int left = room - round, fit = 1;
            while (fit < getLayout().getLineCount() && getLayout().getLineBottom(fit) <= left) fit++;
            setMaxLines(fit);
            super.onMeasure(w, any);
        }
    }

    /** The words above, the buttons below: the buttons are measured first. */
    static final class Column extends LinearLayout {
        @Nullable private Words words;
        @Nullable private View foot;
        private int round;
        /** The tallest the words and the buttons may be together, px. */
        int limit = Integer.MAX_VALUE;
        /** The same, so as not to lie on a field being typed in ({@link Words#near}). */
        int near = Integer.MAX_VALUE;

        Column(@NonNull Context c) {
            super(c);
            setOrientation(VERTICAL);
            setClipChildren(false);
            setClipToPadding(false);
        }

        /** {@code round}: the empty space above and below the words, px. */
        void share(@NonNull Words words, @NonNull View foot, int round) {
            this.words = words;
            this.foot = foot;
            this.round = round;
        }

        @Override
        protected void onMeasure(int w, int h) {
            if (words != null && foot != null) {
                measureChild(foot, w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int all = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? limit : Math.min(limit, MeasureSpec.getSize(h));
                words.most = Math.max(0, all - foot.getMeasuredHeight() - round);
                words.near = near == Integer.MAX_VALUE ? near : near - foot.getMeasuredHeight() - round;
                words.forceLayout();
            }
            super.onMeasure(w, h);
        }
    }

    /** One or two buttons side by side, or under each other where the letters are too large for that. */
    static final class Pills extends LinearLayout {
        private final int gap;

        Pills(@NonNull Context c, int gap) {
            super(c);
            this.gap = gap;
            setGravity(Gravity.END);
        }

        @Override
        protected void onMeasure(int w, int h) {
            int need = getPaddingLeft() + getPaddingRight();
            int any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                c.measure(any, any);
                need += c.getMeasuredWidth() + ((MarginLayoutParams) c.getLayoutParams()).getMarginStart();
            }
            boolean under = getChildCount() > 1 && MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED && need > MeasureSpec.getSize(w);
            if (under != (getOrientation() == VERTICAL)) {
                setOrientation(under ? VERTICAL : HORIZONTAL);
                for (int i = 1; i < getChildCount(); i++) ((MarginLayoutParams) getChildAt(i).getLayoutParams()).topMargin = under ? gap : 0;
            }
            super.onMeasure(w, h);
        }
    }
}
