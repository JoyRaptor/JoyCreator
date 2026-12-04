package com.fadcam.ui.faditor.tools;

import java.util.ArrayList;
import java.util.List;

/** The rows of one drawer tab, re-read together when an edit in one of them changes what another shows. */
public final class RowRefreshers {
    private final List<Runnable> rows = new ArrayList<>();

    public void add(Runnable row) { rows.add(row); }

    public void all() {
        for (Runnable r : rows) r.run();
    }
}
