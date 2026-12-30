package com.fadcam.ui.faditor.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The user's AI API key, encrypted at rest.
 *
 * <p>Stored as AES-256-GCM ciphertext; the wrapping key lives in the Android Keystore and never
 * leaves it (same scheme as the removed cloud key manager). Before this the key sat
 * in plain preferences, readable by anything that could read the app's files.</p>
 *
 * <p>A key saved by an older build is moved in when the app starts and the plain copy deleted. A key
 * this phone cannot encrypt is not kept at all: the person is told and asked for it again. If the
 * Keystore key is gone (data kept across an uninstall, a restored phone), the ciphertext can't be
 * read: it is dropped and the user is asked for the key again, which beats a crash or a wrong key.</p>
 */
public final class AiKey {

    private static final String TAG = "AiKey";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "joy_ai_api_key_wrap";
    private static final String PREFS = "JoyAiSecrets";
    private static final String BLOB = "api_key_enc";     // Base64 of iv || ciphertext+tag
    /** Where older builds kept the key in plain text. */
    private static final String LEGACY = "ai_api_key";
    /** Set while the person is still to be told that a key was not kept. */
    private static final String OWED = "key_not_kept";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private AiKey() {}

    /**
     * A key as the services need it: no spaces or line breaks anywhere. Keys never contain them, but
     * a key copied out of a chat or an email arrives wrapped — the owner's OpenAI key had a line
     * break in the middle (Note 9, 2026-10-15), and the HTTP library refused the header and took
     * the app down with it.
     */
    @NonNull
    public static String clean(@NonNull String key) {
        return key.replaceAll("\\s+", "");
    }

    /** The saved key, or "" when none. */
    @NonNull
    public static synchronized String get(@NonNull Context context) {
        return AiService.hasStandIn() ? "" : clean(rawGet(context));
    }

    @NonNull
    private static String rawGet(@NonNull Context context) {
        return AiKeyRules.get(shelf(context), LOCK);
    }

    /**
     * Save {@code key}; empty clears it. False when this phone could not lock it away: it is then not kept at all, and
     * {@link #takeNotKept} says so once, for the screen to tell the person.
     */
    public static synchronized boolean set(@NonNull Context context, @NonNull String key) {
        if (AiService.hasStandIn()) return true;
        return AiKeyRules.set(shelf(context), LOCK, clean(key));
    }

    /** When the app starts, off the main thread: a key an earlier build left unlocked is locked away or removed. */
    public static synchronized void onStart(@NonNull Context context) {
        try {
            AiKeyRules.tidy(shelf(context), LOCK);
        } catch (RuntimeException e) {
            FLog.w(TAG, "The saved AI key could not be looked at on start", e);
        }
    }

    /** True once after a key could not be kept: the screen then tells the person and asks for it again. */
    public static synchronized boolean takeNotKept(@NonNull Context context) {
        return AiKeyRules.takeOwed(shelf(context));
    }

    private static final AiKeyRules.Lock LOCK = new AiKeyRules.Lock() {
        @Override public String seal(String key) { return AiKey.seal(key); }
        @Override public String open(String blob) { return AiKey.open(blob); }
    };

    private static AiKeyRules.Shelf shelf(Context context) {
        final SharedPreferences sealed = prefs(context);
        final SharedPreferences legacy = SharedPreferencesManager.getInstance(context).sharedPreferences;
        return new AiKeyRules.Shelf() {
            @Override public String sealed() { return sealed.getString(BLOB, null); }
            @Override public void keepSealed(String blob) {
                if (blob == null) sealed.edit().remove(BLOB).apply();
                else sealed.edit().putString(BLOB, blob).apply();
            }
            @Override public String plain() { return legacy.getString(LEGACY, null); }
            @Override public void dropPlain() { legacy.edit().remove(LEGACY).apply(); }
            @Override public boolean owesTelling() { return sealed.getBoolean(OWED, false); }
            @Override public void oweTelling(boolean owed) { sealed.edit().putBoolean(OWED, owed).apply(); }
        };
    }

    /** {@code key} encrypted with the same Keystore key, for a saved account; null if it can't be. */
    static synchronized String seal(@NonNull String key) {
        if (key.isEmpty()) return "";
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, wrapKey());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(key.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array(),
                    Base64.NO_WRAP);
        } catch (Exception e) {
            FLog.w(TAG, "Keystore unavailable; saved account key not kept", e);
            return null;
        }
    }

    /** A {@link #seal}ed key, or "" when it can't be read on this install. */
    @NonNull
    static synchronized String open(String blob) {
        if (blob == null || blob.isEmpty()) return "";
        try {
            byte[] all = Base64.decode(blob, Base64.NO_WRAP);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, wrapKey(), new GCMParameterSpec(TAG_BITS, all, 0, IV_LEN));
            return new String(c.doFinal(all, IV_LEN, all.length - IV_LEN), StandardCharsets.UTF_8);
        } catch (Exception e) {
            FLog.w(TAG, "Saved account key can't be read on this install", e);
            return "";
        }
    }

    private static SecretKey wrapKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        gen.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return gen.generateKey();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
