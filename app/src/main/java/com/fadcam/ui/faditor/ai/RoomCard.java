package com.fadcam.ui.faditor.ai;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;
import com.fadcam.ui.faditor.ai.joybot.JoybotChatViews;

import cc.joycreator.joybrush.android.JoybotHands;

/**
 * What a room keeps behind Joybot's badge, as a part of his conversation (BOT-g1, owner 12-27: "Any option that come up from clicking
 * that … button … should be integrated in line"): one card in the chat with the room's own rows. JoyBrush gives its settings, files
 * and page; Avatar Studio what can be done from where the person stands. No room shows a list of its own in front of him.
 *
 * <p>A room calls {@link #give} with its {@link Rows} (held weakly: the giver keeps them) and {@link #gone} when it goes. The chat is
 * often a screen of its own with the room paused behind it, so the rows are made with the chat's context.
 */
public final class RoomCard {
    /** A room's rows. */
    public interface Rows {
        /** The line over them. */
        @NonNull CharSequence title(@NonNull Context chat);

        /**
         * The rows as they are now, or null for none. A row that changes a setting changes it and calls {@link #changed}; one whose
         * work is in the room runs it through {@code leave}.
         */
        @Nullable View rows(@NonNull Context chat, @NonNull Leave leave);
    }

    /** Puts the chat away, then does it in the room. */
    public interface Leave { void then(@NonNull Runnable act); }

    /** The drawing may still be opening when his badge is tapped: asked again this often, this many times. */
    private static final long AGAIN_MS = 300L;
    private static final int TRIES = 30;

    private static final java.util.Map<IdeaEngine.Room, java.lang.ref.WeakReference<Rows>> GIVEN = new java.util.EnumMap<>(IdeaEngine.Room.class);
    /** The card on screen (one chat at a time). */
    private static java.lang.ref.WeakReference<RoomCard> now = new java.lang.ref.WeakReference<>(null);

    /** {@code room} is open and these are its rows. On the main thread, as everything here. */
    public static void give(@NonNull IdeaEngine.Room room, @NonNull Rows rows) { GIVEN.put(room, new java.lang.ref.WeakReference<>(rows)); }

    /** The room is going (another one like it may have opened since: that one's rows stay). */
    public static void gone(@NonNull IdeaEngine.Room room, @NonNull Rows rows) {
        java.lang.ref.WeakReference<Rows> r = GIVEN.get(room);
        if (r != null && r.get() == rows) GIVEN.remove(room);
    }

    /** Something {@code room}'s rows show has changed, here or elsewhere: a card on screen shows it. */
    public static void changed(@NonNull IdeaEngine.Room room) {
        RoomCard c = now.get();
        if (c != null && c.room == room && c.card != null && c.card.isAttachedToWindow()) c.again(c.shown, false);
    }

    @Nullable
    private static Rows given(@NonNull IdeaEngine.Room room) {
        java.lang.ref.WeakReference<Rows> r = GIVEN.get(room);
        return r == null ? null : r.get();
    }

    private final Context chat;
    private final IdeaEngine.Room room;
    private final LinearLayout messages;
    private final ScrollView scroll;
    private final Runnable close;
    @Nullable private LinearLayout card;

    /** {@code close} puts the chat away. */
    RoomCard(@NonNull Context chat, @NonNull IdeaEngine.Room room, @NonNull LinearLayout messages, @NonNull ScrollView scroll, @NonNull Runnable close) {
        this.chat = chat;
        this.room = room;
        this.messages = messages;
        this.scroll = scroll;
        this.close = close;
    }

    /** "menu", "show me the menu": the card again, at the foot of the conversation. */
    static boolean asks(@NonNull String text) {
        return text.trim().toLowerCase(java.util.Locale.US).matches("(please )?((show|open|give)( me)? )?(the |your |joybrush'?s? )?menu( please)?[.!?]*");
    }

    /** The card at the foot of the conversation (the one before it goes). {@code open}: the group of rows unfolded, or null. */
    boolean show(@Nullable String open) { return show(open, 0); }

    private boolean show(@Nullable String open, int tries) {
        View rows = rows(open);
        if (rows == null) {
            if (room == IdeaEngine.Room.JOYBRUSH && JoybotHands.isOpen() && tries < TRIES) {
                messages.postDelayed(() -> { if (card == null && messages.isAttachedToWindow()) show(open, tries + 1); }, AGAIN_MS);
            }
            return false;
        }
        if (card != null) messages.removeView(card);
        card = JoybotChatViews.resultCard(chat, title(), null).root;
        card.removeViewAt(card.getChildCount() - 1);                      // his cards' button row: the rows are the buttons here
        card.addView(rows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) card.getLayoutParams()).setMarginEnd(Math.round(8 * chat.getResources().getDisplayMetrics().density));
        messages.addView(card);
        now = new java.lang.ref.WeakReference<>(this);
        look();
        return true;
    }

    /** The same card with its line and its rows made anew (a setting changed, another group unfolded): it stays where it is. */
    private void again(@Nullable String open, boolean unfolded) {
        LinearLayout c = card;
        View rows = c == null ? null : rows(open);
        if (rows == null) return;
        ((android.widget.TextView) c.getChildAt(0)).setText(title());     // a room's line may say what is true now (Portal)
        c.removeViewAt(c.getChildCount() - 1);
        c.addView(rows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (unfolded) look();
    }

    /** The group unfolded now (JoyBrush), or null. */
    @Nullable private String shown;

    @NonNull
    private String title() {
        Rows r = given(room);
        return r == null ? chat.getString(R.string.joybot_room_joybrush) : r.title(chat).toString();
    }

    @Nullable
    private View rows(@Nullable String open) {
        shown = open;
        if (room == IdeaEngine.Room.JOYBRUSH) {
            return JoybotHands.menu(open, g -> again(g, g != null && !g.equals(shown)), close);
        }
        Rows r = given(room);
        return r == null ? null : r.rows(chat, act -> { close.run(); act.run(); });
    }

    /** All of the card in sight, or its top when it is taller than the conversation's window. */
    private void look() {
        scroll.postDelayed(() -> {
            if (card == null || card.getParent() == null) return;
            int gap = Math.round(8 * chat.getResources().getDisplayMetrics().density);
            int top = card.getTop() - gap, bottom = card.getBottom() + messages.getPaddingBottom() - scroll.getHeight() + scroll.getPaddingBottom();   // clear of his head
            int y = scroll.getScrollY();
            if (bottom > y) y = Math.min(bottom, top);
            else if (top < y) y = top;
            scroll.smoothScrollTo(0, Math.max(0, y));
        }, 160L);                                                         // after the chat's own scroll to its foot
    }

    /** {@code act} once the chat over this room is gone and its window is in front again (at once when it already is). */
    public static void whenInFront(@NonNull Activity room, @NonNull Runnable act) { whenInFront(room, act, 0); }

    private static void whenInFront(Activity room, Runnable act, int tries) {
        if (room.isFinishing() || room.isDestroyed()) return;
        View d = room.getWindow().getDecorView();
        if (tries < 80 && !room.hasWindowFocus()) { d.postDelayed(() -> whenInFront(room, act, tries + 1), 50L); return; }
        act.run();
    }
}
