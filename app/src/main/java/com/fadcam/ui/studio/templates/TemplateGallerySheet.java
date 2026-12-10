package com.fadcam.ui.studio.templates;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.studio.SourceName;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The template gallery (P095): reached from Studio's "Start new project" sheet (so from the lobby, the Library's
 * Projects and the classic Studio list alike). One card per template with its moving preview; tapping a card opens
 * it to fill in: each space (slot) is a row that opens the system picker for that kind of file, editable words get a
 * field, and "Make my project" makes a NEW project from it (the template is never changed) and opens Studio on it.
 * Anything left unfilled keeps its stand-in, copied into the project, so the project is complete and normal.
 */
public final class TemplateGallerySheet extends BottomSheetDialogFragment {

    public static final String TAG = "template_gallery";
    private static final String LOG = "TemplateGallery";
    private static final String KEY_OPEN = "open_id";
    private static final String KEY_PENDING = "pending_slot";
    private static final String KEY_FILLS = "fills";
    private static final String KEY_TYPED = "typed";
    /** Test hook (emulator script): hold every preview on its first frame so screenshots compare. */
    public static final String EXTRA_STILL = "template_preview_still";

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "templates");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<Intent> picker =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::onPicked);

    private List<TemplateShelf.Item> items = new ArrayList<>();
    @Nullable private String openId;
    @Nullable private String pendingSlot;
    private final Map<String, TemplatePlan.Fill> fills = new HashMap<>();
    private final Map<Integer, String> typed = new HashMap<>();
    private boolean making;
    /** A pick that came back before the list was read (the sheet was rebuilt while the picker was up). */
    @Nullable private ActivityResult early;

    private LinearLayout body;
    /** Under the list, always in sight: the one primary button (Make my project) while a template is open. */
    private LinearLayout footer;
    private SheetKit.Header header;
    @Nullable private TextView backButton;
    @Nullable private TemplatePreviewView openPreview;

    /** Shows the gallery over {@code fm} (a no-op while one is up or the state is saved). */
    public static void show(@NonNull FragmentManager fm) {
        if (fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) return;
        new TemplateGallerySheet().show(fm, TAG);
    }

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @Override
    public void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        if (saved != null) {
            openId = saved.getString(KEY_OPEN);
            pendingSlot = saved.getString(KEY_PENDING);
            ArrayList<String> f = saved.getStringArrayList(KEY_FILLS);
            if (f != null) {
                for (int i = 0; i + 3 < f.size(); i += 4) {
                    fills.put(f.get(i), new TemplatePlan.Fill(f.get(i + 1), "1".equals(f.get(i + 2)),
                            f.get(i + 3).isEmpty() ? null : f.get(i + 3)));
                }
            }
            ArrayList<String> t = saved.getStringArrayList(KEY_TYPED);
            if (t != null) for (int i = 0; i + 1 < t.size(); i += 2) typed.put(Integer.parseInt(t.get(i)), t.get(i + 1));
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(KEY_OPEN, openId);
        out.putString(KEY_PENDING, pendingSlot);
        ArrayList<String> f = new ArrayList<>();
        for (Map.Entry<String, TemplatePlan.Fill> e : fills.entrySet()) {
            f.add(e.getKey());
            f.add(e.getValue().uri);
            f.add(e.getValue().picture ? "1" : "0");
            f.add(e.getValue().shown == null ? "" : e.getValue().shown);
        }
        out.putStringArrayList(KEY_FILLS, f);
        ArrayList<String> t = new ArrayList<>();
        for (Map.Entry<Integer, String> e : typed.entrySet()) {
            t.add(String.valueOf(e.getKey()));
            t.add(e.getValue());
        }
        out.putStringArrayList(KEY_TYPED, t);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle saved) {
        Dialog d = super.onCreateDialog(saved);
        SheetKit.install(d, null);
        return d;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle saved) {
        Context c = requireContext();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        header = SheetKit.header(c, getString(R.string.template_gallery_title), null);
        backButton = SheetKit.iconButton(c, "arrow_back", Studio.INK_DIM, getString(R.string.template_back));
        backButton.setOnClickListener(v -> showGallery());
        header.row.addView(backButton, 0, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        header.addTrailing(SheetKit.closeButton(c, this::dismiss));
        root.addView(header.view);

        // NestedScrollView, not ScrollView: inside a bottom sheet only a nested scroller scrolls (a tall sheet on a
        // tablet never moved, hiding everything under the fold).
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(c);
        body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        footer = new LinearLayout(c);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(SheetKit.dp(c, 13), SheetKit.dp(c, 8), SheetKit.dp(c, 13), SheetKit.dp(c, 12));
        footer.setVisibility(View.GONE);
        root.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        Context app = c.getApplicationContext();
        WORK.execute(() -> {
            List<TemplateShelf.Item> read = TemplateLibrary.load(app);
            MAIN.post(() -> {
                if (!isAdded()) return;
                items = read;
                if (openId != null && find(openId) != null) showTemplate(find(openId));
                else showGallery();
                if (early != null) {
                    ActivityResult r = early;
                    early = null;
                    onPicked(r);
                }
            });
        });
        return SheetKit.fitNavBar(root);
    }

    @Nullable
    private TemplateShelf.Item find(@Nullable String id) {
        for (TemplateShelf.Item i : items) if (i.spec.id.equals(id)) return i;
        return null;
    }

    private boolean stillPreviews() {
        Activity a = getActivity();
        return a != null && a.getIntent() != null && a.getIntent().getBooleanExtra(EXTRA_STILL, false);
    }

    // ── the gallery ─────────────────────────────────────────────────────────

    private void showGallery() {
        Context c = requireContext();
        openId = null;
        openPreview = null;
        fills.clear();
        typed.clear();
        header.title.setText(R.string.template_gallery_title);
        if (backButton != null) backButton.setVisibility(View.GONE);
        body.removeAllViews();
        footer.removeAllViews();
        footer.setVisibility(View.GONE);
        body.addView(SheetKit.subtitle(c, getString(R.string.template_gallery_sub)));
        if (items.isEmpty()) {
            body.addView(SheetKit.subtitle(c, getString(R.string.template_none)));
            return;
        }
        int columns = getResources().getConfiguration().screenWidthDp >= 600 ? 3 : 2;
        int gap = SheetKit.dp(c, 8);
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % columns == 0) {
                row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(SheetKit.dp(c, 13) - gap / 2, gap / 2, SheetKit.dp(c, 13) - gap / 2, gap / 2);
                body.addView(row);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(gap / 2, 0, gap / 2, 0);
            row.addView(card(items.get(i)), lp);
        }
        int rest = items.size() % columns;
        if (rest != 0 && row != null) {
            for (int k = rest; k < columns; k++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
                lp.setMargins(gap / 2, 0, gap / 2, 0);
                row.addView(new View(c), lp);
            }
        }
    }

    @NonNull
    private View card(@NonNull TemplateShelf.Item item) {
        Context c = requireContext();
        TemplateSpec t = item.spec;
        String name = TemplateLibrary.words(c, t.name);
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(SheetKit.rowBackground(c));
        int pad = SheetKit.dp(c, 8);
        card.setPadding(pad, pad, pad, pad);

        TemplatePreviewView preview = preview(item, null);
        card.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SheetKit.dp(c, 132)));

        TextView title = new TextView(c);
        title.setText(name);
        title.setTextColor(Studio.INK);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        Type.body(title, Type.SEMIBOLD);
        title.setSingleLine(true);
        title.setPadding(0, pad, 0, 0);
        card.addView(title);

        TextView about = new TextView(c);
        about.setText(TemplateLibrary.words(c, t.about));
        about.setTextColor(Studio.INK_FAINT);
        about.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        about.setMaxLines(3);
        card.addView(about);

        TextView meta = new TextView(c);
        meta.setText(item.builtIn()
                ? getResources().getQuantityString(R.plurals.template_spaces_count, t.slots.size(), t.slots.size())
                : getString(R.string.template_from_pack, item.pack));
        meta.setTextColor(Studio.INK_OFF);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        Type.mono(meta, Type.REGULAR);
        meta.setPadding(0, SheetKit.dp(c, 4), 0, 0);
        card.addView(meta);

        SheetKit.label(card, getString(R.string.template_card_label, name));
        SheetKit.press(card);
        card.setOnClickListener(v -> showTemplate(item));
        return card;
    }

    /** A preview of {@code item}, its frames loading in the background (the person's picks when given). */
    @NonNull
    private TemplatePreviewView preview(@NonNull TemplateShelf.Item item, @Nullable Map<String, TemplatePlan.Fill> picks) {
        Context c = requireContext();
        Context app = c.getApplicationContext();
        TemplateSpec t = item.spec;
        TemplatePreviewView v = new TemplatePreviewView(c);
        v.setTemplate(t, wordsNow(t));
        v.setStill(stillPreviews());
        v.setContentDescription(getString(R.string.template_preview_label, TemplateLibrary.words(c, t.name)));
        TemplateCopier.Home home = TemplateLibrary.homeOf(c, item);
        int target = SheetKit.dp(c, 320);
        WORK.execute(() -> {
            int[] colours = t.visualizer != null && t.visualizer.look != null ? lookColours(app, t.visualizer.look) : null;
            if (colours != null) MAIN.post(() -> v.setVisualizerColours(colours));
            for (int i = 0; i < t.track.size(); i++) {
                TemplateSpec.Slot s = t.slot(t.track.get(i));
                TemplatePlan.Fill f = picks == null ? null : picks.get(s.id);
                Bitmap b = f != null ? frameOf(app, f, target) : standIn(home, s.standIn, target);
                final int at = i;
                MAIN.post(() -> v.setFrame(at, b));
            }
        });
        return v;
    }

    @NonNull
    private List<String> wordsNow(@NonNull TemplateSpec t) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < t.texts.size(); i++) {
            String mine = typed.get(i);
            out.add(mine != null && !mine.trim().isEmpty() ? mine.trim() : TemplateLibrary.words(requireContext(), t.texts.get(i).text));
        }
        return out;
    }

    // ── one template, being filled in ───────────────────────────────────────

    private void showTemplate(@NonNull TemplateShelf.Item item) {
        Context c = requireContext();
        TemplateSpec t = item.spec;
        if (!t.id.equals(openId)) {
            fills.clear();
            typed.clear();
        }
        openId = t.id;
        header.title.setText(TemplateLibrary.words(c, t.name));
        if (backButton != null) backButton.setVisibility(View.VISIBLE);
        body.removeAllViews();

        boolean wide = getResources().getConfiguration().screenWidthDp >= 600;
        openPreview = preview(item, new HashMap<>(fills));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                SheetKit.dp(c, wide ? 340 : 240));
        plp.setMargins(SheetKit.dp(c, 13), SheetKit.dp(c, 4), SheetKit.dp(c, 13), SheetKit.dp(c, 4));
        body.addView(openPreview, plp);
        body.addView(SheetKit.subtitle(c, TemplateLibrary.words(c, t.about)));

        body.addView(SheetKit.sectionLabel(c, getString(R.string.template_spaces_heading), 0));
        int pictures = 0;
        for (TemplateSpec.Slot s : t.slots) if (s.kind == TemplateSpec.Kind.PICTURE) pictures++;
        if (pictures > 1) body.addView(SheetKit.subtitle(c, getString(R.string.template_pictures_hint)));
        for (TemplateSpec.Slot s : t.slots) body.addView(slotRow(item, s));

        boolean anyField = false;
        for (TemplateSpec.Text x : t.texts) anyField |= x.field != null;
        if (anyField) {
            body.addView(SheetKit.sectionLabel(c, getString(R.string.template_words_heading), 0));
            for (int i = 0; i < t.texts.size(); i++) {
                if (t.texts.get(i).field != null) body.addView(field(t, i));
            }
        }

        TextView make = SheetKit.pillButton(c, getString(R.string.template_make), true, v -> make(item));
        SheetKit.label(make, getString(R.string.template_make_label));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        make.setGravity(Gravity.CENTER);
        footer.removeAllViews();
        footer.addView(make, mlp);
        footer.setVisibility(View.VISIBLE);
    }

    @NonNull
    private View slotRow(@NonNull TemplateShelf.Item item, @NonNull TemplateSpec.Slot s) {
        Context c = requireContext();
        String label = TemplateLibrary.words(c, s.label);
        TemplatePlan.Fill f = fills.get(s.id);
        String icon = s.kind == TemplateSpec.Kind.SONG ? "graphic_eq" : s.kind == TemplateSpec.Kind.PICTURE ? "image" : "movie";
        int tint = s.kind == TemplateSpec.Kind.SONG ? Studio.AUDIO : Studio.VIDEO;

        LinearLayout trail = new LinearLayout(c);
        trail.setOrientation(LinearLayout.HORIZONTAL);
        trail.setGravity(Gravity.CENTER_VERTICAL);
        if (f != null) {
            // ON: solid cyan with the tick cut out of it (owner's rule for a chosen thing).
            TextView on = new TextView(c);
            on.setTypeface(SheetKit.icons(c));
            on.setText("check");
            on.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            on.setTextColor(Studio.GROUND);
            on.setGravity(Gravity.CENTER);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(Studio.ARMED);
            on.setBackground(dot);
            int d = SheetKit.dp(c, 24);
            trail.addView(on, new LinearLayout.LayoutParams(d, d));
            TextView clear = SheetKit.iconButton(c, "close", Studio.INK_DIM, getString(R.string.template_slot_clear_label, label));
            clear.setOnClickListener(v -> {
                fills.remove(s.id);
                showTemplate(item);
            });
            trail.addView(clear);
        } else {
            trail.addView(SheetKit.chevron(c));
        }
        LinearLayout row = SheetKit.detailRow(c, icon, tint, label,
                f != null ? (f.shown != null ? f.shown : label) : getString(R.string.template_slot_standin), trail, true);
        SheetKit.label(row, getString(R.string.template_slot_pick_label, label));
        row.setOnClickListener(v -> pick(item.spec, s));
        return row;
    }

    @NonNull
    private View field(@NonNull TemplateSpec t, int index) {
        Context c = requireContext();
        TemplateSpec.Text x = t.texts.get(index);
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(SheetKit.dp(c, 13), SheetKit.dp(c, 4), SheetKit.dp(c, 13), SheetKit.dp(c, 4));
        TextView label = new TextView(c);
        label.setText(TemplateLibrary.words(c, x.field));
        label.setTextColor(Studio.INK_DIM);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        wrap.addView(label);
        EditText e = new EditText(c);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setHint(TemplateLibrary.words(c, x.text));
        e.setHintTextColor(Studio.INK_OFF);
        e.setTextColor(Studio.INK);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        e.setBackground(SheetKit.cardBackground(c));
        int p = SheetKit.dp(c, 10);
        e.setPadding(p, p, p, p);
        String mine = typed.get(index);
        if (mine != null) e.setText(mine);
        SheetKit.label(e, TemplateLibrary.words(c, x.field));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void afterTextChanged(Editable s) {
                typed.put(index, s.toString());
                if (openPreview != null) openPreview.setWords(wordsNow(t));
            }
        });
        wrap.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    // ── picking the person's own files ─────────────────────────────────────

    private void pick(@NonNull TemplateSpec t, @NonNull TemplateSpec.Slot s) {
        pendingSlot = s.id;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        switch (s.kind) {
            case SONG:
                i.setType("audio/*");
                break;
            case PICTURE:
                i.setType("image/*");
                int pictures = 0;
                for (TemplateSpec.Slot o : t.slots) if (o.kind == TemplateSpec.Kind.PICTURE) pictures++;
                if (pictures > 1) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                break;
            default:
                // A video space takes a video, or a photo if that is what the person has.
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "image/*"});
                break;
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            picker.launch(i);
        } catch (Exception e) {
            FLog.e(LOG, "picker did not open", e);
            JoyToast.error(requireContext(), R.string.template_picker_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void onPicked(@NonNull ActivityResult r) {
        if (items.isEmpty() && openId != null) {
            early = r;
            return;
        }
        Intent data = r.getData();
        String slot = pendingSlot;
        pendingSlot = null;
        if (r.getResultCode() != Activity.RESULT_OK || data == null || slot == null || !isAdded()) return;
        TemplateShelf.Item item = find(openId);
        if (item == null) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int k = 0; k < clip.getItemCount(); k++) if (clip.getItemAt(k).getUri() != null) uris.add(clip.getItemAt(k).getUri());
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        Context c = requireContext();
        // Several pictures fill the picture spaces in order, starting with the one tapped.
        List<TemplateSpec.Slot> order = new ArrayList<>();
        TemplateSpec.Slot first = item.spec.slot(slot);
        if (first == null) return;
        order.add(first);
        if (uris.size() > 1) {
            int at = item.spec.slots.indexOf(first);
            for (int k = 1; k < item.spec.slots.size(); k++) {
                TemplateSpec.Slot o = item.spec.slots.get((at + k) % item.spec.slots.size());
                if (o.kind == first.kind) order.add(o);
            }
        }
        for (int k = 0; k < uris.size() && k < order.size(); k++) {
            Uri u = uris.get(k);
            try {
                c.getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException e) {
                FLog.w(LOG, "no lasting permission for a pick", e);
            }
            String type = c.getContentResolver().getType(u);
            boolean picture = order.get(k).kind == TemplateSpec.Kind.PICTURE || (type != null && type.startsWith("image/"));
            fills.put(order.get(k).id, new TemplatePlan.Fill(u.toString(), picture, SourceName.of(c, u.toString())));
        }
        showTemplate(item);
    }

    // ── making the project ─────────────────────────────────────────────────

    private void make(@NonNull TemplateShelf.Item item) {
        if (making) return;
        making = true;
        Context c = requireContext();
        Context app = c.getApplicationContext();
        TemplatePlan plan = TemplatePlan.of(item.spec, new HashMap<>(fills), new HashMap<>(typed),
                raw -> TemplateLibrary.words(app, raw));
        TemplateCopier.Home home = TemplateLibrary.homeOf(c, item);
        String name = TemplateLibrary.words(c, item.spec.name);
        JoyToast.makeText(app, R.string.template_making, Toast.LENGTH_SHORT).show();
        WORK.execute(() -> {
            String id = null;
            try {
                id = TemplateMaker.make(app, plan, home, name);
            } catch (Throwable e) {
                FLog.e(LOG, "template project not made", e);
            }
            final String made = id;
            MAIN.post(() -> {
                making = false;
                if (made == null) {
                    JoyToast.error(app, R.string.template_make_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                Activity a = getActivity();
                if (a != null && !a.isFinishing()) {
                    a.startActivity(new Intent(a, FaditorEditorActivity.class)
                            .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, made));
                }
                if (isAdded()) dismissAllowingStateLoss();
            });
        });
    }

    // ── pictures for the previews ──────────────────────────────────────────

    @Nullable
    private static Bitmap standIn(@NonNull TemplateCopier.Home home, @NonNull String rel, int target) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = home.open(rel)) { BitmapFactory.decodeStream(in, null, o); }
            o.inSampleSize = sample(o.outWidth, o.outHeight, target);
            o.inJustDecodeBounds = false;
            try (InputStream in = home.open(rel)) { return BitmapFactory.decodeStream(in, null, o); }
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    private static Bitmap frameOf(@NonNull Context app, @NonNull TemplatePlan.Fill f, int target) {
        Uri u = Uri.parse(f.uri);
        if (f.picture) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (InputStream in = app.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
                o.inSampleSize = sample(o.outWidth, o.outHeight, target);
                o.inJustDecodeBounds = false;
                try (InputStream in = app.getContentResolver().openInputStream(u)) { return BitmapFactory.decodeStream(in, null, o); }
            } catch (Exception e) {
                return null;
            }
        }
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(app, u);
            Bitmap b = r.getFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (b == null) return null;
            float s = target / (float) Math.max(b.getWidth(), b.getHeight());
            return s < 1f ? Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * s), Math.round(b.getHeight() * s), true) : b;
        } catch (Exception e) {
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private static int sample(int w, int h, int target) {
        int s = 1;
        while (w / (s * 2) >= target && h / (s * 2) >= target) s *= 2;
        return s;
    }

    /** A built-in VisLab look's palette (its own colours), or null. */
    @Nullable
    private static int[] lookColours(@NonNull Context app, @NonNull String look) {
        try (InputStream in = app.getAssets().open("vislab/scenes/" + look + ".vis.json")) {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int k;
            while ((k = in.read(buf)) > 0) all.write(buf, 0, k);
            JsonElement p = JsonParser.parseString(new String(all.toByteArray(), java.nio.charset.StandardCharsets.UTF_8))
                    .getAsJsonObject().get("palette");
            if (p == null || !p.isJsonArray()) return null;
            JsonArray a = p.getAsJsonArray();
            int[] out = new int[a.size()];
            for (int i = 0; i < out.length; i++) out[i] = android.graphics.Color.parseColor(a.get(i).getAsString());
            return out.length > 0 ? out : null;
        } catch (Exception e) {
            return null;
        }
    }
}
