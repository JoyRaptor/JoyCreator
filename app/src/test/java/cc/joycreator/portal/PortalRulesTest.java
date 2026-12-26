package cc.joycreator.portal;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** The vault, what keeps the phone awake, and what happens to files on both sides. */
public class PortalRulesTest {

    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    /** Stands in for the Keystore. */
    private static final class Keys implements PortalVault.Keys {
        SecretKey key;

        @Override public SecretKey find() {
            return key;
        }

        @Override public SecretKey create() {
            try {
                KeyGenerator g = KeyGenerator.getInstance("AES");
                g.init(256);
                return key = g.generateKey();
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    @Test
    public void theVaultKeepsSecretsSealed() throws Exception {
        Keys keys = new Keys();
        File dir = tmp.newFolder("vault");
        PortalVault vault = new PortalVault(dir, keys);
        assertNull(vault.read("a key"));
        byte[] secret = "very secret bytes here".getBytes("UTF-8");
        vault.write("a key", secret);
        assertArrayEquals(secret, vault.read("a key"));
        byte[] onDisk = Files.readAllBytes(dir.listFiles()[0].toPath());
        assertFalse(new String(onDisk, "ISO-8859-1").contains("very secret"));
        vault.delete("a key");
        vault.delete("a key");
        assertNull(vault.read("a key"));
    }

    @Test
    public void aLostKeyReadsAsAbsentNotAsAFault() throws Exception {
        Keys keys = new Keys();
        File dir = tmp.newFolder("vault");
        PortalVault vault = new PortalVault(dir, keys);
        vault.write("a key", new byte[]{1, 2, 3});
        keys.key = null;                        // the Keystore forgot it
        assertNull(vault.read("a key"));
        keys.create();                          // or has another one
        assertNull(vault.read("a key"));
        vault.write("a key", new byte[]{4});
        assertArrayEquals(new byte[]{4}, vault.read("a key"));
    }

    @Test
    public void oneSecretCannotStandInForAnother() throws Exception {
        Keys keys = new Keys();
        File dir = tmp.newFolder("vault");
        PortalVault vault = new PortalVault(dir, keys);
        vault.write("a", new byte[]{1});
        File a = dir.listFiles()[0];
        assertTrue(a.renameTo(new File(dir, "62")));    // the name "b"
        assertNull(vault.read("b"));
    }

    @Test
    public void onlyMovingAndFreshlyWaitingJobsKeepThePhoneAwake() {
        PortalJobs jobs = new PortalJobs();
        assertFalse(jobs.busy(0));
        jobs.put("1", "a.png", 0, 100, "waiting", "out", 1000);
        assertTrue(jobs.busy(1000));
        jobs.put("1", "a.png", 0, 100, "waiting", "out", 50_000);   // the same wait, said again
        assertFalse(jobs.busy(1000 + PortalJobs.WAIT_GRACE_MS));
        jobs.put("1", "a.png", 50, 100, "moving", "out", 90_000);
        assertTrue(jobs.busy(10_000_000));
        assertEquals(50, jobs.summary(90_000).percent);
        assertFalse(jobs.summary(90_000).waiting);
        jobs.put("1", "a.png", 100, 100, "done", "out", 91_000);
        assertFalse(jobs.busy(91_000));
        jobs.put("2", "b", 0, 0, "waiting", "out", 91_000);
        assertEquals(-1, jobs.summary(91_000).percent);
        assertEquals(1, jobs.active(91_000).size());
        assertTrue(jobs.summary(91_000).waiting);
    }

    @Test
    public void theInboxIsNotEmptiedUnderAFileBeingReceived() {
        PortalJobs jobs = new PortalJobs();
        jobs.put("1", "a", 1, 2, "moving", "out", 0);
        assertFalse(jobs.receiving());
        jobs.put("2", "b", 1, 2, "moving", "in", 0);
        assertTrue(jobs.receiving());
        jobs.put("2", "b", 1, 2, "waiting", "in", 0);
        assertFalse(jobs.receiving());
    }

    private static void write(File f, int bytes) throws IOException {
        f.getParentFile().mkdirs();
        try (OutputStream out = new FileOutputStream(f)) {
            out.write(new byte[bytes]);
        }
    }

    @Test
    public void receivedFilesAreHandedOverAndUnfinishedOnesStay() throws Exception {
        File inbox = tmp.newFolder("inbox");
        write(new File(inbox, "a.png"), 3);
        write(new File(inbox, "trip/day/b.png"), 3);
        write(new File(inbox, "claimed"), 0);
        write(new File(inbox, ".portal-part/x/0.part"), 3);
        write(new File(inbox, "kept.bin"), 3);
        List<String> got = new ArrayList<>();
        int moved = PortalFiles.sweep(inbox, (file, folders) -> {
            if (file.getName().equals("kept.bin")) return false;    // it could not be saved
            return got.add(folders + file.getName());
        }, System.currentTimeMillis());
        assertEquals(2, moved);
        assertTrue(got.contains("a.png") && got.contains("trip/day/b.png"));
        assertFalse(new File(inbox, "trip").exists());
        assertTrue(new File(inbox, "kept.bin").exists());
        assertTrue(new File(inbox, "claimed").exists());
        assertTrue(new File(inbox, ".portal-part/x/0.part").exists());
    }

    @Test
    public void copiesToSendLastAsLongAsTheirJob() throws Exception {
        File outgoing = tmp.newFolder("outgoing");
        write(new File(outgoing, "one/a"), 1);
        write(new File(outgoing, "two/b"), 1);
        write(new File(outgoing, "none/c"), 1);
        PortalFiles.mark(new File(outgoing, "one"), "job1");
        PortalFiles.mark(new File(outgoing, "two"), "job2");
        long inFourDays = System.currentTimeMillis() + 4L * 24 * 60 * 60 * 1000;
        PortalFiles.clearOld(outgoing, inFourDays);
        assertTrue(new File(outgoing, "one").exists() && new File(outgoing, "two").exists());
        assertFalse(new File(outgoing, "none").exists());
        PortalFiles.clear(outgoing, "job1");
        assertFalse(new File(outgoing, "one").exists());
        assertTrue(new File(outgoing, "two").exists());
    }
}
