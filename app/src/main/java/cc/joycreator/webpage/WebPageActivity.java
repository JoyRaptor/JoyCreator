package cc.joycreator.webpage;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.KitButtons;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;

import cc.joycreator.web.SafeFetches;

/**
 * P120: paste a link, the page is saved, pick the sentence to glide to. The web is asked only between "Save page" and the
 * page coming up. The page joins the project's own files only when the person is done with it; until then it is in the cache.
 */
public final class WebPageActivity extends AppCompatActivity {

    private static final String PROJECT = "project", NAME = "name", SENTENCE = "sentence";
    private static final String TITLE = "title";

    private FrameLayout root, stage, front;
    @Nullable private WebPageRender render;
    @Nullable private File saved;
    private String link = "";

    @NonNull
    public static Intent intent(@NonNull Context c, @NonNull String projectId) {
        return new Intent(c, WebPageActivity.class).putExtra(PROJECT, projectId);
    }

    /** The object for the page a finished screen hands back; null when there is none. */
    @Nullable
    public static DocObject made(@Nullable Intent result, @NonNull File projectDir) {
        String name = result == null ? null : result.getStringExtra(NAME);
        if (name == null) return null;
        DocObject d = DocObject.webPage(projectDir, name);
        return d.webFile() == null ? null : d;
    }

    /** The sentence picked with it, or -1; and what to call the object. */
    public static int sentence(@NonNull Intent result) { return result.getIntExtra(SENTENCE, -1); }

    @NonNull
    public static String title(@NonNull Intent result) {
        String t = result.getStringExtra(TITLE);
        return t == null ? "" : t;
    }

    @Override
    protected void onCreate(@Nullable Bundle old) {
        super.onCreate(old);
        getWindow().setStatusBarColor(Studio.PANEL);
        root = new FrameLayout(this);
        stage = new FrameLayout(this);                                       // the page is laid out here, behind everything
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        front = new FrameLayout(this);
        front.setBackgroundColor(Studio.PANEL);
        front.setClickable(true);
        root.addView(stage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(front, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        File[] left = holding().listFiles();                                 // of a screen the phone closed
        if (left != null) for (File f : left) f.delete();
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (render != null || saved != null) enter(null);
                else finish();
            }
        });
        enter(null);
    }

    @Override
    protected void onDestroy() {
        letGo();
        super.onDestroy();
    }

    private File holding() {
        File d = new File(getCacheDir(), "webpage");
        d.mkdirs();
        return d;
    }

    /** Nothing under way, nothing kept. */
    private void letGo() {
        if (render != null) render.stop();
        render = null;
        if (saved != null) saved.delete();
        saved = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /** The link; {@code wrong}: why the last one did not work. */
    private void enter(@Nullable String wrong) {
        letGo();
        LinearLayout v = column();
        v.addView(WebPagePicker.words(this, getString(R.string.web_page_title), 20, Studio.INK));
        v.addView(space(14));
        v.addView(WebPagePicker.words(this, getString(R.string.web_page_link), 13, Studio.INK_DIM));
        EditText in = new EditText(this);
        in.setId(R.id.web_page_link_field);
        in.setSingleLine(true);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        in.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        in.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        in.setHint(R.string.web_page_link_hint);
        in.setContentDescription(getString(R.string.web_page_link));
        in.setTextColor(Studio.INK);
        in.setHintTextColor(Studio.INK_FAINT);
        in.setTextSize(16);
        in.setMinHeight(dp(48));
        in.setText(link);
        in.setSelection(in.length());
        v.addView(in, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (wrong != null) {
            TextView w = WebPagePicker.words(this, wrong, 14, Studio.CAREFUL);
            w.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            v.addView(space(8));
            v.addView(w);
        }
        v.addView(space(14));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        Button paste = WebPagePicker.button(this, R.string.web_page_paste, KitButtons.Look.NOT_CHOSEN);
        paste.setOnClickListener(x -> {
            ClipData c = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
            CharSequence t = c == null || c.getItemCount() == 0 ? null : c.getItemAt(0).getText();
            if (t == null) return;
            in.setText(t.toString().trim());
            in.setSelection(in.length());
        });
        row.addView(paste, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        Button save = WebPagePicker.button(this, R.string.web_page_save, KitButtons.Look.CHOSEN);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        lp.setMarginStart(dp(8));
        row.addView(save, lp);
        Runnable go = () -> {
            link = in.getText().toString().trim();
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(in.getWindowToken(), 0);
            save();
        };
        save.setOnClickListener(x -> go.run());
        in.setOnEditorActionListener((t, id, e) -> {
            go.run();
            return true;
        });
        v.addView(row);
        v.addView(space(18));
        v.addView(WebPagePicker.words(this, getString(R.string.web_page_about), 13, Studio.INK_DIM));
        ScrollView s = new ScrollView(this);
        s.addView(v);
        show(s);
    }

    private void save() {
        LinearLayout v = column();
        TextView said = WebPagePicker.words(this, getString(R.string.web_page_saving, 0), 17, Studio.INK);
        v.addView(said);
        v.addView(space(14));
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        v.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12)));
        v.addView(space(18));
        Button stop = WebPagePicker.button(this, R.string.web_page_stop, KitButtons.Look.NOT_CHOSEN);
        stop.setOnClickListener(x -> enter(null));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        lp.gravity = Gravity.END;
        v.addView(stop, lp);
        show(v);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        File to = new File(holding(), "web-" + UUID.randomUUID() + WebPageFile.ENDING);
        render = new WebPageRender(this, stage, SafeFetches.forPhone(this)::get, to, new WebPageRender.Watcher() {
            @Override public void going(int percent) {
                bar.setProgress(percent);
                said.setText(getString(R.string.web_page_saving, percent));
            }

            @Override public void saved(@NonNull File file) {
                render = null;
                saved = file;
                pick();
            }

            @Override public void failed(@NonNull WebPageGate.Problem why) {
                render = null;
                enter(why == WebPageGate.Problem.STOPPED ? null : getString(words(why)));
            }
        });
        render.start(link);
    }

    private void pick() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WebPageFile f;
        try {
            f = new WebPageFile(saved);
        } catch (WebPageFile.Unreadable e) {
            enter(getString(R.string.web_page_crashed));
            return;
        }
        show(new WebPagePicker(this, f, -1, true, n -> done(f, n), () -> enter(null)));
    }

    private void done(WebPageFile f, int sentence) {
        File assets = new File(new ProjectStorage(this).projectDir(getIntent().getStringExtra(PROJECT)), "assets");
        assets.mkdirs();
        File in = new File(assets, saved.getName());
        if (!saved.renameTo(in) && !copy(saved, in)) {
            in.delete();
            enter(getString(R.string.web_page_no_room));
            return;
        }
        setResult(RESULT_OK, new Intent().putExtra(NAME, in.getName()).putExtra(SENTENCE, sentence).putExtra(TITLE, f.title));
        finish();
    }

    private static boolean copy(File from, File to) {
        try (FileInputStream i = new FileInputStream(from); FileOutputStream o = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
            o.getFD().sync();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Why a page cannot be saved, in plain words. */
    static int words(@NonNull WebPageGate.Problem p) {
        switch (p) {
            case NO_INTERNET: return R.string.web_page_no_internet;
            case NOT_AN_ADDRESS: return R.string.web_page_not_address;
            case AT_HOME: return R.string.web_page_at_home;
            case UNPROTECTED: return R.string.web_page_unprotected;
            case SIGN_IN: return R.string.web_page_sign_in;
            case TOO_BIG: return R.string.web_page_too_big;
            case TOO_SLOW: return R.string.web_page_too_slow;
            case BUSY: return R.string.web_page_busy;
            case NOT_A_PAGE: return R.string.web_page_not_a_page;
            case NOTHING_TO_READ: return R.string.web_page_nothing;
            case NO_ROOM: return R.string.web_page_no_room;
            case SITE_ERROR: return R.string.web_page_site_error;
            default: return R.string.web_page_crashed;
        }
    }

    private void show(@NonNull View v) {
        front.removeAllViews();
        front.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (!(v instanceof WebPagePicker)) WebPagePicker.inside(v);
        v.requestApplyInsets();
    }

    /** No wider than is easy to read on a tablet. */
    private LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        int side = Math.max(dp(20), (getResources().getDisplayMetrics().widthPixels - dp(560)) / 2);
        v.setPadding(side, dp(24), side, dp(24));
        return v;
    }

    private View space(int high) {
        View s = new View(this);
        s.setLayoutParams(new LinearLayout.LayoutParams(1, dp(high)));
        return s;
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
