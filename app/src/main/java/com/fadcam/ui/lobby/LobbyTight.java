package com.fadcam.ui.lobby;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;

import com.fadcam.R;

import java.util.ArrayList;
import java.util.List;

/**
 * The upright lobby when it is taller than the screen (the biggest text on a small phone): the bottom row, with Setup in
 * it, was below the edge and nothing scrolled to it. The part between the last project and that row then scrolls, only as
 * tall as there is room for, and the row stands on the bottom edge again. When everything fits nothing is touched.
 * Where there is no room even for that (such a phone on its side) the whole lobby scrolls: its Library was out of reach.
 */
final class LobbyTight {
    private static final int LEAST_DP = 64;

    private LobbyTight() {}

    static void watch(@NonNull View root) {
        LinearLayout lobby = root.findViewById(R.id.lobby_root);
        View floor = root.findViewById(R.id.lobby_floor);
        if (lobby == null || floor == null) return;
        lobby.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> lobby.post(() -> fit(lobby, floor)));
    }

    private static void fit(@NonNull LinearLayout lobby, @NonNull View floor) {
        if (lobby.getHeight() == 0 || floor.getParent() != lobby || lobby.getParent() instanceof ScrollView) return;
        ScrollView middle = lobby.findViewById(R.id.lobby_middle);
        int over = floor.getTop() + tall(floor, lobby.getWidth()) - (lobby.getHeight() - lobby.getPaddingBottom());
        if (middle == null) {
            if (over <= 0) return;
            middle = gather(lobby);
        }
        View inside = middle.getChildAt(0);
        int whole = tall(inside, lobby.getWidth());
        int now = middle.getHeight() > 0 ? middle.getHeight() : whole;
        int least = Math.round(LEAST_DP * lobby.getResources().getDisplayMetrics().density);
        int want = Math.min(whole, Math.max(least, now - over));
        ViewGroup.LayoutParams lp = middle.getLayoutParams();
        if (over > 0 && now - over < Math.min(whole, least)) {
            lp.height = whole;
            page(lobby);
            return;
        }
        if (over <= 0) want = Math.min(whole, now);      // room to spare stays the picture's
        if (Math.abs(lp.height - want) <= 1) return;
        lp.height = want;
        middle.setLayoutParams(lp);
    }

    /** The whole lobby in one scroller, in its own place; with room to spare it fills the screen as before. */
    private static void page(@NonNull LinearLayout lobby) {
        ViewGroup parent = (ViewGroup) lobby.getParent();
        int at = parent.indexOfChild(lobby);
        ViewGroup.LayoutParams place = lobby.getLayoutParams();
        parent.removeView(lobby);
        ScrollView page = new ScrollView(lobby.getContext());
        page.setFillViewport(true);
        page.setVerticalScrollBarEnabled(false);
        page.addView(lobby, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(page, at, place);
    }

    /** The library's door, the recent things, the New row and Joybot's line, in one scroller where the door stood. */
    @NonNull
    private static ScrollView gather(@NonNull LinearLayout lobby) {
        Context c = lobby.getContext();
        ScrollView middle = new ScrollView(c);
        middle.setId(R.id.lobby_middle);
        middle.setVerticalFadingEdgeEnabled(true);
        // The lobby lets its rows draw past their edges (the glows), and the scrolled part then lay over the picture and the row.
        middle.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
        middle.setClipToOutline(true);
        LinearLayout inside = new LinearLayout(c);
        inside.setOrientation(LinearLayout.VERTICAL);
        middle.addView(inside);
        int at = lobby.indexOfChild(lobby.findViewById(R.id.lobby_library_door));
        List<View> move = new ArrayList<>();
        for (int id : new int[]{R.id.lobby_library_door, R.id.lobby_carry_label, R.id.lobby_recents_scroll, R.id.lobby_new_scroll, R.id.lobby_bot_line}) {
            View v = lobby.findViewById(id);
            if (v != null && v.getParent() == lobby) move.add(v);
        }
        int height = 0;
        for (View v : move) {
            height += v.getVisibility() == View.GONE ? 0 : v.getHeight();
            lobby.removeView(v);
            inside.addView(v);
        }
        lobby.addView(middle, at, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, height)));
        return middle;
    }

    private static int tall(@NonNull View v, int width) {
        v.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return v.getMeasuredHeight();
    }
}
