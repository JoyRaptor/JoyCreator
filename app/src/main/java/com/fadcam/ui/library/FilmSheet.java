package com.fadcam.ui.library;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.ImageViewerActivity;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.player.PlayerChoice;
import com.fadcam.ui.size.SizeClass;
import com.fadcam.ui.trash.TrashSelection;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which film? Studio's three questions in one sheet: what a new project starts with, which film goes on top of a project,
 * and where a film went that a project misses. The person's own films lie there as in the Library, newest first; a tap
 * takes one, holding it plays it first. A missing film's namesakes come before all others.
 *
 * <p>The same sheet asks which sound ({@link #aSound}): the person's own sounds, the song that comes with the app, and the
 * phone's files as one choice. And it is the media browser of a project with no folder of its own ({@link #anything}): all
 * the person's films, pictures and sounds, the phone's films and a folder to keep as two choices. And it asks which picture
 * ({@link #aPicture}).</p>
 */
public final class FilmSheet extends BottomSheetDialogFragment {
    private static final String TAG = "FilmSheet";
    private static final int CARD_MIN_DP = 150;

    /** What the person chose. The two that start a project are only offered by {@link #forNewProject()}. */
    public interface Chosen {
        void film(@NonNull Uri film);
        void fromThePhone();
        default void sound() { }
        default void template() { }
        /** The song that comes with the app; only {@link #aSound} offers it. */
        default void builtInSong() { }
        /** A folder of the phone, to browse from now on; only {@link #anything} offers it. */
        default void folder() { }
        /** What was taken, where the sheet offers more than one kind of thing. */
        default void thing(@NonNull Uri thing, @NonNull FileKind kind, @NonNull String fileName) { film(thing); }
    }

    @Nullable private Chosen chosen;
    @Nullable private String missing, title;
    /** What the sheet asks for. */
    private enum Of { FILMS, SOUNDS, PICTURES, ANYTHING }

    private Of of = Of.FILMS;
    private boolean wanted;

    @Nullable private LibraryAdapter namesakes, all;
    @Nullable private One namesakesTitle, note;

    @NonNull public static FilmSheet forNewProject() { return new FilmSheet(); }

    /** @param title what the film is for */
    @NonNull
    public static FilmSheet toAdd(@NonNull String title) {
        FilmSheet s = new FilmSheet();
        s.title = title;
        return s;
    }

    /** Which sound? {@link Chosen#film} is told the sound's link. @param title what the sound is for */
    @NonNull
    public static FilmSheet aSound(@NonNull String title) {
        FilmSheet s = toAdd(title);
        s.of = Of.SOUNDS;
        return s;
    }

    /** Which picture? {@link Chosen#film} is told the picture's link. @param title what the picture is for */
    @NonNull
    public static FilmSheet aPicture(@NonNull String title) {
        FilmSheet s = toAdd(title);
        s.of = Of.PICTURES;
        return s;
    }

    /** Anything of the person's own: {@link Chosen#thing} is told what it is. @param title what the sheet is for */
    @NonNull
    public static FilmSheet anything(@NonNull String title) {
        FilmSheet s = toAdd(title);
        s.of = Of.ANYTHING;
        return s;
    }

    /** @param name the missing film's file name */
    @NonNull
    public static FilmSheet toFind(@NonNull String name) {
        FilmSheet s = new FilmSheet();
        s.missing = name;
        return s;
    }

    @NonNull
    public FilmSheet tell(@NonNull Chosen c) {
        chosen = c;
        return this;
    }

    @Override public int getTheme() { return R.style.CustomBottomSheetDialogTheme; }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle saved) {
        Dialog d = super.onCreateDialog(saved);
        // Android made its screen again (the Fold unfolded, another font size) and with it this sheet, which nobody
        // listens to any more: a sheet whose buttons do nothing goes away (E6, 11-15).
        if (saved != null && chosen == null) new Handler(Looper.getMainLooper()).post(() -> {
            if (isAdded()) dismissAllowingStateLoss();
        });
        SheetKit.install(d, null);
        BottomSheetBehavior<?> b = ((BottomSheetDialog) d).getBehavior();
        b.setSkipCollapsed(true);
        b.setState(BottomSheetBehavior.STATE_EXPANDED);
        return d;
    }

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater i, @Nullable ViewGroup parent, @Nullable Bundle saved) {
        Context c = requireContext();
        LinearLayout sheet = new LinearLayout(c);
        sheet.setOrientation(LinearLayout.VERTICAL);
        SheetKit.Header head = SheetKit.header(c, missing != null ? getString(R.string.faditor_relink_sheet_title)
                : title != null ? title : getString(R.string.faditor_start_project), null);
        head.addTrailing(SheetKit.closeButton(c, this::dismiss));
        sheet.addView(head.view);

        LibraryAdapter.Listener touch = new LibraryAdapter.Listener() {
            @Override public void onOpen(@NonNull LibraryItem it) {
                choose(() -> chosen.thing(Uri.parse(it.uri), it.fileKind == null ? FileKind.VIDEO : it.fileKind, it.fileName == null ? it.name : it.fileName));
            }
            @Override public void onMenu(@NonNull LibraryItem it) { hear(it); }
        };
        all = new LibraryAdapter(new TrashSelection(), touch);
        namesakes = new LibraryAdapter(new TrashSelection(), touch);
        namesakesTitle = new One(SheetKit.sectionLabel(c, getString(R.string.film_sheet_same_name), 0), missing != null ? Studio.ARMED : 0);
        namesakesTitle.show(false);
        TextView looking = SheetKit.subtitle(c, words(R.string.film_sheet_looking, R.string.sound_sheet_looking, R.string.picture_sheet_looking, R.string.media_sheet_looking));
        note = new One(looking, 0);

        RecyclerView list = new RecyclerView(c);
        int side = SheetKit.dp(c, 8);
        list.setPadding(side, 0, side, SheetKit.dp(c, 16));
        list.setClipToPadding(false);
        ConcatAdapter parts = new ConcatAdapter(new One(doors(c), 0), namesakesTitle, namesakes, note, all);
        GridLayoutManager grid = new GridLayoutManager(c, 2);
        grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int at) {
                for (RecyclerView.Adapter<?> part : parts.getAdapters()) {
                    int n = part.getItemCount();
                    if (at < n) return part instanceof LibraryAdapter && part.getItemViewType(at) == LibraryAdapter.TYPE_CARD ? 1 : grid.getSpanCount();
                    at -= n;
                }
                return grid.getSpanCount();
            }
        });
        list.setLayoutManager(grid);
        list.setAdapter(parts);
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int dp = Math.round((r - l - 2 * side) / getResources().getDisplayMetrics().density);
            int n = SizeClass.columns(dp, CARD_MIN_DP, 2);
            if (dp > 0 && n != grid.getSpanCount()) v.post(() -> grid.setSpanCount(n));
        });
        // as tall as the screen allows from the start: the sheet does not jump when the films come in
        sheet.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                getResources().getDisplayMetrics().heightPixels * 4 / 5));
        wanted = true;
        read(c.getApplicationContext());
        return SheetKit.fitNavBar(sheet);
    }

    @Override public void onDestroyView() {
        wanted = false;
        super.onDestroyView();
    }

    /** Held: played first. A sound always plays in Joy Creator's own player, as from the Library. */
    private void hear(@NonNull LibraryItem it) {
        if (it.isAudio()) com.fadcam.ui.player.PlayerActivity.open(requireActivity(), it, Uri.parse(it.uri));
        else if (it.isImage()) startActivity(new Intent(requireContext(), ImageViewerActivity.class).setData(Uri.parse(it.uri)));
        else startActivity(PlayerChoice.film(requireContext(), Uri.parse(it.uri)));
    }

    /** The words for what the sheet asks for. */
    @NonNull
    private String words(int films, int sounds, int pictures, int anything) {
        return getString(of == Of.SOUNDS ? sounds : of == Of.PICTURES ? pictures : of == Of.ANYTHING ? anything : films);
    }

    private void choose(@NonNull Runnable then) {
        dismiss();
        if (chosen != null) then.run();
    }

    /** What is not a film of the person's own. */
    @NonNull
    private View doors(@NonNull Context c) {
        LinearLayout in = new LinearLayout(c);
        in.setOrientation(LinearLayout.VERTICAL);
        boolean start = missing == null && title == null;
        TextView top = SheetKit.subtitle(c, missing != null ? getString(R.string.faditor_relink_sheet_sub, missing)
                : start ? getString(R.string.studio_start_from) : words(R.string.faditor_source_chooser_desc, R.string.sound_sheet_sub, R.string.picture_sheet_sub, R.string.media_sheet_sub));
        if (missing != null) top.setTextColor(Studio.CAREFUL);
        in.addView(top);
        in.addView(door(c, "folder_open", Studio.VIDEO, R.string.faditor_browse_device,
                start ? R.string.studio_start_browse : of == Of.SOUNDS ? R.string.sound_sheet_phone_sub
                : of == Of.PICTURES ? R.string.picture_sheet_phone_sub : R.string.faditor_browse_device_desc, () -> chosen.fromThePhone()));
        if (of == Of.ANYTHING) in.addView(door(c, "push_pin", Studio.VIDEO, R.string.faditor_asset_browser_pin_dir, R.string.media_sheet_folder_sub, () -> chosen.folder()));
        if (of == Of.SOUNDS) in.addView(door(c, "music_note", Studio.AUDIO, R.string.room_send_demo_song, R.string.sound_sheet_song_sub, () -> chosen.builtInSong()));
        if (start) {
            in.addView(door(c, "graphic_eq", Studio.AUDIO, R.string.sound_door, R.string.sound_door_sub, () -> chosen.sound()));
            in.addView(door(c, "dashboard", Studio.ARMED, R.string.template_source_row_title, R.string.template_source_row_sub,
                    () -> chosen.template()));
        }
        in.addView(SheetKit.divider(c));
        in.addView(SheetKit.sectionLabel(c, words(R.string.faditor_your_recordings, R.string.sound_sheet_yours, R.string.picture_sheet_yours, R.string.media_sheet_yours), 0));
        in.addView(SheetKit.subtitle(c, words(R.string.film_sheet_how, R.string.sound_sheet_how, R.string.picture_sheet_how, R.string.media_sheet_how)));
        return in;
    }

    @NonNull
    private View door(Context c, String glyph, int colour, int name, int what, Runnable go) {
        LinearLayout row = SheetKit.detailRow(c, glyph, colour, getString(name), getString(what), SheetKit.chevron(c), true);
        SheetKit.label(row, getString(name));
        row.setOnClickListener(v -> choose(go));
        return row;
    }

    // ---- the films

    /** What the Library saw last at once, then what is there now, then the lengths not known yet. */
    private void read(@NonNull Context app) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            List<LibraryItem> last = mine(app, LibraryShelf.get().firstPass(new ArrayList<>(), System.currentTimeMillis()));
            if (!last.isEmpty()) main.post(() -> show(last, false));
            JoyFolderHome.io().execute(() -> {
                List<LibraryItem> found = new ArrayList<>();
                boolean folder = false;
                try {
                    FolderReader.Result r = FolderReader.read(app, Collections.emptySet());
                    found.addAll(r.items);
                    folder = r.state == FolderReader.State.READ;
                } catch (RuntimeException e) {
                    FLog.w(TAG, "the folder's films could not be read", e);
                }
                boolean readIt = folder;
                new Thread(() -> {
                    found.addAll(CaptureReader.read(app, readIt));
                    List<LibraryItem> now = mine(app, found);
                    main.post(() -> show(now, true));
                    if (VideoLengths.read(app, now, () -> wanted)) {
                        List<LibraryItem> measured = VideoLengths.apply(app, now);
                        main.post(() -> show(measured, true));
                    }
                }, "film-sheet").start();
            });
        }, "film-sheet").start();
    }

    private boolean asked(LibraryItem it) {
        if (of == Of.SOUNDS) return it.isAudio();
        if (of == Of.PICTURES) return picture(it);
        return it.isVideo() || of == Of.ANYTHING && (it.isAudio() || picture(it));
    }

    /** A picture of the person's: not a brush's paper, and not the copy a project keeps of one. */
    private static boolean picture(LibraryItem it) {
        return it.isImage() && it.kind != LibraryKind.SUPPLIES && it.kind != LibraryKind.PROJECT_MEDIA;
    }

    @NonNull
    private List<LibraryItem> mine(Context app, List<LibraryItem> of) {
        List<LibraryItem> out = new ArrayList<>();
        for (LibraryItem it : of) {
            if (asked(it) && it.uri != null && it.trouble == null && it.projectId == null) out.add(it);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.modified, a.modified));
        return VideoLengths.apply(app, out);
    }

    private void show(@NonNull List<LibraryItem> films, boolean complete) {
        if (!wanted || !isAdded() || all == null || namesakes == null || namesakesTitle == null || note == null) return;
        List<LibraryItem> same = new ArrayList<>();
        if (missing != null) for (LibraryItem it : films) if (sameName(missing, it.fileName == null ? it.name : it.fileName)) same.add(it);
        namesakes.submit(LibrarySections.rows(same, false, 0), false);
        namesakesTitle.show(!same.isEmpty());
        all.submit(LibrarySections.rows(films, true, LibraryFormat.startOfToday()), false);
        note.show(films.isEmpty());
        if (complete) ((TextView) note.view).setText(words(R.string.faditor_no_recordings, R.string.sound_sheet_none, R.string.picture_sheet_none, R.string.media_sheet_none));
    }

    /** The same film as far as a name can say: without its ending, its case, and the "(2)" or "copy" a copy gets. */
    static boolean sameName(@NonNull String a, @NonNull String b) {
        return bare(a).equals(bare(b));
    }

    private static String bare(String name) {
        return LibraryFilter.fold(FileKind.baseOf(name).replaceAll("(?i)( ?\\(\\d+\\)|[-_ ]copy)$", "").trim());
    }

    /** One view that lies across the whole list, there or not. */
    private static final class One extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        final View view;
        private boolean there = true;

        One(@NonNull View view, int colour) {
            this.view = view;
            if (colour != 0 && view instanceof ViewGroup) {
                View last = ((ViewGroup) view).getChildAt(((ViewGroup) view).getChildCount() - 1);
                if (last instanceof TextView) ((TextView) last).setTextColor(colour);
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void show(boolean on) {
            if (on == there) return;
            there = on;
            if (on) notifyItemInserted(0);
            else notifyItemRemoved(0);
        }

        @Override public int getItemCount() { return there ? 1 : 0; }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
            RecyclerView.ViewHolder h = new RecyclerView.ViewHolder(view) { };
            h.setIsRecyclable(false);
            return h;
        }

        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int at) { }
    }
}
