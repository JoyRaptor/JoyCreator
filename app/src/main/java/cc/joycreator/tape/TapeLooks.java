package cc.joycreator.tape;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

/**
 * Whose tape settings hold where (the owner, 12-31).
 *
 * <p>A project keeps its own ({@link Timeline#getTapeLook()}). One without its own, made before there were any, shows what was saved
 * for all of them until then ({@link TapeWaveformStyle#loadFrom}); that is never written again, so such a project stays as it is
 * whatever is chosen for new ones. A new project starts with the person's {@link TapeDefault}, if there is one.</p>
 */
public final class TapeLooks {
    /** The project that is open, for the small tapes in its drawers. */
    @Nullable private static volatile String open;

    private TapeLooks() {}

    /** Fills {@code s} with the settings that hold in a project that keeps {@code look}, or none. */
    public static void fill(@NonNull Context c, @Nullable String look, @NonNull TapeWaveformStyle s) {
        TapeWaveformStyle all = new TapeWaveformStyle();
        all.loadFrom(store(c));
        if (look != null) TapeLook.read(look, all);
        TapeLook.copy(all, s);
    }

    /** The settings that hold in the project that is open. */
    public static void fillOpen(@NonNull Context c, @NonNull TapeWaveformStyle s) { fill(c, open, s); }

    public static void opened(@Nullable String look) { open = look; }

    public static void setReadAtOnce(@NonNull Context c, boolean on) { TapeWaveformStyle.saveReadAtOnce(store(c), on); }

    private static SharedPreferences store(Context c) { return PreferenceManager.getDefaultSharedPreferences(c); }
}
