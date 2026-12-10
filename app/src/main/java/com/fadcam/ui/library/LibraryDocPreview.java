package com.fadcam.ui.library;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.LruCache;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.Studio;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * DOC-1c: a document's Library tile is its words, not a picture: the title (first heading, else the file name) and the
 * first lines, Markdown marks taken out ({@link DocText#preview}). Only the first few kilobytes are read, off the main
 * thread, and kept in a small memory cache keyed by the file's link, time and size.
 */
final class LibraryDocPreview {

    private LibraryDocPreview() {}

    private static final int LINES = 8;
    private static final LruCache<String, DocText.Preview> CACHE = new LruCache<>(96);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** True for a .md or .txt with a readable link. */
    static boolean applies(@NonNull LibraryItem it) {
        if (it.uri == null || it.uri.isEmpty()) return false;
        if (it.fileKind != null && it.fileKind != FileKind.DOCUMENT) return false;
        String n = it.fileName != null ? it.fileName : it.folderPath;
        return DocText.isDoc(n);
    }

    /**
     * Fill {@code page} with the document's words, or hide it (and leave the kind's glyph) for anything else. Safe
     * on a recycled card: a late read for a card that moved on to another item is dropped.
     */
    static void bind(@NonNull LibraryItem it, @Nullable TextView page, @NonNull TextView glyph) {
        if (page == null) return;
        if (!applies(it)) {
            page.setTag(null);
            page.setVisibility(View.GONE);
            return;
        }
        final String key = it.uri + "|" + it.modified + "|" + it.size;
        page.setTag(key);
        DocText.Preview hit = CACHE.get(key);
        if (hit != null) { show(page, glyph, hit); return; }
        page.setVisibility(View.GONE);
        final Context app = page.getContext().getApplicationContext();
        final String link = it.uri;
        final String name = it.fileName != null ? it.fileName : it.folderPath;
        JoyFolderHome.io().execute(() -> {
            DocText.Preview p = read(app, link, name);
            if (p == null) return;
            CACHE.put(key, p);
            MAIN.post(() -> {
                if (key.equals(page.getTag())) show(page, glyph, p);
            });
        });
    }

    @Nullable
    private static DocText.Preview read(@NonNull Context c, @NonNull String link, @Nullable String name) {
        try (InputStream in = c.getContentResolver().openInputStream(Uri.parse(link))) {
            if (in == null) return null;
            byte[] buf = new byte[DocText.PREVIEW_BYTES];
            int got = 0, n;
            while (got < buf.length && (n = in.read(buf, got, buf.length - got)) > 0) got += n;
            String text = new String(buf, 0, got, StandardCharsets.UTF_8);
            // a character cut in half at the end of the read is not shown as a box
            while (!text.isEmpty() && text.charAt(text.length() - 1) == '�') text = text.substring(0, text.length() - 1);
            return DocText.preview(text, name, LINES);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    private static void show(@NonNull TextView page, @NonNull TextView glyph, @NonNull DocText.Preview p) {
        SpannableStringBuilder sb = new SpannableStringBuilder(p.title);
        int end = sb.length();
        sb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new RelativeSizeSpan(1.25f), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(Studio.INK), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        for (String l : p.lines) sb.append('\n').append(l);
        page.setText(sb);
        page.setVisibility(View.VISIBLE);
        glyph.setVisibility(View.INVISIBLE);
    }
}
