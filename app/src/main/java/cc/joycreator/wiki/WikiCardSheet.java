package cc.joycreator.wiki;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.BuildConfig;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import cc.joycreator.web.SafeFetches;

/** Search Wikipedia, pick an article, and its card is on the video. The web is asked only for what the person taps. */
final class WikiCardSheet {

    private static final String TAG = "WikiCard", PREFS = "wiki_card", LANG = "lang";
    private static final long SLOW_MS = 6_000L;
    /** The wikis offered, by code; each is shown by its own name. */
    private static final List<String> LANGUAGES = Arrays.asList("en", "ar", "de", "el", "es", "et", "fa", "fr", "he", "hi", "id",
            "it", "ja", "ko", "nl", "pl", "ps", "pt", "ru", "tr", "uk", "vi", "zh");

    private final Activity a;
    private final WikiCardDoor.Studio studio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService web = Executors.newSingleThreadExecutor();
    private BottomSheetDialog dialog;
    private EditText words;
    private TextView language;
    private LinearLayout rows;
    private String lang;
    /** The question being waited for; an answer to an older one is thrown away. */
    @Nullable private WikiFinder asking;

    WikiCardSheet(@NonNull Activity a, @NonNull WikiCardDoor.Studio studio) {
        this.a = a;
        this.studio = studio;
    }

    void show() {
        lang = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(LANG, phoneLanguage());
        BottomSheetDialog d = dialog = new BottomSheetDialog(a);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, SheetKit.dp(a, 12));
        SheetKit.Header head = SheetKit.header(a, a.getString(R.string.wiki_card_title), null);
        language = SheetKit.chip(a, "");
        language.setOnClickListener(v -> pickLanguage());
        head.row.addView(language);
        body.addView(head.view);
        body.addView(searchRow());
        rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(rows);
        body.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        d.setContentView(SheetKit.fitNavBar(body));
        // One height, so the search field stays put while answers come and go.
        SheetKit.install(d, sheet -> {
            sheet.getLayoutParams().height = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.85f);
            sheet.requestLayout();
        });
        d.getBehavior().setSkipCollapsed(true);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.setOnDismissListener(x -> {
            stop();
            web.shutdown();
        });
        showLanguage();
        note(R.string.wiki_card_start);
        d.show();
    }

    private View searchRow() {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = SheetKit.dp(a, 16);
        row.setPadding(side, SheetKit.dp(a, 4), side, SheetKit.dp(a, 8));
        words = new EditText(a);
        words.setHint(R.string.wiki_card_hint);
        words.setSingleLine(true);
        words.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        words.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        words.setTextColor(SheetKit.ROW_LABEL);
        words.setHintTextColor(SheetKit.ROW_DESC);
        words.setTextSize(SheetKit.ROW_SP);
        words.setOnEditorActionListener((v, action, e) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH && action != EditorInfo.IME_NULL) return false;
            search();
            return true;
        });
        row.addView(words, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(SheetKit.dp(a, 10));
        row.addView(SheetKit.pillButton(a, a.getString(R.string.wiki_card_search), true, v -> search()), lp);
        return row;
    }

    // -- asking --

    private void search() {
        final String what = words.getText().toString().trim();
        if (what.isEmpty()) return;
        InputMethodManager keys = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keys != null) keys.hideSoftInputFromWindow(words.getWindowToken(), 0);
        ask(f -> f.search(lang, what), found -> list(found, false), this::search);
    }

    private void open(@NonNull String title) {
        ask(f -> f.open(lang, title), found -> {
            if (found.article == null) list(found, true);
            else make(found.article);
        }, () -> open(title));
    }

    private interface Question { WikiFinder.Found ask(WikiFinder f); }

    private void ask(Question q, Consumer<WikiFinder.Found> then, Runnable again) {
        stop();
        final WikiNet recorded = WikiStandIn.net(a);
        final WikiFinder f = new WikiFinder(recorded != null ? recorded
                : new WikiWeb(SafeFetches.forPhone(a), BuildConfig.VERSION_NAME));
        asking = f;
        waiting(R.string.wiki_card_looking);
        main.postDelayed(() -> { if (asking == f) waiting(R.string.wiki_card_slow); }, SLOW_MS);
        web.execute(() -> {
            final WikiFinder.Found found = q.ask(f);
            main.post(() -> {
                if (asking != f) return;   // stopped, or something else was asked since
                asking = null;
                if (found.trouble == WikiFinder.Trouble.NONE) then.accept(found);
                else trouble(found.trouble, again);
            });
        });
    }

    private void stop() {
        WikiFinder f = asking;
        asking = null;
        if (f != null) f.stop();
    }

    // -- what came --

    private void list(WikiFinder.Found found, boolean meanings) {
        rows.removeAllViews();
        if (meanings) rows.addView(SheetKit.subtitle(a, a.getString(R.string.wiki_card_meanings)));
        for (WikiFinder.Choice c : found.choices) {
            SheetKit.Row r = SheetKit.row(a, c.manyMeanings ? "list" : "article", c.title, false,
                    c.manyMeanings ? SheetKit.Trail.CHEVRON : SheetKit.Trail.NONE, v -> open(c.title));
            r.label.setMaxLines(2);
            r.label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            rows.addView(r.view);
            String about = c.manyMeanings ? a.getString(R.string.wiki_card_meanings_row) : c.about;
            if (about.isEmpty()) continue;
            android.text.SpannableStringBuilder two = new android.text.SpannableStringBuilder(c.title).append('\n').append(about);
            two.setSpan(new android.text.style.ForegroundColorSpan(SheetKit.ROW_DESC), c.title.length(), two.length(), 0);
            two.setSpan(new android.text.style.AbsoluteSizeSpan(Math.round(SheetKit.DESC_SP), true), c.title.length(), two.length(), 0);
            r.label.setMaxLines(4);
            r.label.setText(two);
        }
    }

    private void make(@NonNull WikiFinder.Article article) {
        final java.io.File dir = studio.projectDir();
        waiting(R.string.wiki_card_looking);
        final WikiFinder token = asking = new WikiFinder(new WikiNet() {   // stands for "still busy" while the picture is kept
            @NonNull @Override public Answer get(@NonNull String address, boolean picture) { return Answer.failed(How.STOPPED); }
            @Override public void stop() { }
        });
        web.execute(() -> {
            WikiCardDoor.Kept kept = null;
            boolean failed = false;
            try {
                kept = WikiCardDoor.keep(dir, article);
            } catch (IOException | RuntimeException e) {
                FLog.w(TAG, "could not keep the picture in the project", e);
                failed = true;
            }
            final WikiCardDoor.Kept picture = kept;
            final boolean bad = failed;
            main.post(() -> {
                if (asking != token) return;
                asking = null;
                if (bad || !WikiCardDoor.place(a, studio, article, picture)) {
                    note(R.string.wiki_card_failed);
                    return;
                }
                dialog.dismiss();
                int say = picture != null ? R.string.wiki_card_added
                        : article.noPicture == WikiFinder.NoPicture.NONE_FREE || article.noPicture == WikiFinder.NoPicture.NOT_REUSABLE
                        ? R.string.wiki_card_added_no_picture : R.string.wiki_card_added_picture_failed;
                com.fadcam.ui.dialogkit.JoyToast.done(a, say, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void trouble(@NonNull WikiFinder.Trouble t, @NonNull Runnable again) {
        int say;
        switch (t) {
            case NOTHING_FOUND: note(R.string.wiki_card_none); return;
            case NO_TEXT: note(R.string.wiki_card_no_text); return;
            case LICENCE: note(R.string.wiki_card_licence); return;
            case STOPPED: note(R.string.wiki_card_start); return;
            case NO_INTERNET: say = R.string.wiki_card_no_internet; break;
            case TOO_SLOW: say = R.string.wiki_card_too_slow; break;
            case BUSY: say = R.string.wiki_card_busy; break;
            default: say = R.string.wiki_card_site;
        }
        note(say);
        button(R.string.wiki_card_again, again);
    }

    private void waiting(int say) {
        note(say);
        button(R.string.wiki_card_stop, () -> {
            stop();
            note(R.string.wiki_card_start);
        });
    }

    private void note(int say) {
        rows.removeAllViews();
        TextView t = SheetKit.subtitle(a, a.getString(say));
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        rows.addView(t);
    }

    private void button(int say, Runnable does) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(SheetKit.dp(a, 16));
        lp.topMargin = SheetKit.dp(a, 8);
        rows.addView(SheetKit.pillButton(a, a.getString(say), false, v -> does.run()), lp);
    }

    // -- the language --

    private void pickLanguage() {
        stop();
        rows.removeAllViews();
        for (String code : LANGUAGES) {
            boolean on = code.equals(lang);
            rows.addView(SheetKit.row(a, null, ownName(code), on, on ? SheetKit.Trail.CHECK : SheetKit.Trail.NONE, v -> {
                lang = code;
                a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(LANG, code).apply();
                showLanguage();
                if (words.getText().toString().trim().isEmpty()) note(R.string.wiki_card_start);
                else search();
            }).view);
        }
    }

    private void showLanguage() {
        language.setText(ownName(lang));
        SheetKit.label(language, a.getString(R.string.wiki_card_language));
    }

    private static String ownName(String code) {
        Locale l = Locale.forLanguageTag(code);
        String s = l.getDisplayLanguage(l);
        return s.isEmpty() ? code : s.substring(0, 1).toUpperCase(l) + s.substring(1);
    }

    /** The phone's own language when it is one of those offered. Android still says "iw" and "in" for two of them. */
    private static String phoneLanguage() {
        String l = Locale.getDefault().getLanguage();
        if (l.equals("iw")) l = "he";
        if (l.equals("in")) l = "id";
        return LANGUAGES.contains(l) ? l : "en";
    }
}
