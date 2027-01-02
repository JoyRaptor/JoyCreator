package com.fadcam.ui.faditor.ai;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.lobby.JoybotArrival;
import com.fadcam.ui.lobby.arrival.ChatArrival;
import com.fadcam.ui.lobby.arrival.ChatPlace;
import com.fadcam.ui.lobby.arrival.JoybotOpen;

/**
 * Joybot's chat inside a room on a wide window (TAB-1 K7b, every room but Studio, which holds it its own way): the
 * same chat as its own screen ({@link ChatPane}), laid over the room's window as a view. The room stays resumed and in
 * front, so its own edits beside the panel keep working, and his changes land in it live.
 *
 * <p>Where the chat goes is the K7 rule ({@link ChatPlace}): a phone held upright and the floating card keep the chat's
 * own screen, as before. A panel beside makes room: the room's work area gets padding on that side, so its tools reflow
 * into the rest and none sit under the panel ({@link ChatPlace#roomInsets}); a panel below overlaps.
 *
 * <p>The room calls {@link #open} from Joybot's button and forwards its lifecycle: {@link #onResume}, {@link #onPause},
 * {@link #onDestroy}, {@link #onConfigurationChanged}, {@link #onTouch}, {@link #onActivityResult},
 * {@link #onRequestPermissionsResult}, and {@link #back} first thing in its Back handling.
 */
public final class RoomChat {

    /** What the chat asks of the room it stands in. */
    public interface Room {
        /**
         * The room's work area: measured for the panel beside it, and padded clear of it unless {@link #makeRoom} does
         * it the room's own way. Null: the panel overlaps.
         */
        @Nullable View workArea();

        /**
         * Keep the room's tools clear of the panel by {left, top, right, bottom} px (all zero: back as they were) the
         * room's own way, e.g. moving its controls while its picture stays whole under the see-through panel. False
         * (the default) pads {@link #workArea}.
         */
        default boolean makeRoom(@NonNull int[] insets) { return false; }

        /**
         * The room stacks its own bottom panel above a chat panel along the bottom (TAB-a): {@link #makeRoom} then
         * gets the chat's height as the bottom inset. False (the default): a panel below overlaps, as before.
         */
        default boolean stacksAboveBottomChat() { return false; }

        /** Joybot finished a step: pick up what he changed or left for the room, now (the room never paused). */
        default void afterStep() { }

        /** What is selected now, or null. */
        @Nullable default String selectedId() { return null; }

        /** True when the room has this project open (so going "to" it is staying here). */
        default boolean hasProject(@Nullable String projectId) { return false; }

        /** The chat has gone (closed, or the room is going). */
        default void chatClosed() { }

        /** The chat begins to go: Joybot is flying home, and the room may take its place back with him. */
        default void chatLeaves() { }
    }

    /** An activity whose screens (fragments) share one chat inside it: the app's main screen (lobby, Library). */
    public interface Holder {
        @NonNull RoomChat roomChat();
    }

    /** A screen inside a {@link Holder} that wants to know when Joybot changed something (to read its lists again). */
    public interface StepListener {
        void afterJoybot();
    }

    /**
     * Joybot's button on a screen inside an activity: the chat inside it when the activity holds one ({@link Holder}),
     * else the chat's own screen, as before.
     */
    public static void open(@NonNull Activity a, @Nullable View from, @NonNull Intent intent) {
        if (a instanceof Holder) ((Holder) a).roomChat().open(from, intent, 0f);
        else JoybotOpen.start(a, from, intent);
    }

    /** Never squeeze the room's tools under this beside a panel, dp; narrower, the panel overlaps. */
    private static final int MIN_WORK_DP = ChatPlace.PANEL_DP;

    private static final String TAG = "RoomChat";
    private final Activity a;
    private final Room room;
    @Nullable private ChatPane pane;
    private ChatPlace.Kind kind = ChatPlace.Kind.SCREEN;
    /** The room's picture's shape the chat was opened with (width / height, 0 for none). */
    private float aspect;
    @Nullable private View padded;
    @Nullable private int[] padBefore;
    /** The room moved its own tools ({@link Room#makeRoom}). */
    private boolean roomMoved;
    private int softBefore = -1;
    @Nullable private Object backCallback;
    private final View.OnLayoutChangeListener relayout = (v, l, t, r, b, ol, ot, or, ob) -> {
        if (r - l != or - ol || b - t != ob - ot) v.post(this::makeRoom);
    };

    public RoomChat(@NonNull Activity a, @NonNull Room room) {
        this.a = a;
        this.room = room;
    }

    /** True while the chat stands inside the room. */
    public boolean isOpen() { return pane != null; }

    /**
     * Joybot's button: opens the chat from {@code from} with {@code intent}'s extras, inside the room when the window
     * has a panel's place, else on its own screen as before. Pressed again with the chat inside the room, it closes it.
     *
     * @param pictureAspect the room's picture's width / height, 0 without one (an upright tablet: the panel goes below
     *                      a wide picture, beside a tall one)
     */
    public void open(@Nullable View from, @NonNull Intent intent, float pictureAspect) {
        if (pane != null) {
            android.util.Log.i(TAG, "open: the chat is up inside the room; closing it");
            pane.finish();
            return;
        }
        if (!intent.hasExtra(ChatArrival.EXTRA_PICTURE_ASPECT)) intent.putExtra(ChatArrival.EXTRA_PICTURE_ASPECT, pictureAspect);
        aspect = pictureAspect;
        kind = JoybotArrival.place(a, pictureAspect);
        View decor = a.getWindow() != null ? a.getWindow().getDecorView() : null;
        if (!ChatPlace.holdInRoom(kind) || !(decor instanceof ViewGroup) || decor.getWidth() < 2) {
            android.util.Log.i(TAG, "open: " + kind + " -> own screen");
            kind = ChatPlace.Kind.SCREEN;
            JoybotOpen.start(a, from, intent);
            return;
        }
        if (!JoybotOpen.claim()) {                                         // one chat at a time
            android.util.Log.i(TAG, "open: refused, a chat is already open or this is a second tap");
            return;
        }
        android.util.Log.i(TAG, "open: " + kind + " inside the room");
        if (from != null && from.isAttachedToWindow() && from.getWidth() > 0) {
            int[] at = new int[2];
            from.getLocationOnScreen(at);
            intent.setSourceBounds(new Rect(at[0], at[1], at[0] + from.getWidth(), at[1] + from.getHeight()));
        }
        // On the window's own top view, as Studio does: the whole window, above everything in the room.
        ViewGroup top = (ViewGroup) decor;
        View root = a.getLayoutInflater().inflate(R.layout.activity_chat_assistant, top, false);
        top.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // The room never resizes or pans for the chat's keyboard: KeyboardLift lifts the panel instead.
        if (a.getWindow() != null) {
            softBefore = a.getWindow().getAttributes().softInputMode;
            a.getWindow().setSoftInputMode((softBefore & ~WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        }
        pane = new ChatPane(a, root, intent, new ChatPane.Host() {
            @Override public void close() { drop(); }
            @Override public void leaves() { if (!a.isFinishing() && !a.isDestroyed()) room.chatLeaves(); }
            @Override public boolean inRoom() { return true; }
            @Override public void afterStep() { if (!a.isFinishing() && !a.isDestroyed()) room.afterStep(); }
            @Nullable @Override public String selectedId() { return room.selectedId(); }
            @Override public boolean hasProject(@Nullable String id) { return room.hasProject(id); }
        });
        pane.create(null);
        pane.onResume();
        watchBack();
        View work = room.workArea();
        if (work != null) {
            work.addOnLayoutChangeListener(relayout);
            work.post(this::makeRoom);
        }
    }

    /**
     * Back: closes the chat inside the room first. True when it did (the room does nothing more). While he flies home the
     * chat is as good as gone: the next Back is the room's (it was lost for about 2 s; Portal's live screen, 1-2).
     */
    public boolean back() {
        if (pane == null || pane.leaving()) return false;
        pane.finish();
        return true;
    }

    public void onResume() {
        if (pane == null) return;
        pane.onResume();
        // A room that adds its own Back handling as it resumes (the main screen does) must not get above the chat's.
        unwatchBack();
        if (!pane.leaving()) watchBack();
    }

    public void onPause() { if (pane != null) pane.onPause(); }

    /** The room is going: the chat goes with it, at once. */
    public void onDestroy() { drop(); }

    public void onConfigurationChanged(@NonNull android.content.res.Configuration c) {
        if (pane == null) return;
        pane.onConfigurationChanged(c);
        // Turned: where a panel would stand now (a phone turned upright holds the chat full screen; nothing to make room for).
        kind = JoybotArrival.place(a, aspect);
        View work = room.workArea();
        if (work != null) work.postDelayed(this::makeRoom, 400L);   // once the turned window is laid out
    }

    /** Any tap ends Joybot's hands-free listening (the person is back at the screen). */
    public void onTouch(@NonNull MotionEvent ev) { if (pane != null) pane.onTouch(ev); }

    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (pane != null && ChatPane.owns(requestCode)) pane.onActivityResult(requestCode, resultCode, data);
    }

    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        if (pane != null && ChatPane.owns(requestCode)) pane.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    // ── inside ───────────────────────────────────────────────────────────────

    /** The chat has closed (or the room is going): its view away, the room's padding and keyboard rule back. */
    private void drop() {
        ChatPane p = pane;
        if (p == null) return;
        android.util.Log.i(TAG, "drop: the chat inside the room closes", new Throwable("who closed it"));
        pane = null;
        p.onPause();
        p.onDestroy();
        AIChatState.chatActive = false;
        if (p.root().getParent() instanceof ViewGroup) ((ViewGroup) p.root().getParent()).removeView(p.root());
        unwatchBack();
        View work = room.workArea();
        if (work != null) work.removeOnLayoutChangeListener(relayout);
        giveRoomBack();
        if (softBefore >= 0 && a.getWindow() != null) a.getWindow().setSoftInputMode(softBefore);
        softBefore = -1;
        kind = ChatPlace.Kind.SCREEN;
        if (a.isFinishing() || a.isDestroyed()) return;
        room.afterStep();
        room.chatClosed();
    }

    /** Pad the room's work area clear of the panel beside it, where the window keeps enough for its tools. */
    private void makeRoom() {
        View work = room.workArea();
        View decor = a.getWindow() != null ? a.getWindow().getDecorView() : null;
        if (pane == null || work == null || decor == null || work.getWidth() == 0) return;
        float d = a.getResources().getDisplayMetrics().density;
        int[] r = ChatPlace.rect(kind, decor.getWidth(), decor.getHeight(), Math.round(ChatPlace.PANEL_DP * d));
        androidx.core.view.WindowInsetsCompat wi = androidx.core.view.ViewCompat.getRootWindowInsets(decor);
        if (r != null && wi != null) {
            androidx.core.graphics.Insets nav = wi.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.navigationBars());
            r = ChatPlace.inside(r, decor.getWidth(), decor.getHeight(), nav.left, nav.top, nav.right, nav.bottom);
        }
        int[] at = new int[2];
        work.getLocationInWindow(at);
        int[] inRoom = r == null ? null : new int[]{r[0] - at[0], r[1] - at[1], r[2] - at[0], r[3] - at[1]};
        int[] in = ChatPlace.roomInsets(kind, inRoom, work.getWidth(), work.getHeight(), Math.round(MIN_WORK_DP * d));
        if (kind == ChatPlace.Kind.BOTTOM && inRoom != null && room.stacksAboveBottomChat()) {
            in = new int[]{0, 0, 0, Math.max(0, work.getHeight() - inRoom[1])};
        }
        if (room.makeRoom(in)) {
            roomMoved = true;
            return;
        }
        if (padBefore == null || padded != work) {
            giveRoomBack();
            padded = work;
            padBefore = new int[]{work.getPaddingLeft(), work.getPaddingTop(), work.getPaddingRight(), work.getPaddingBottom()};
        }
        int l = padBefore[0] + in[0], t = padBefore[1] + in[1], rt = padBefore[2] + in[2], b = padBefore[3] + in[3];
        if (work.getPaddingLeft() != l || work.getPaddingTop() != t || work.getPaddingRight() != rt || work.getPaddingBottom() != b) {
            work.setPadding(l, t, rt, b);
        }
    }

    private void giveRoomBack() {
        if (roomMoved) {
            roomMoved = false;
            room.makeRoom(new int[]{0, 0, 0, 0});
        }
        View v = padded;
        int[] p = padBefore;
        padded = null;
        padBefore = null;
        if (v != null && p != null) v.setPadding(p[0], p[1], p[2], p[3]);
    }

    /** Rooms whose Back goes through the dispatcher (an AndroidX activity): the chat closes first there too. */
    private void watchBack() {
        if (!(a instanceof androidx.activity.ComponentActivity)) return;
        androidx.activity.OnBackPressedCallback cb = new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (back()) return;
                unwatchBack();                                             // he is leaving: to whoever is next in the room
                ((androidx.activity.ComponentActivity) a).getOnBackPressedDispatcher().onBackPressed();
            }
        };
        ((androidx.activity.ComponentActivity) a).getOnBackPressedDispatcher().addCallback(cb);
        backCallback = cb;
    }

    private void unwatchBack() {
        if (backCallback instanceof androidx.activity.OnBackPressedCallback) {
            ((androidx.activity.OnBackPressedCallback) backCallback).remove();
        }
        backCallback = null;
    }
}
