package com.fadcam.ui.faditor.tools;

import android.content.Context;

import androidx.annotation.NonNull;

/** The one drawer-place button's icon and words for each {@link DrawerSpot}. */
public final class DrawerSpotLook {

    private DrawerSpotLook() {}

    /** The button's icon: where the drawer is now. {@code dropsFromTop}: Studio's drawer drops from the top. */
    public static int icon(@NonNull DrawerSpot s, boolean dropsFromTop) {
        if (s == DrawerSpot.DESK) return com.fadcam.R.drawable.ic_drawer_desk_24;
        if (s == DrawerSpot.COLUMN) return com.fadcam.R.drawable.ic_drawer_column_24;
        return dropsFromTop ? com.fadcam.R.drawable.ic_drawer_drop_top_24 : com.fadcam.R.drawable.ic_drawer_drop_bottom_24;
    }

    /** The button's name and hover label: where it is, and where a tap puts it. */
    @NonNull
    public static String label(@NonNull DrawerSpot s, @NonNull Context c, boolean dropsFromTop) {
        int id;
        if (s == DrawerSpot.DESK) id = com.fadcam.R.string.drawer_spot_desk;
        else if (s == DrawerSpot.COLUMN) id = dropsFromTop ? com.fadcam.R.string.drawer_spot_column_top : com.fadcam.R.string.drawer_spot_column_bottom;
        else id = dropsFromTop ? com.fadcam.R.string.drawer_spot_drop_top : com.fadcam.R.string.drawer_spot_drop_bottom;
        return c.getString(id);
    }
}
