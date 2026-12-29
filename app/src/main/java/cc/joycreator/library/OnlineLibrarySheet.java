package cc.joycreator.library;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import cc.joycreator.web.SafeFetches;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.io.File;

/**
 * "My online library" over a card: the address once, then its styles, pictures and fonts by name. The website is asked
 * only when this opens and when something is picked. The address is typed here and never shown again, only its website.
 */
public final class OnlineLibrarySheet extends BottomSheetDialogFragment {

    public interface Callback {
        /** The card with what was picked in it; its file is already in the project. */
        void onPicked(@NonNull String html);
    }

    @Nullable private Callback callback;
    private File slides;
    private String card = "";

    private final Handler main = new Handler(Looper.getMainLooper());
    private LibraryFetch web;
    /** What the sheet is waiting for; an answer to an older question is dropped. */
    private int asked;
    @Nullable private LibraryAddress address;
    @Nullable private LibraryList list;
    @NonNull private LibraryItem.Kind shown = LibraryItem.Kind.STYLE;
    private LinearLayout body;

    /** @param slides the folder the project's cards are in */
    @NonNull
    public static OnlineLibrarySheet over(@NonNull String card, @NonNull File slides, @NonNull Callback callback) {
        OnlineLibrarySheet s = new OnlineLibrarySheet();
        s.card = card;
        s.slides = slides;
        s.callback = callback;
        return s;
    }

    @Override
    public int getTheme() { return R.style.CustomBottomSheetDialogTheme; }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle saved) {
        Dialog d = super.onCreateDialog(saved);
        // Android rebuilt the editor and this sheet with it, but not who it answers to: it closes, the person opens it again.
        if (callback == null) main.post(() -> { if (isAdded()) dismissAllowingStateLoss(); });
        SheetKit.install(d, sheet -> {
            BottomSheetBehavior<View> b = BottomSheetBehavior.from(sheet);
            b.setState(BottomSheetBehavior.STATE_EXPANDED);
            b.setSkipCollapsed(true);
        });
        return d;
    }

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle saved) {
        Context c = requireContext();
        web = new LibraryWeb(SafeFetches.forPhone(c));
        LinearLayout all = column(c);
        all.addView(SheetKit.header(c, getString(R.string.online_library), null).view);
        body = column(c);
        body.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        all.addView(body);
        NestedScrollView scroll = new NestedScrollView(c);
        scroll.setFillViewport(true);
        scroll.addView(all);
        if (callback != null) {
            address = LibraryMemory.address(c);
            if (address == null) showAddress(0);
            else open();
        }
        return SheetKit.fitNavBar(scroll);
    }

    @Override
    public void onDestroyView() {
        asked++;
        web.stop();
        super.onDestroyView();
    }

    // ── the address ──────────────────────────────────────────────────────────

    /** @param note words to say first, or 0. In here and not as a toast: a toast is drawn on the screen behind the sheet. */
    private void showAddress(int note) {
        Context c = requireContext();
        body.removeAllViews();
        body.addView(SheetKit.subtitle(c, getString(R.string.online_library_about)));

        EditText box = new EditText(c);
        box.setHint(R.string.online_library_address_hint);
        box.setContentDescription(getString(R.string.online_library_address));
        box.setTextColor(Studio.INK);
        box.setHintTextColor(Studio.INK_FAINT);
        box.setTextSize(14);
        Type.body(box, Type.REGULAR);
        box.setSingleLine(true);
        // It may hold a token: no keyboard learns it, nothing fills it in, and it isn't kept with the screen.
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        int go = EditorInfo.IME_ACTION_GO;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            go |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            box.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        box.setImeOptions(go);
        box.setSaveEnabled(false);
        GradientDrawable well = new GradientDrawable();
        well.setColor(Studio.SUNK);
        well.setCornerRadius(SheetKit.dp(c, SheetKit.ROW_RADIUS_DP));
        box.setBackground(well);
        int in = SheetKit.dp(c, 12);
        box.setPadding(in, in, in, in);
        body.addView(box, inset(c, 0, 8));
        TextView said = careful(c, note == 0 ? "" : getString(note));
        said.setVisibility(note == 0 ? View.GONE : View.VISIBLE);
        body.addView(said);

        Runnable open = () -> {
            try {
                address = LibraryAddress.read(box.getText().toString());
            } catch (LibraryTrouble t) {
                said.setText(words(t.kind, null));
                said.setVisibility(View.VISIBLE);
                return;
            }
            InputMethodManager keys = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (keys != null) keys.hideSoftInputFromWindow(box.getWindowToken(), 0);
            open();
        };
        box.setOnEditorActionListener((v, action, e) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            open.run();
            return true;
        });
        LinearLayout buttons = row(c);
        buttons.addView(pill(c, R.string.online_library_open, true, open));
        body.addView(buttons, inset(c, 0, 4));
        body.addView(SheetKit.subtitle(c, getString(R.string.online_library_only_down)));
        showHow(c);
    }

    private void showHow(@NonNull Context c) {
        body.addView(SheetKit.sectionLabel(c, getString(R.string.online_library_how_title), 0));
        TextView how = SheetKit.subtitle(c, getString(R.string.online_library_how));
        how.setTextIsSelectable(true);
        body.addView(how);
    }

    // ── what is in it ────────────────────────────────────────────────────────

    private void open() {
        final LibraryAddress a = address;
        if (a == null) return;
        Context c = requireContext();
        body.removeAllViews();
        body.addView(SheetKit.subtitle(c, getString(R.string.online_library_opening, a.place())));
        away(() -> new OnlineLibrary(a, web).open(), l -> {
            list = l;
            boolean kept = LibraryMemory.keep(requireContext(), a);
            shown = firstWithSomething(l);
            showList(kept ? 0 : R.string.online_library_not_kept);
        }, t -> {
            LibraryTrouble.Kind kind = t.kind;
            LibraryAddress twin = a.twin(t.sentTo);
            if (twin != null) {
                showTwin(twin);
                return;
            }
            boolean noAnswer = kind == LibraryTrouble.Kind.SITE_ERROR || kind == LibraryTrouble.Kind.TOO_SLOW;
            showTrouble(words(a.typedHttp && noAnswer ? LibraryTrouble.Kind.NO_HTTPS : kind, null), kind == LibraryTrouble.Kind.NO_LIST);
        });
    }

    /** The website passed "example.com" on to "www.example.com", or back. Nothing goes there until the person says so. */
    private void showTwin(@NonNull LibraryAddress twin) {
        Context c = requireContext();
        body.removeAllViews();
        body.addView(careful(c, getString(R.string.online_library_twin, twin.place())));
        LinearLayout buttons = row(c);
        buttons.addView(pill(c, R.string.online_library_change, false, () -> showAddress(0)));
        buttons.addView(pill(c, R.string.online_library_use_twin, true, () -> {
            address = twin;
            open();
        }));
        body.addView(buttons, inset(c, 4, 4));
    }

    private void showTrouble(int words, boolean how) {
        Context c = requireContext();
        body.removeAllViews();
        body.addView(careful(c, getString(words)));
        LinearLayout buttons = row(c);
        buttons.addView(pill(c, R.string.online_library_change, false, () -> showAddress(0)));
        buttons.addView(pill(c, R.string.online_library_try_again, true, this::open));
        body.addView(buttons, inset(c, 4, 4));
        if (how) showHow(c);
    }

    @NonNull
    private static LibraryItem.Kind firstWithSomething(@NonNull LibraryList l) {
        for (LibraryItem.Kind k : LibraryItem.Kind.values()) for (LibraryItem i : l.items) if (i.kind == k) return k;
        return LibraryItem.Kind.STYLE;
    }

    /** @param note words to say above the names, or 0 */
    private void showList(int note) {
        final LibraryAddress a = address;
        final LibraryList l = list;
        if (a == null || l == null) return;
        Context c = requireContext();
        body.removeAllViews();
        body.addView(SheetKit.subtitle(c, getString(R.string.online_library_from, a.place())));

        LinearLayout chips = new LinearLayout(c);
        chips.setPadding(SheetKit.dp(c, 13), 0, SheetKit.dp(c, 13), SheetKit.dp(c, 6));
        for (LibraryItem.Kind k : LibraryItem.Kind.values()) {
            TextView chip = SheetKit.chip(c, getString(k == LibraryItem.Kind.STYLE ? R.string.online_library_styles
                    : k == LibraryItem.Kind.PICTURE ? R.string.online_library_pictures : R.string.online_library_fonts));
            SheetKit.setChipSelected(chip, k == shown);
            chip.setSelected(k == shown);
            chip.setOnClickListener(v -> { shown = k; showList(0); });
            chips.addView(chip);
        }
        HorizontalScrollView across = new HorizontalScrollView(c);
        across.setHorizontalScrollBarEnabled(false);
        across.addView(chips);
        body.addView(across);
        if (note != 0) body.addView(careful(c, getString(note)));

        String glyph = shown == LibraryItem.Kind.STYLE ? "palette" : shown == LibraryItem.Kind.PICTURE ? "image" : "text_fields";
        boolean any = false;
        for (LibraryItem i : l.items) {
            if (i.kind != shown) continue;
            any = true;
            body.addView(SheetKit.row(c, glyph, i.label, false, SheetKit.Trail.NONE, v -> pick(i)).view);
        }
        if (!any) body.addView(SheetKit.subtitle(c, getString(R.string.online_library_none_here)));

        if (l.tooMany > 0) body.addView(careful(c, getString(R.string.online_library_too_many, LibraryList.MOST_ITEMS, l.tooMany)));
        if (l.unreadable > 0) {
            body.addView(careful(c, getResources().getQuantityString(R.plurals.online_library_unreadable, l.unreadable, l.unreadable)));
        }
        if (l.leftOut > 0) {
            body.addView(careful(c, getResources().getQuantityString(R.plurals.online_library_left_out, l.leftOut, l.leftOut)));
        }
        LinearLayout buttons = row(c);
        buttons.addView(pill(c, R.string.online_library_forget, false, () -> {
            LibraryMemory.forget(requireContext());
            address = null;
            showAddress(R.string.online_library_forgotten);
        }));
        buttons.addView(pill(c, R.string.online_library_change, false, () -> showAddress(0)));
        body.addView(buttons, inset(c, 10, 0));
    }

    private void pick(@NonNull LibraryItem item) {
        final LibraryAddress a = address;
        final Callback to = callback;
        if (a == null || to == null) return;
        Context c = requireContext();
        body.removeAllViews();
        body.addView(SheetKit.subtitle(c, getString(R.string.online_library_getting, item.label)));
        away(() -> new OnlineLibrary(a, web).pick(item, slides, card), p -> {
            if (p.leftOut > 0) {
                JoyToast.warn(requireContext(), getResources().getQuantityString(
                        R.plurals.online_library_style_went_without, p.leftOut, p.leftOut), Toast.LENGTH_LONG).show();
            }
            dismissAllowingStateLoss();
            to.onPicked(p.html);
        }, t -> showList(words(t.kind, item.kind)));
    }

    // ── the pieces ───────────────────────────────────────────────────────────

    private interface Work<T> { @NonNull T run() throws LibraryTrouble; }

    private interface Then<T> { void with(@NonNull T t); }

    /** Off the main thread, and back only while this sheet still waits for it. */
    private <T> void away(@NonNull Work<T> work, @NonNull Then<T> then, @NonNull Then<LibraryTrouble> trouble) {
        final int mine = ++asked;
        Thread t = new Thread(() -> {
            T got = null;
            LibraryTrouble why = null;
            try {
                got = work.run();
            } catch (LibraryTrouble e) {
                why = e;
            } catch (RuntimeException | OutOfMemoryError | StackOverflowError e) {   // whatever a website can send, the editor stays
                FLog.w("OnlineLibrary", "not taken: " + e.getClass().getSimpleName());
                why = new LibraryTrouble(LibraryTrouble.Kind.SITE_ERROR);
            }
            final T has = got;
            final LibraryTrouble not = why;
            main.post(() -> {
                if (mine != asked || !isAdded()) return;
                if (has != null) then.with(has);
                else if (not != null) trouble.with(not);
            });
        }, "online-library");
        t.setDaemon(true);
        t.start();
    }

    /** What to say. {@code of}: the kind of file it was about, or null for the list. */
    private static int words(@NonNull LibraryTrouble.Kind kind, @Nullable LibraryItem.Kind of) {
        switch (kind) {
            case BAD_ADDRESS: return R.string.online_library_bad_address;
            case HAS_PASSWORD: return R.string.online_library_has_password;
            case HOME_NETWORK: return R.string.online_library_home;
            case NO_HTTPS: return R.string.online_library_no_https;
            case NO_LIST: return R.string.online_library_no_list;
            case EMPTY_LIST: return R.string.online_library_empty_list;
            case UNREADABLE_LIST: return R.string.online_library_unreadable_list;
            case NO_INTERNET: return R.string.online_library_no_internet;
            case REFUSED: return R.string.online_library_refused;
            case NOT_THERE: return R.string.online_library_not_there;
            case TOO_SLOW: return R.string.online_library_too_slow;
            case SENT_ELSEWHERE: return R.string.online_library_sent_elsewhere;
            case NOT_SAVED: return R.string.online_library_not_saved;
            case TOO_BIG:
                return of == null ? R.string.online_library_list_too_big : of == LibraryItem.Kind.STYLE ? R.string.online_library_style_too_big
                        : of == LibraryItem.Kind.PICTURE ? R.string.online_library_picture_too_big : R.string.online_library_font_too_big;
            case MOVES: return R.string.online_library_moves;
            case NOT_THAT_KIND:
                return of == LibraryItem.Kind.PICTURE ? R.string.online_library_broken_picture
                        : of == LibraryItem.Kind.FONT ? R.string.online_library_broken_font : R.string.online_library_broken_style;
            default: return R.string.online_library_site_error;
        }
    }

    @NonNull
    private static LinearLayout column(@NonNull Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    @NonNull
    private static LinearLayout row(@NonNull Context c) {
        LinearLayout l = new LinearLayout(c) {
            /** Under each other when a long language or big letters leave no room beside each other. */
            @Override
            protected void onMeasure(int wSpec, int hSpec) {
                int wide = 0, any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                for (int i = 0; i < getChildCount(); i++) {
                    View v = getChildAt(i);
                    v.measure(any, any);
                    wide += v.getMeasuredWidth() + ((LayoutParams) v.getLayoutParams()).getMarginStart();
                }
                int way = wide > MeasureSpec.getSize(wSpec) ? VERTICAL : HORIZONTAL;
                if (way != getOrientation()) {
                    for (int i = 1; i < getChildCount(); i++) {
                        ((LayoutParams) getChildAt(i).getLayoutParams()).topMargin = way == VERTICAL ? SheetKit.dp(getContext(), 8) : 0;
                    }
                    setOrientation(way);
                }
                super.onMeasure(wSpec, hSpec);
            }
        };
        l.setGravity(Gravity.END);
        return l;
    }

    @NonNull
    private static LinearLayout.LayoutParams inset(@NonNull Context c, float top, float bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        int side = SheetKit.dp(c, SheetKit.ROW_INSET_DP);
        lp.setMargins(side, SheetKit.dp(c, top), side, SheetKit.dp(c, bottom));
        return lp;
    }

    @NonNull
    private static View pill(@NonNull Context c, int words, boolean primary, @NonNull Runnable does) {
        TextView b = SheetKit.pillButton(c, c.getString(words), primary, v -> does.run());
        b.setSingleLine(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(SheetKit.dp(c, 8));
        b.setLayoutParams(lp);
        return b;
    }

    /** A line that wants to be read. */
    @NonNull
    private static TextView careful(@NonNull Context c, @NonNull CharSequence words) {
        TextView t = SheetKit.subtitle(c, words);
        t.setTextColor(Studio.CAREFUL);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        t.setPadding(t.getPaddingLeft(), SheetKit.dp(c, 4), t.getPaddingRight(), SheetKit.dp(c, 8));
        return t;
    }
}
