package com.fadcam.ui.faditor.slides;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.model.FaditorProject;

import java.io.File;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What the editor says about cards that use the web (owner, 12-23): asks once, place by place, for a card that came
 * from someone else; offers a copy in the project, once; and says so before a film is made with a picture missing.
 * The person's own cards are never asked about. The rules and answers are {@link SlideWeb}'s.
 */
public final class SlideWebPrompts implements SlideWeb.Asker {

    /** What this needs of the editor. */
    public interface Host {
        @Nullable FaditorProject project();
        @NonNull File folder(@NonNull FaditorProject project);
        /** Draw the cards again that now have what they were missing. */
        void drawCards();
    }

    private final Activity activity;
    private final Host host;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Asked or closed without an answer since the editor opened: not asked again until it opens again. */
    private final Set<String> met = new HashSet<>();
    private final Set<String> waiting = new LinkedHashSet<>();
    private boolean onlyPictures = true;
    private boolean asking;
    /** Said yes while a drawing was still under way: look again when it is done. */
    private boolean lookAgain = true;

    public SlideWebPrompts(@NonNull Activity activity, @NonNull Host host) {
        this.activity = activity;
        this.host = host;
    }

    private boolean gone() { return activity.isFinishing() || activity.isDestroyed(); }

    // ── a card that came from someone else ───────────────────────────────────

    @Override
    public void wants(@NonNull String projectId, @NonNull String place, boolean picture) {
        FaditorProject p = host.project();
        if (gone() || p == null || !host.folder(p).getName().equals(projectId) || !met.add(projectId + " " + place)) return;
        waiting.add(place);
        onlyPictures &= picture;
        handler.removeCallbacks(ask);
        handler.postDelayed(ask, 700);   // a card asks for its things one by one: one question for them all
    }

    /** Said once for each address while the editor is open, with the address: a missing style or script leaves no note to see. */
    @Override
    public void failed(@NonNull String projectId, @NonNull String url) {
        FaditorProject p = host.project();
        if (gone() || p == null || !host.folder(p).getName().equals(projectId) || !met.add(projectId + " " + url)) return;
        JoyToast.warn(activity, activity.getString(R.string.slide_web_no_answer, SlideWeb.plain(url)), Toast.LENGTH_LONG).show();
    }

    private final Runnable ask = this::askNow;

    private void askNow() {
        FaditorProject p = host.project();
        if (gone() || p == null || asking || waiting.isEmpty()) return;
        final Set<String> places = new LinkedHashSet<>(waiting);
        waiting.clear();
        final String id = host.folder(p).getName();
        asking = true;
        String from = TextUtils.join(", ", places);
        StudioDialog.builder(activity).kind(DialogKind.YES_NO)
                .setTitle(R.string.slide_web_ask_title)
                .setMessage(activity.getString(onlyPictures ? R.string.slide_web_ask_picture : R.string.slide_web_ask_things, from))
                .setPositiveButton(R.string.slide_web_allow, (d, w) -> allow(id, places))
                .setNegativeButton(R.string.slide_web_not_now, (d, w) -> SlideWeb.notNow(activity, id, places))
                .setOnDismissListener(d -> {
                    asking = false;
                    onlyPictures = true;
                    if (!waiting.isEmpty()) handler.postDelayed(ask, 300);
                })
                .show();
    }

    private void allow(@NonNull String id, @NonNull Set<String> places) {
        SlideWeb.allow(activity, id, places);
        GeneratedSlideView.reloadAll();
        lookAgain = true;
        drawnAgain();
    }

    /** After the cards are drawn: one that now has what it was missing is drawn again. True when it asked for that. */
    public boolean drawnAgain() {
        FaditorProject p = host.project();
        if (!lookAgain || gone() || p == null || !SlideWeb.drawMissingAgain(activity, host.folder(p), p)) return false;
        lookAgain = false;   // once: a place that doesn't answer is tried again when a film is made
        host.drawCards();
        return true;
    }

    // ── copies ───────────────────────────────────────────────────────────────

    /** Something came from the web that the project has no copy of: offers one, once. */
    public void offerCopy() {
        FaditorProject p = host.project();
        if (gone() || p == null || !SlideWeb.offerCopies(activity, host.folder(p))) return;
        JoyToast.makeText(activity, R.string.slide_web_offer_copy, Toast.LENGTH_LONG)
                .action(activity.getString(R.string.slide_web_save_copy), this::saveCopies).show();
    }

    public boolean hasSomethingToSave() {
        FaditorProject p = host.project();
        return p != null && !SlideWeb.unsaved(activity, host.folder(p)).isEmpty();
    }

    public void saveCopies() {
        FaditorProject p = host.project();
        if (p == null) return;
        final File folder = host.folder(p);
        new Thread(() -> {
            final boolean ok = SlideWeb.saveCopies(activity, folder);
            handler.post(() -> {
                if (gone()) return;
                if (ok) JoyToast.done(activity, R.string.slide_web_saved, Toast.LENGTH_SHORT).show();
                else JoyToast.error(activity, R.string.slide_web_not_saved, Toast.LENGTH_LONG).show();
            });
        }, "slide-web-copies").start();
    }

    public boolean hasCopies() {
        FaditorProject p = host.project();
        return p != null && SlideWeb.hasCopies(host.folder(p));
    }

    /** The person wants the websites as they are now: every copy is brought again, and the cards drawn again. */
    public void refreshCopies() {
        FaditorProject p = host.project();
        if (p == null) return;
        final File folder = host.folder(p);
        new Thread(() -> {
            final List<String> failed = SlideWeb.refreshCopies(activity, folder);
            handler.post(() -> {
                FaditorProject now = host.project();
                if (gone() || now == null || !host.folder(now).equals(folder)) return;
                SlideWeb.drawWebCardsAgain(now);
                host.drawCards();
                if (failed.isEmpty()) JoyToast.done(activity, R.string.slide_web_refreshed, Toast.LENGTH_SHORT).show();
                else JoyToast.warn(activity, activity.getString(R.string.slide_web_not_refreshed, list(failed)), Toast.LENGTH_LONG).show();
            });
        }, "slide-web-refresh").start();
    }

    /** Up to four addresses, one a line. */
    @NonNull
    private String list(@NonNull Collection<String> urls) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (String u : urls) {
            if (n++ == 4) break;
            b.append(b.length() == 0 ? "" : "\n").append(SlideWeb.plain(u));
        }
        if (urls.size() > 4) b.append("\n").append(activity.getString(R.string.slide_web_and_more, urls.size() - 4));
        return b.toString();
    }

    // ── before a film ────────────────────────────────────────────────────────

    /**
     * The cards are drawn and the film is about to be made. When a picture is missing, says so and waits: true, and
     * exactly one of {@code again} (allowed now, or try once more), {@code goOn} or {@code stop} runs later.
     */
    public boolean missingBeforeFilm(@NonNull Runnable again, @NonNull Runnable goOn, @NonNull Runnable stop) {
        FaditorProject p = host.project();
        if (gone() || p == null) return false;
        final File folder = host.folder(p);
        final Set<String> from = SlideWeb.missingFrom(folder, p);
        if (from.isEmpty()) return false;
        final Set<String> notAllowed = new LinkedHashSet<>();
        for (String url : from) if (!SlideWeb.allowed(activity, folder.getName(), SlideWeb.place(url))) notAllowed.add(SlideWeb.place(url));
        final boolean ask = !notAllowed.isEmpty();
        missing(activity.getString(ask ? R.string.slide_web_missing_not_allowed : R.string.slide_web_missing_no_answer,
                        ask ? TextUtils.join(", ", notAllowed) : list(from)),
                ask ? R.string.slide_web_allow : R.string.slide_web_try_again, () -> {
                    if (ask) {
                        SlideWeb.allow(activity, folder.getName(), notAllowed);
                        GeneratedSlideView.reloadAll();
                    }
                    again.run();
                }, R.string.slide_web_export_anyway, goOn, stop);
        return true;
    }

    /**
     * Cards that could not be drawn for the film, all in one question. True when it asks, and exactly one of {@code again},
     * {@code goOn} (the film without them) or {@code stop} runs later; {@code stop} brings the person back to the card.
     */
    public boolean notDrawn(@NonNull FilmCards left, boolean soundOnly, @NonNull Runnable again, @NonNull Runnable goOn, @NonNull Runnable stop) {
        FilmCards.Ask ask = left.ask(soundOnly);
        if (gone() || ask == FilmCards.Ask.NOTHING) return false;
        boolean without = ask == FilmCards.Ask.TRY_AGAIN_OR_WITHOUT;
        StringBuilder b = new StringBuilder();
        for (FilmCards.Card c : left.all) {
            String at = com.fadcam.ui.faditor.ai.joybot.JoybotFiles.clock(c.atMs);
            b.append(b.length() == 0 ? "" : "\n").append(c.name == null ? activity.getString(R.string.slide_film_card, at)
                    : activity.getString(R.string.slide_film_card_named, c.name, at));
        }
        missing(activity.getString(without ? R.string.slide_film_without : R.string.slide_film_not_without, b),
                R.string.slide_web_try_again, again, without ? R.string.slide_web_export_anyway : R.string.studio_ui_cancel,
                without ? goOn : stop, stop);
        return true;
    }

    /** "Something is missing", with two ways on. Exactly one of the three runs: closing it is {@code closed}. */
    private void missing(@NonNull String message, int yes, @NonNull Runnable onYes, int no, @NonNull Runnable onNo, @NonNull Runnable closed) {
        final boolean[] chose = new boolean[1];
        StudioDialog.builder(activity).kind(DialogKind.WARN_MISSING)
                .setTitle(R.string.slide_web_missing_title)
                .setMessage(message)
                .setPositiveButton(yes, (d, w) -> {
                    chose[0] = true;
                    onYes.run();
                })
                .setNegativeButton(no, (d, w) -> {
                    chose[0] = true;
                    onNo.run();
                })
                .setOnDismissListener(d -> handler.post(() -> { if (!chose[0]) closed.run(); }))
                .show();
    }
}
