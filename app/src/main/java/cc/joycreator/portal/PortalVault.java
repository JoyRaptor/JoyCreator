package cc.joycreator.portal;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The engine's few secrets: one file each, sealed with a key that never leaves the Android Keystore. The folder is
 * under noBackupFilesDir, so no backup or phone-to-phone copy takes it. A secret whose key is gone reads as absent:
 * the engine then says the key is lost. Any other fault is an error, never "absent". The engine calls these.
 */
final class PortalVault {

    /** Where the sealing key lives. */
    interface Keys {
        @Nullable SecretKey find() throws GeneralSecurityException, IOException;

        SecretKey create() throws GeneralSecurityException, IOException;
    }

    private static final String CIPHER = "AES/GCM/NoPadding";

    private final File dir;
    private final Keys keys;

    PortalVault(File dir, Keys keys) {
        this.dir = dir;
        this.keys = keys;
    }

    private File file(String name) {
        StringBuilder hex = new StringBuilder();
        for (byte b : name.getBytes(StandardCharsets.UTF_8)) hex.append(String.format("%02x", b & 255));
        return new File(dir, hex.toString());
    }

    @Nullable
    synchronized byte[] read(String name) throws IOException, GeneralSecurityException {
        File file = file(name);
        if (!file.exists()) return null;
        byte[] all = readAll(file);
        SecretKey key = keys.find();
        if (key == null || all.length < 2 || all.length < 1 + all[0]) return null;
        try {
            Cipher c = Cipher.getInstance(CIPHER);
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Arrays.copyOfRange(all, 1, 1 + all[0])));
            c.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            return c.doFinal(all, 1 + all[0], all.length - 1 - all[0]);
        } catch (AEADBadTagException | KeyPermanentlyInvalidatedException e) {
            return null;                        // another key sealed it: that one is gone
        }
    }

    synchronized void write(String name, byte[] secret) throws IOException, GeneralSecurityException {
        SecretKey key = keys.find();
        if (key == null) key = keys.create();
        Cipher c = Cipher.getInstance(CIPHER);
        c.init(Cipher.ENCRYPT_MODE, key);
        c.updateAAD(name.getBytes(StandardCharsets.UTF_8));
        byte[] sealed = c.doFinal(secret);
        byte[] iv = c.getIV();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no room for the vault");
        File next = new File(dir, file(name).getName() + ".new");
        try (FileOutputStream out = new FileOutputStream(next)) {
            out.write(iv.length);
            out.write(iv);
            out.write(sealed);
            out.getFD().sync();
        }
        File to = file(name);
        // A phone renames over the old file in one step; where that is refused (a PC running the tests), in two.
        if (!next.renameTo(to) && !(to.delete() && next.renameTo(to))) {
            throw new IOException("the vault could not be written");
        }
    }

    synchronized void delete(String name) throws IOException {
        File file = file(name);
        if (file.exists() && !file.delete()) throw new IOException("the vault entry stayed");
    }

    private static byte[] readAll(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            byte[] out = new byte[(int) Math.min(file.length(), 1 << 16)];
            int n = 0;
            for (int r; n < out.length && (r = in.read(out, n, out.length - n)) > 0; ) n += r;
            return Arrays.copyOf(out, n);
        }
    }

    /** The real place: the key is made inside the phone's Keystore and cannot be read out. */
    static final class AndroidKeys implements Keys {

        private static final String STORE = "AndroidKeyStore";
        private static final String ALIAS = "joyportal.vault";

        @Override
        public SecretKey find() throws GeneralSecurityException, IOException {
            KeyStore store = KeyStore.getInstance(STORE);
            store.load(null);
            return store.containsAlias(ALIAS) ? (SecretKey) store.getKey(ALIAS, null) : null;
        }

        @Override
        public SecretKey create() throws GeneralSecurityException {
            KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
            g.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            return g.generateKey();
        }
    }
}
