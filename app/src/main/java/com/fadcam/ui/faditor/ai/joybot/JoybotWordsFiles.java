package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * P074 slice 2: reads Joybot's words for the language he talks now ({@link JoybotLanguage#resolved}) from
 * {@code assets/joybot/words/<tag>.json}; English (the words in the code) when there is no file. The last language
 * read is kept, so the chat's greeting and the no-internet message cost one small read per language change.
 */
public final class JoybotWordsFiles {
    private JoybotWordsFiles() {}

    private static String cachedTag;
    private static JoybotWords cached;

    @NonNull
    public static synchronized JoybotWords now(@NonNull Context c) {
        String tag = JoybotLanguage.resolved(c);
        if (tag.equals(cachedTag) && cached != null) return cached;
        JoybotWords w = "en".equals(tag) ? JoybotWords.english() : JoybotWords.parse(read(c, "joybot/words/" + tag + ".json"),
                read(c, "joybot/help/" + tag + ".json"));
        cachedTag = tag;
        cached = w;
        return w;
    }

    private static String read(@NonNull Context c, @NonNull String path) {
        try (InputStream in = c.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
