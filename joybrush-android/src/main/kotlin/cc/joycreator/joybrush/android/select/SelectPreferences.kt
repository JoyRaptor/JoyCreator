package cc.joycreator.joybrush.android.select

import android.content.Context

/** K18: the finger choice survives reopening the app; the Paint shelf default belongs to the activity. */
class SelectPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("joybrush_select", Context.MODE_PRIVATE)

    var fingerSelects: Boolean
        get() = preferences.getBoolean("finger_selects", false)
        set(value) { preferences.edit().putBoolean("finger_selects", value).apply() }

    var pickLocked: Boolean
        get() = preferences.getBoolean("pick_locked", false)
        set(value) { preferences.edit().putBoolean("pick_locked", value).putBoolean("locked_option_revealed", true).apply() }

    /** D2: reveal after encountering a lock, and never strand an existing persisted choice. */
    val lockedOptionRevealed: Boolean
        get() = preferences.getBoolean("locked_option_revealed", false) || preferences.contains("pick_locked")

    fun observeLockedLines(hasLocked: Boolean) {
        if (hasLocked && !lockedOptionRevealed)
            preferences.edit().putBoolean("locked_option_revealed", true).apply()
    }

    /** Concepts parity (12-05): a Select drag draws a box instead of a lasso. */
    var boxSelect: Boolean
        get() = preferences.getBoolean("box_select", false)
        set(value) { preferences.edit().putBoolean("box_select", value).apply() }

    /** DAY-9: a tap selects by colour. */
    var tapPicksColour: Boolean
        get() = preferences.getBoolean("tap_picks_colour", false)
        set(value) { preferences.edit().putBoolean("tap_picks_colour", value).apply() }

    /** DAY-1: a tap on a picture picks it up. Off: a tap finds only lines. */
    var tapPicksPictures: Boolean
        get() = preferences.getBoolean("tap_picks_pictures", true)
        set(value) { preferences.edit().putBoolean("tap_picks_pictures", value).apply() }

    /** DAY-1: a picture's row leads with colour, distort and bend. Off: fill and the flips, as any paint. */
    var pictureRow: Boolean
        get() = preferences.getBoolean("picture_row", true)
        set(value) { preferences.edit().putBoolean("picture_row", value).apply() }

    /** DAY-1: Duplicate puts a whole picture's copy on a layer of its own. Off: on the same layer. */
    var copyOnNewLayer: Boolean
        get() = preferences.getBoolean("copy_on_new_layer", true)
        set(value) { preferences.edit().putBoolean("copy_on_new_layer", value).apply() }

    var dimRest: Boolean
        get() = preferences.getBoolean("dim_rest", true)
        set(value) { preferences.edit().putBoolean("dim_rest", value).apply() }
}
