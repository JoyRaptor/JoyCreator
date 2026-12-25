package com.fadcam.ui.faditor.doc;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.doc.DocLookShelf;
import com.fadcam.doc.DocPage;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.ui.faditor.ObjectMenuSheet;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.KeyableSpan;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.tools.PipDrawerTabs;

import cc.joycreator.webpage.WebPageFile;
import cc.joycreator.webpage.WebPageGlide;
import cc.joycreator.webpage.WebPagePicker;
import cc.joycreator.webpage.WebPageStrips;

import java.util.ArrayList;
import java.util.List;

/**
 * DOC-1j/k/s: the two tabs a Studio document object adds to the shared object drawer.
 * <ul>
 *   <li><b>Document</b>: which file (change it, or edit its words), the look (all five, Clean dark first, then any theme
 *       file in Supplies/Looks), page background on or off, text size, and the three keyed values with the house ‹◆›
 *       control: Progress (how far down the page; two keys = two scroll positions), Zoom and Aspect;</li>
 *   <li><b>Outline</b>: the document's headings; a tap puts a Progress key at the playhead that brings that heading to the
 *       window's top (the owner's: jump there for long documents, then fine-tune the key).</li>
 * </ul>
 * Every change is one undo step through the host (a snapshot of the document before and after).
 */
public final class DocDrawerTabs {

    /** What the tabs need from the editor. */
    public interface Host {
        long playheadMs();
        void seek(long timelineMs);
        /** The document or its keys changed: redraw the preview and the timeline, schedule a save. */
        void changed();
        void recordUndo(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo);
        /** Choose another document from the folder; {@code done} gets its path. */
        void pickDocument(@Nullable String current, @NonNull java.util.function.Consumer<String> done);
        /** Open the document's words in the editor. */
        void editWords(@NonNull String rel);
        /** Follow a link written in the document (a note, a web page). */
        void openLink(@NonNull String rel, @NonNull String link);
        /** The editor's document pages (laid out off the main thread). */
        @NonNull DocPages pages();
    }

    private static final long ON_KEY_MS = 66;   // as Studio's own keyed rows

    private final Context c;
    private final TextOverlayItem item;
    private final DocObject doc;
    private final Host host;
    private final List<Runnable> refresh = new ArrayList<>();

    private DocDrawerTabs(@NonNull Context c, @NonNull TextOverlayItem item, @NonNull Host host) {
        this.c = c;
        this.item = item;
        this.doc = item.getDocObject();
        this.host = host;
    }

    // ------------------------------------------------------------------ Document tab

    @NonNull
    public static View documentTab(@NonNull Context c, @NonNull TextOverlayItem item, @NonNull Host host) {
        return new DocDrawerTabs(c, item, host).buildDocument();
    }

    @NonNull
    private View buildDocument() {
        if (doc.web) return buildWebPage();
        LinearLayout v = column();

        // the file, and the two things to do with it
        LinearLayout fileRow = ObjectDrawer.Kit.row(c);
        TextView name = ObjectDrawer.Kit.value(c, 0);
        name.setGravity(Gravity.START);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        fileRow.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView change = ObjectDrawer.Kit.chip(c, c.getString(R.string.doc_studio_change));
        ObjectDrawer.Kit.describe(change, c.getString(R.string.doc_studio_change_tip));
        change.setOnClickListener(x -> host.pickDocument(doc.rel, rel -> {
            if (rel == null || rel.equals(doc.rel)) return;
            DocObject before = doc.copy();
            doc.rel = rel;
            commit(c.getString(R.string.doc_studio_undo_file), before);
        }));
        fileRow.addView(change, ObjectDrawer.Kit.chipLp(c));
        TextView edit = ObjectDrawer.Kit.chip(c, c.getString(R.string.doc_studio_edit));
        ObjectDrawer.Kit.describe(edit, c.getString(R.string.doc_studio_edit_tip));
        edit.setOnClickListener(x -> host.editWords(doc.rel));
        fileRow.addView(edit, ObjectDrawer.Kit.chipLp(c));
        v.addView(fileRow);
        refresh.add(() -> {
            String file = Placement.nameOf(doc.rel);
            name.setText(file);
            name.setVisibility(file.equals(item.getName()) ? View.GONE : View.VISIBLE);      // the drawer's title already says it
        });

        // the look: the five at once, then any theme files from the folder
        v.addView(ObjectDrawer.Kit.sectionLabel(c, c.getString(R.string.doc_studio_look)));
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(c);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(chips);
        v.addView(scroll);
        fillLooks(chips, DocLookShelf.builtIn());
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            List<DocLookShelf.Item> all;
            try {
                all = DocLookShelf.all(app, true);
            } catch (RuntimeException e) {
                return;
            }
            main.post(() -> {
                if (chips.isAttachedToWindow() && all.size() > chips.getChildCount()) fillLooks(chips, all);
            });
        });

        // DOC-1m: the TextLab look the title and part headings wear (each drawn once as a still picture)
        v.addView(ObjectDrawer.Kit.sectionLabel(c, c.getString(R.string.doc_studio_heading_look)));
        cc.joycreator.textlab.LookChipRow heads = new cc.joycreator.textlab.LookChipRow(c);
        ObjectDrawer.Kit.describe(heads, c.getString(R.string.doc_studio_heading_look_tip));
        v.addView(heads, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        refresh.add(cc.joycreator.textlab.DocHeadingLookRow.build(c, heads, () -> doc.headingLook, look -> {
            DocObject before = doc.copy();
            doc.headingLook = look;
            commit(c.getString(R.string.doc_studio_undo_heading_look), before);
        }));

        // page background (a tick box: on or off)
        CheckBox bg = new CheckBox(c);
        bg.setText(R.string.doc_studio_background);
        ObjectDrawer.Kit.styleCheck(bg);
        ObjectDrawer.Kit.describe(bg, c.getString(R.string.doc_studio_background_tip));
        bg.setOnClickListener(x -> {
            DocObject before = doc.copy();
            doc.background = bg.isChecked();
            commit(c.getString(R.string.doc_studio_undo_background), before);
        });
        v.addView(bg);
        refresh.add(() -> bg.setChecked(doc.background));

        // DOC-1m: what stands behind the words: the page's own colour, or a VisLab look moving with the sound
        v.addView(ObjectDrawer.Kit.sectionLabel(c, c.getString(R.string.doc_studio_vis_back)));
        refresh.add(DocVisLookRow.build(c, v, () -> doc.visLook, id -> {
            if (id == null ? doc.visLook == null : id.equals(doc.visLook)) return;
            DocObject before = doc.copy();
            doc.visLook = id;
            commit(c.getString(R.string.doc_studio_undo_vis_back), before);
        }));

        // text size (lays the page out again, so it does not key)
        refresh.add(PipDrawerTabs.addPropRow(c, v, ObjectMenuSheet.Prop.staticProp("doc_text",
                c.getString(R.string.doc_studio_text), DocObject.MIN_TEXT, DocObject.MAX_TEXT,
                x -> Math.round(x * 100f) + "%", ms -> doc.textSize,
                (x, ms) -> { doc.setTextSize(x); host.changed(); }), rowHost));

        windowRows(v);
        return v;
    }

    /** The keyed window: Scroll, Zoom and Aspect; the tab's last rows. */
    private void windowRows(@NonNull LinearLayout v) {
        v.addView(ObjectDrawer.Kit.sectionLabel(c, c.getString(R.string.doc_studio_window)));
        refresh.add(PipDrawerTabs.addPropRow(c, v, keyedProp(DocObject.PROGRESS, c.getString(R.string.doc_studio_progress),
                x -> Math.round(x * 100f) + "%"), rowHost));
        refresh.add(PipDrawerTabs.addPropRow(c, v, keyedProp(DocObject.ZOOM, c.getString(R.string.doc_studio_zoom),
                x -> Math.round(x * 100f) + "%"), rowHost));
        refresh.add(PipDrawerTabs.addPropRow(c, v, keyedProp(DocObject.ASPECT, c.getString(R.string.doc_studio_aspect),
                x -> String.format(java.util.Locale.US, "%.2f", x)), rowHost));
        v.addView(ObjectDrawer.Kit.note(c, c.getString(R.string.doc_studio_progress_note)));

        v.setTag(R.id.faditor_tag_row_refresh, (Runnable) this::refreshAll);
        refreshAll();
    }

    // ------------------------------------------------------------------ a saved web page (P120)

    /** Where it is from and its credit, the sentences marked, and the keyed window. The page's look is the site's own. */
    @NonNull
    private View buildWebPage() {
        LinearLayout v = column();
        LinearLayout top = new LinearLayout(c), marks = new LinearLayout(c);
        top.setOrientation(LinearLayout.VERTICAL);
        marks.setOrientation(LinearLayout.VERTICAL);
        v.addView(top);
        v.addView(marks);
        host.pages().loadAsync(doc, page -> {
            if (page == null || !(page.strips instanceof WebPageStrips)) {      // the page on the film says why
                top.addView(ObjectDrawer.Kit.note(c, c.getString(R.string.web_page_damaged)));
                return;
            }
            WebPageFile f = ((WebPageStrips) page.strips).file;
            top.addView(ObjectDrawer.Kit.sectionLabel(c, f.title));
            top.addView(ObjectDrawer.Kit.note(c, c.getString(R.string.web_page_from, f.site(),
                    android.text.format.DateFormat.getMediumDateFormat(c).format(new java.util.Date(f.savedAt)))));
            if (f.cut) top.addView(ObjectDrawer.Kit.note(c, c.getString(R.string.web_page_cut)));
            LinearLayout row = ObjectDrawer.Kit.row(c);
            row.addView(webChip(R.string.web_page_choose, c.getString(R.string.web_page_choose_tip), () -> WebPagePicker.show(c, f, lastMark(), n -> {
                DocObject before = doc.copy();
                long ph = inItem();
                WebPageGlide.to(doc, page.layout, f, n, local(ph));
                commit(c.getString(R.string.web_page_undo_glide), before);
            })), ObjectDrawer.Kit.chipLp(c));
            row.addView(webChip(R.string.web_page_copy_credit, c.getString(R.string.web_page_copy_credit_tip), () -> copy(f.title + "\n" + f.site())), ObjectDrawer.Kit.chipLp(c));
            row.addView(webChip(R.string.web_page_copy_link, c.getString(R.string.web_page_copy_link_tip), () -> copy(f.link)), ObjectDrawer.Kit.chipLp(c));
            HorizontalScrollView wide = new HorizontalScrollView(c);
            wide.setHorizontalScrollBarEnabled(false);
            wide.addView(row);
            top.addView(wide);
            Runnable list = () -> fillMarks(marks, f);
            refresh.add(list);
            list.run();
        });
        windowRows(v);
        return v;
    }

    @NonNull
    private TextView webChip(int words, @NonNull String tip, @NonNull Runnable tap) {
        TextView t = ObjectDrawer.Kit.chip(c, c.getString(words));
        ObjectDrawer.Kit.describe(t, tip);
        t.setOnClickListener(x -> tap.run());
        return t;
    }

    private void copy(@NonNull String words) {
        c.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("", words));
        com.fadcam.ui.dialogkit.JoyToast.done(c, R.string.web_page_copied, com.fadcam.ui.dialogkit.JoyToast.LENGTH_SHORT).show();
    }

    /** The sentence marked last before the playhead, or -1. */
    private int lastMark() {
        Keyframe k = owner(doc.keys().get(DocObject.MARK), local(host.playheadMs()));
        return k == null ? -1 : Math.round(k.value);
    }

    private void fillMarks(@NonNull LinearLayout rows, @NonNull WebPageFile f) {
        rows.removeAllViews();
        KeyframeTrack tr = doc.keys().get(DocObject.MARK);
        if (tr == null || tr.isEmpty()) return;
        rows.addView(ObjectDrawer.Kit.sectionLabel(c, c.getString(R.string.web_page_marks)));
        for (Keyframe k : new ArrayList<>(tr.keyframes)) {
            int n = Math.round(k.value);
            if (f.sentence(n) == null) continue;
            String words = f.words(n);
            LinearLayout row = ObjectDrawer.Kit.row(c);
            TextView go = ObjectDrawer.Kit.chip(c, words);
            go.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            ObjectDrawer.Kit.describe(go, c.getString(R.string.web_page_mark_go_tip, words));
            go.setOnClickListener(x -> host.seek(item.getStartMs() + k.timeMs));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMarginEnd(Math.round(6 * c.getResources().getDisplayMetrics().density));
            row.addView(go, lp);
            row.addView(webChip(R.string.web_page_mark_off, c.getString(R.string.web_page_mark_off_tip, words), () -> {
                DocObject before = doc.copy();
                WebPageGlide.unmark(doc, n);
                commit(c.getString(R.string.web_page_undo_mark_off), before);
            }), ObjectDrawer.Kit.chipLp(c));
            rows.addView(row);
        }
    }

    /** The playhead, brought to the object's start when it is outside the object. */
    private long inItem() {
        long ph = host.playheadMs();
        if (KeyableSpan.contains(item.getStartMs(), item.getEndMs(), ph)) return ph;
        host.seek(item.getStartMs());
        return item.getStartMs();
    }

    private void fillLooks(@NonNull LinearLayout chips, @NonNull List<DocLookShelf.Item> looks) {
        chips.removeAllViews();
        for (DocLookShelf.Item it : looks) {
            TextView chip = ObjectDrawer.Kit.chip(c, it.name);
            ObjectDrawer.Kit.describe(chip, c.getString(R.string.doc_studio_look_tip, it.name));
            com.fadcam.doc.DocLookMark.on(chip, it.look);
            chip.setTag(it.key);
            chip.setOnClickListener(x -> {
                if (it.key.equals(doc.lookKey)) return;
                DocObject before = doc.copy();
                doc.lookKey = it.key;
                commit(c.getString(R.string.doc_studio_undo_look), before);
            });
            chips.addView(chip, ObjectDrawer.Kit.chipLp(c));
        }
        Runnable lit = () -> {
            for (int i = 0; i < chips.getChildCount(); i++) {
                View ch = chips.getChildAt(i);
                if (ch instanceof TextView) ObjectDrawer.Kit.setChipOn((TextView) ch, doc.lookKey.equals(ch.getTag()));
            }
        };
        refresh.add(lit);
        lit.run();
    }

    /** A keyed row (Progress, Zoom, Aspect): a key at the playhead once the value has keys, else the whole object. */
    @NonNull
    private ObjectMenuSheet.Prop keyedProp(@NonNull String key, @NonNull String label, @NonNull ObjectMenuSheet.ValueFormat fmt) {
        ObjectMenuSheet.Getter get = ms -> doc.at(key, local(ms));
        return new ObjectMenuSheet.Prop(key, label, DocObject.minOf(key), DocObject.maxOf(key), fmt, get,
                (x, ms) -> {
                    place(key);
                    doc.setAt(key, local(ms), x);
                    host.changed();
                },
                ms -> nearKey(doc.keys().get(key), local(ms)) != null,
                () -> {
                    DocObject before = doc.copy();
                    long ph = host.playheadMs();
                    place(key);
                    doc.keyAt(key, local(ph), get.at(ph));
                    commit(c.getString(R.string.studio_label_add_keyframe), before);
                },
                () -> jump(times(doc.keys().get(key)), false),
                () -> jump(times(doc.keys().get(key)), true),
                () -> {
                    Long at = nearKey(doc.keys().get(key), local(host.playheadMs()));
                    if (at == null) return;
                    DocObject before = doc.copy();
                    doc.keys().removeKey(key, at);
                    commit(c.getString(R.string.studio_label_delete_keyframe), before);
                },
                () -> doc.hasKeys(key),
                ms -> {
                    Keyframe owner = owner(doc.keys().get(key), local(ms));
                    return owner != null ? owner.easing : null;
                },
                (e, ms) -> {
                    Keyframe owner = owner(doc.keys().get(key), local(ms));
                    if (owner == null) return;
                    DocObject before = doc.copy();
                    owner.easing = e;
                    commit(c.getString(R.string.studio_label_ease_curve), before);
                })
                .withSpan(ms -> KeyableSpan.contains(item.getStartMs(), item.getEndMs(), ms));
    }

    // ------------------------------------------------------------------ Outline tab

    @NonNull
    public static View outlineTab(@NonNull Context c, @NonNull TextOverlayItem item, @NonNull Host host) {
        return new DocDrawerTabs(c, item, host).buildOutline();
    }

    @NonNull
    private View buildOutline() {
        LinearLayout v = column();
        v.addView(ObjectDrawer.Kit.note(c, c.getString(R.string.doc_studio_outline_note)));
        LinearLayout rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        v.addView(rows);
        v.setTag(R.id.faditor_tag_row_refresh, (Runnable) this::refreshAll);
        DocPage known = host.pages().cached(doc);
        if (known != null) {   // the page on the film is laid out already: the folder's one thread may be busy for long
            fillOutline(rows, known);
            return v;
        }
        TextView wait = ObjectDrawer.Kit.note(c, c.getString(R.string.doc_studio_outline_reading));
        rows.addView(wait);
        DocObject snap = doc.copy();
        host.pages().loadAsync(snap, page -> {
            if (!rows.isAttachedToWindow() && rows.getParent() == null) return;
            rows.removeAllViews();
            if (page == null) {
                rows.addView(ObjectDrawer.Kit.note(c, c.getString(R.string.doc_studio_outline_missing)));
                return;
            }
            fillOutline(rows, page);
        });
        return v;
    }

    private void fillOutline(@NonNull LinearLayout rows, @NonNull DocPage page) {
        long ph = host.playheadMs();
        float viewH = DocWindow.viewHeight(page.layout, doc.at(DocObject.ZOOM, local(ph)), doc.at(DocObject.ASPECT, local(ph)));
        List<DocScroll.OutlineEntry> outline = DocScroll.outline(page.layout, viewH);
        if (outline.isEmpty()) {
            rows.addView(ObjectDrawer.Kit.note(c, c.getString(doc.web ? R.string.web_page_no_headings : R.string.doc_studio_outline_none)));
            fillLinks(rows, page, outline);
            return;
        }
        final float d = c.getResources().getDisplayMetrics().density;
        List<TextView> views = new ArrayList<>();
        for (int i = 0; i < outline.size(); i++) {
            DocScroll.OutlineEntry e = outline.get(i);
            TextView t = ObjectDrawer.Kit.chip(c, e.title);
            t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            ObjectDrawer.Kit.describe(t, c.getString(R.string.doc_studio_outline_tip, e.title));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginStart(Math.round((Math.max(1, e.level) - 1) * 14 * d));
            lp.topMargin = Math.round(4 * d);
            final float progress = e.progress;
            t.setOnClickListener(x -> jumpTo(page, progress));
            rows.addView(t, lp);
            views.add(t);
        }
        // the heading the window is on at the playhead stays lit
        Runnable lit = () -> {
            long now = host.playheadMs();
            float vh = DocWindow.viewHeight(page.layout, doc.at(DocObject.ZOOM, local(now)), doc.at(DocObject.ASPECT, local(now)));
            float y = doc.scrollOn(page.layout, vh, local(now));
            int on = DocScroll.headingAt(page.layout, y + 1f);
            for (int i = 0; i < views.size(); i++) ObjectDrawer.Kit.setChipOn(views.get(i), i == on);
        };
        refresh.add(lit);
        lit.run();
        fillLinks(rows, page, outline);
    }

    /** DOC-1w: the page is a picture on the film, so a finger there moves it; its links are listed here instead. */
    private void fillLinks(@NonNull LinearLayout rows, @NonNull DocPage page, @NonNull List<DocScroll.OutlineEntry> outline) {
        List<com.fadcam.markdoc.DocHit.Link> links;
        synchronized (page.measurer) {
            links = com.fadcam.markdoc.DocHit.links(page.layout, page.measurer);
        }
        if (links.isEmpty()) return;
        rows.addView(ObjectDrawer.Kit.sectionLabel(c, c.getString(R.string.doc_studio_links)));
        final int gap = Math.round(4 * c.getResources().getDisplayMetrics().density);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (com.fadcam.markdoc.DocHit.Link l : links) {
            if (!seen.add(l.words + "\n" + l.target)) continue;
            TextView t = ObjectDrawer.Kit.chip(c, l.words);
            t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            ObjectDrawer.Kit.describe(t, c.getString(R.string.doc_studio_link_tip, l.words));
            t.setOnClickListener(x -> {
                com.fadcam.joyfolder.DocLink to = com.fadcam.joyfolder.DocLink.of(l.target);
                if (to.kind == com.fadcam.joyfolder.DocLink.Kind.HEADING) {
                    for (DocScroll.OutlineEntry e : outline) {
                        if (com.fadcam.joyfolder.DocLink.sameHeading(e.title, to.heading)) { jumpTo(page, e.progress); return; }
                    }
                }
                host.openLink(doc.rel, l.target);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = gap;
            rows.addView(t, lp);
        }
    }

    /** The Outline's tap: a Progress key at the playhead that brings this heading to the window's top (one undo step). */
    private void jumpTo(@NonNull DocPage page, float progress) {
        long ph = inItem();
        DocObject before = doc.copy();
        doc.placeOn(page.layout);
        doc.glideTo(local(ph), progress);
        commit(c.getString(R.string.doc_studio_undo_jump), before);
    }

    // ------------------------------------------------------------------ shared

    private final PipDrawerTabs.Host rowHost = new PipDrawerTabs.Host() {
        @Nullable private DocObject editBefore;

        @Override public long playheadMs() { return host.playheadMs(); }
        @Override public void onChanged() { host.changed(); }
        @Override public void pickColorFromPreview(@NonNull PipDrawerTabs.ColorPicked cb) { cb.onPicked(null); }
        @Override public boolean canPickColor() { return false; }
        @Override public void recordUndo(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo) {
            host.recordUndo(label, redo, undo);
        }
        @Override public void beginEdit() { editBefore = doc.copy(); }
        @Override public void endEdit(@NonNull String label) {
            if (editBefore != null) commit(label, editBefore);
            editBefore = null;
        }
    };

    /** One undo step from {@code before} to now (nothing when nothing changed). */
    private void commit(@NonNull String label, @NonNull DocObject before) {
        DocObject after = doc.copy();
        if (before.equals(after)) return;
        host.recordUndo(label, () -> restore(after), () -> restore(before));
        host.changed();
        refreshAll();
    }

    private void restore(@NonNull DocObject s) {
        doc.copyFrom(s);
        host.changed();
        refreshAll();
    }

    /** Scroll is about to be set: it is set on the page as it is laid out now, and follows its headings from here. */
    private void place(@NonNull String key) {
        if (!DocObject.PROGRESS.equals(key)) return;
        DocPage p = host.pages().cached(doc);
        if (p != null) doc.placeOn(p.layout);
    }

    private void refreshAll() {
        if (host.pages().cached(doc) == null) host.pages().loadAsync(doc, p -> { });   // ready for the next Scroll
        for (Runnable r : refresh) r.run();
    }

    @NonNull
    private LinearLayout column() {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        float d = c.getResources().getDisplayMetrics().density;
        v.setPadding(Math.round(14 * d), Math.round(4 * d), Math.round(14 * d), Math.round(10 * d));
        return v;
    }

    private long local(long timelineMs) {
        return Math.max(0L, timelineMs - item.getStartMs());
    }

    private void jump(@NonNull List<Long> keys, boolean forward) {
        long local = local(host.playheadMs());
        Long best = null;
        for (long t : keys) {
            if (forward ? t > local + ON_KEY_MS : t < local - ON_KEY_MS) {
                if (best == null || (forward ? t < best : t > best)) best = t;
            }
        }
        if (best != null) host.seek(item.getStartMs() + best);
    }

    @Nullable
    private static Long nearKey(@Nullable KeyframeTrack tr, long local) {
        if (tr == null) return null;
        for (Keyframe k : tr.keyframes) if (Math.abs(k.timeMs - local) <= ON_KEY_MS) return k.timeMs;
        return null;
    }

    @Nullable
    private static Keyframe owner(@Nullable KeyframeTrack tr, long local) {
        if (tr == null) return null;
        Keyframe owner = null;
        for (Keyframe k : tr.keyframes) {
            if (k.timeMs <= local) owner = k;
            else break;
        }
        return owner;
    }

    @NonNull
    private static List<Long> times(@Nullable KeyframeTrack tr) {
        List<Long> out = new ArrayList<>();
        if (tr != null) for (Keyframe k : tr.keyframes) out.add(k.timeMs);
        return out;
    }
}
