package com.fadcam.ui.livepage;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;

/** "Start a new file": how big a file gets before the take goes on in the next. The camera and the screen share it. */
public final class NewFileChoice {

    private static final int[] USUAL = {0, 500, 1024, 2048, 4096};
    private static final String ASK = "livepage_new_file";

    private final Fragment page;
    private final Runnable changed;

    public NewFileChoice(@NonNull Fragment page, @NonNull Runnable changed) {
        this.page = page;
        this.changed = changed;
    }

    /** Call once the page has its view: a typed size comes back here. */
    public void listen() {
        page.getParentFragmentManager().setFragmentResultListener(ASK, page.getViewLifecycleOwner(),
                (k, b) -> set(b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER)));
    }

    @NonNull
    public Choice row() {
        return new Choice("content_cut", page.getString(R.string.camera_page_split), () -> prefs().isVideoSplittingEnabled()
                ? page.getString(R.string.camera_page_every, amount(prefs().getVideoSplitSizeMb()))
                : page.getString(R.string.camera_page_never), this::fill).id(R.id.camera_page_split);
    }

    private SharedPreferencesManager prefs() {
        return SharedPreferencesManager.getInstance(page.requireContext());
    }

    private void fill(Body b) {
        SharedPreferencesManager p = prefs();
        b.numbers(USUAL, p.isVideoSplittingEnabled() ? p.getVideoSplitSizeMb() : 0,
                mb -> mb == 0 ? page.getString(R.string.camera_page_never) : amount(mb), this::set,
                () -> NumberInputBottomSheetFragment.newInstance(page.getString(R.string.camera_page_split_title), 10, 102400,
                        p.getVideoSplitSizeMb(), "10 - 102400 MB", 0, 0, null, null, ASK).show(page.getParentFragmentManager(), ASK));
        b.say(page.getString(R.string.camera_page_split_hint));
    }

    private void set(int mb) {
        if (mb > 0) prefs().setVideoSplitSizeMb(mb);
        prefs().setVideoSplittingEnabled(mb > 0);
        changed.run();
    }

    private static String amount(int mb) {
        return mb % 1024 == 0 ? mb / 1024 + " GB" : mb + " MB";
    }
}
