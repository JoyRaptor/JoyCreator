package com.fadcam.ui.library;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

/**
 * DOC-1w: a link tapped on a document in another room (JoyBrush's document board, Studio's document drawer). Nothing of its
 * own shows but the offer to start a note that is not there; the note opens over the room, and Back returns to it.
 * JoyBrush names this screen by its class name: keep it.
 */
public final class DocLinkActivity extends AppCompatActivity {

    /** The document the link stands in, and the link as written. */
    public static final String EXTRA_PATH = "doc_path", EXTRA_LINK = "doc_link";

    @NonNull
    public static Intent intent(@NonNull Context c, @NonNull String rel, @NonNull String link) {
        return new Intent(c, DocLinkActivity.class).putExtra(EXTRA_PATH, rel).putExtra(EXTRA_LINK, link);
    }

    @Override
    protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        String rel = getIntent().getStringExtra(EXTRA_PATH), link = getIntent().getStringExtra(EXTRA_LINK);
        if (link == null) { finish(); return; }
        new DocLinks(this, rel == null ? "" : rel, words -> false, true).follow(link);   // a heading here was looked for by the room
    }
}
