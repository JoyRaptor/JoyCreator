package cc.joycreator.files;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * How a room lets the person choose files (FILES-1). Both intents answer the way Android's own
 * picker does: {@code content://} addresses in {@code getData()} and in the clip list, in the
 * order they were chosen, so a room launches either with the launcher it already has.
 */
public final class FilePick {

    static final String EXTRA_MANY = "cc.joycreator.files.MANY";

    private FilePick() {}

    /**
     * Our own chooser, with stills of the films and Android's picker one tap away. Today it is
     * built for films; any other kinds get Android's picker until their screen exists.
     *
     * @param kinds the explorer's words: {@code video}, {@code picture}, {@code music}; none means every kind
     * @param many  whether several may be chosen
     */
    @NonNull public static Intent intent(@NonNull Context context, @Nullable String[] kinds, boolean many) {
        List<String> asked = FilePickRules.kinds(kinds);
        if (asked.size() == 1 && asked.get(0).equals(FilePickRules.VIDEO)) {
            return new Intent(context, FilePickActivity.class).putExtra(EXTRA_MANY, many);
        }
        return system(kinds, many);
    }

    /** Android's own picker for these kinds, with the right to open what is chosen again after a restart. */
    @NonNull public static Intent system(@Nullable String[] kinds, boolean many) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType(FilePickRules.systemType(kinds));
        String[] mimes = FilePickRules.mimes(kinds);
        if (mimes.length > 1) intent.putExtra(Intent.EXTRA_MIME_TYPES, mimes);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (many) intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        return intent;
    }
}
