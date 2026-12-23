package com.fadcam.debug;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** DEBUG BUILDS ONLY (DUMP-1a): see {@link ViewTreeDump}. Extra "out" = file name (letters, digits, _ . -, ending .xml);
 * "all" = every window of the app, the one in front last (sheets, menus and pop-ups are windows of their own). */
public class ViewTreeDumpReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String out = intent.getStringExtra("out");
        setResultData(ViewTreeDump.dumpTo(context, out == null ? "view-tree.xml" : out, intent.getBooleanExtra("all", false)));
    }
}
