package com.fadcam.ui.faditor.motion.flow;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Persistent analysed-flow chunks (STU-7 C6, spec section 6).
 *
 * <p>The cache is deliberately separate from project JSON. A chunk owns the forward and backward
 * field for one decoded PTS pair. Vectors are stored at 1/16-pixel precision, confidence at 8-bit
 * precision, then deflated. A digest of every analysis input is both the filename and part of the
 * checked header, so colour and shutter changes can reuse flow while crop, source, estimator or
 * detail changes cannot.
 *
 * <p>Writes fsync a sibling temporary file and use the same-filesystem rename used by Android's
 * Linux filesystems for atomic replacement. If replacement fails, the previous complete chunk
 * remains readable. A chunk is only ever read under its final name, so a reader never sees a
 * half-written one. A temporary file that a killed app left behind is never read; opening the
 * cache deletes it once it is {@link #SIDE_FILE_STALE_MS} old and no write of this process owns it.
 * Corrupt or incomplete chunks are cache misses. The disk quota is enforced least-recently-viewed
 * using the successful read time; analysis can regenerate an evicted chunk while LiveFlow covers
 * the gap.
 */
public final class FlowCache {
    public static final long DEFAULT_MAX_BYTES = 256L * 1024L * 1024L;

    private static final int MAGIC = 0x4a464c57; // JFLW
    // Older chunks have no scene-cut classification and must be reanalysed before use.
    private static final int VERSION = 3;
    private static final int DIGEST_BYTES = 32;
    private static final int MAX_RAW_BYTES = 256 * 1024 * 1024;
    private static final float VECTOR_SCALE = 16f;
    /** No write of one chunk takes this long; an older temporary file belongs to a killed app. */
    static final long SIDE_FILE_STALE_MS = 10L * 60 * 1000;
    // Temporary files that a write of this process is filling right now, in any cache instance.
    private static final Set<File> WRITING = ConcurrentHashMap.newKeySet();

    private final File directory;
    private final long maxBytes;
    private final CommitHook commitHook;

    public FlowCache(File directory) throws IOException {
        this(directory, DEFAULT_MAX_BYTES);
    }

    public FlowCache(File directory, long maxBytes) throws IOException {
        this(directory, maxBytes, null);
    }

    FlowCache(File directory, long maxBytes, CommitHook commitHook) throws IOException {
        if (directory == null || maxBytes < 0) throw new IllegalArgumentException("invalid cache");
        this.directory = directory;
        this.maxBytes = maxBytes;
        this.commitHook = commitHook;
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("could not create flow cache " + directory);
        }
        deleteAbandonedSideFiles();
        enforceQuota();
    }

    public enum Flag {
        DUPLICATE(1), LONG_GAP(2), FLASH(4), OCCLUSION(8), POSSIBLE_WHIP_PAN(16), SCENE_CUT(32);

        final int bit;
        Flag(int bit) { this.bit = bit; }
    }

    /** A complete bidirectional estimate for one neighbouring source-frame pair. */
    public static final class Pair {
        public final FlowField forward;
        public final FlowField backward;
        private final int flags;

        public Pair(FlowField forward, FlowField backward) {
            this(forward, backward, 0);
        }

        Pair(FlowField forward, FlowField backward, EnumSet<Flag> assessment) {
            this(forward, backward, assessment.stream().mapToInt(flag -> flag.bit).reduce(0, (a, b) -> a | b));
        }

        private Pair(FlowField forward, FlowField backward, int flags) {
            if (forward == null || backward == null
                    || forward.width != backward.width || forward.height != backward.height
                    || forward.fromPtsUs != backward.toPtsUs
                    || forward.toPtsUs != backward.fromPtsUs) {
                throw new IllegalArgumentException("flow pair mismatch");
            }
            this.forward = forward;
            this.backward = backward;
            this.flags = flags;
        }

        public boolean has(Flag flag) { return (flags & flag.bit) != 0; }

        /** The later presentation timestamp belongs to a new shot. */
        public boolean crossesCut() { return has(Flag.SCENE_CUT); }
    }

    /** Every value that can make an analysed field geometrically or algorithmically different. */
    public static final class Key {
        public final String sourceFingerprint;
        public final int orientationDegrees;
        public final int cropLeft;
        public final int cropTop;
        public final int cropRight;
        public final int cropBottom;
        public final long fromPtsUs;
        public final long toPtsUs;
        public final String estimatorRevision;
        public final String detail;
        public final int width;
        public final int height;
        public final long maxGapUs;

        public Key(String sourceFingerprint, int orientationDegrees,
                   int cropLeft, int cropTop, int cropRight, int cropBottom,
                   long fromPtsUs, long toPtsUs, String estimatorRevision, String detail,
                   int width, int height) {
            this(sourceFingerprint, orientationDegrees, cropLeft, cropTop, cropRight, cropBottom,
                    fromPtsUs, toPtsUs, estimatorRevision, detail, width, height, Long.MAX_VALUE);
        }

        public Key(String sourceFingerprint, int orientationDegrees,
                   int cropLeft, int cropTop, int cropRight, int cropBottom,
                   long fromPtsUs, long toPtsUs, String estimatorRevision, String detail,
                   int width, int height, long maxGapUs) {
            if (sourceFingerprint == null || estimatorRevision == null || detail == null
                    || width <= 0 || height <= 0 || fromPtsUs == toPtsUs || maxGapUs <= 0) {
                throw new IllegalArgumentException("invalid flow cache key");
            }
            this.sourceFingerprint = sourceFingerprint;
            this.orientationDegrees = orientationDegrees;
            this.cropLeft = cropLeft;
            this.cropTop = cropTop;
            this.cropRight = cropRight;
            this.cropBottom = cropBottom;
            this.fromPtsUs = fromPtsUs;
            this.toPtsUs = toPtsUs;
            this.estimatorRevision = estimatorRevision;
            this.detail = detail;
            this.width = width;
            this.height = height;
            this.maxGapUs = maxGapUs;
        }

        byte[] digest() {
            try {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                DataOutputStream out = new DataOutputStream(bytes);
                out.writeUTF(sourceFingerprint);
                out.writeInt(orientationDegrees);
                out.writeInt(cropLeft);
                out.writeInt(cropTop);
                out.writeInt(cropRight);
                out.writeInt(cropBottom);
                out.writeLong(fromPtsUs);
                out.writeLong(toPtsUs);
                out.writeUTF(estimatorRevision);
                out.writeUTF(detail);
                out.writeInt(width);
                out.writeInt(height);
                out.writeLong(maxGapUs);
                out.close();
                return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray());
            } catch (IOException impossible) {
                throw new AssertionError(impossible);
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
        }
    }

    public Pair get(Key key) {
        byte[] digest = key.digest();
        File file = fileFor(digest);
        if (!file.isFile()) return null;
        byte[] chunk;
        try {
            chunk = bytes(file);
        } catch (IOException unreadable) {
            // Could not be opened or read just now. That says nothing about what is in it: a miss,
            // and the file stays.
            return null;
        }
        try {
            Pair pair = read(chunk, digest);
            if (pair.forward.width != key.width || pair.forward.height != key.height
                    || pair.forward.fromPtsUs != key.fromPtsUs
                    || pair.forward.toPtsUs != key.toPtsUs) return null;
            file.setLastModified(System.currentTimeMillis());
            return pair;
        } catch (IOException | RuntimeException badChunk) {
            // Read in full and still short or damaged: it is not a stored result. Clear it away,
            // so that the next write is not refused where a rename cannot replace a file. Losing
            // a good chunk that another writer moved in at this instant only costs working it
            // out again.
            file.delete();
            return null;
        }
    }

    public void put(Key key, Pair pair) throws IOException {
        put(key, pair, (temporary, target) -> {
            renameChunk(temporary, target);
            return true;
        });
    }

    static void requireMatch(Key key, Pair pair) {
        if (pair.forward.width != key.width || pair.forward.height != key.height
                || pair.forward.fromPtsUs != key.fromPtsUs
                || pair.forward.toPtsUs != key.toPtsUs) {
            throw new IllegalArgumentException("pair does not match key");
        }
    }

    void put(Key key, Pair pair, CommitGate commit) throws IOException {
        requireMatch(key, pair);
        byte[] digest = key.digest();
        byte[] raw = encode(pair);
        CRC32 crc = new CRC32();
        crc.update(raw);
        byte[] compressed = deflate(raw);

        File target = fileFor(digest);
        File temp = File.createTempFile(target.getName() + ".", ".tmp", directory);
        WRITING.add(temp);
        boolean moved = false;
        try {
            try (FileOutputStream stream = new FileOutputStream(temp);
                 DataOutputStream out = new DataOutputStream(stream)) {
                out.writeInt(MAGIC);
                out.writeInt(VERSION);
                out.write(digest);
                out.writeInt(raw.length);
                out.writeInt((int) crc.getValue());
                out.writeInt(compressed.length);
                out.write(compressed);
                out.flush();
                stream.getFD().sync();
            }
            if (commitHook != null) commitHook.beforeMove(temp, target);
            moved = commit.renameIfCurrent(temp, target);
        } finally {
            if (!moved) temp.delete();
            WRITING.remove(temp);
        }
        if (!moved) return;
        target.setLastModified(System.currentTimeMillis());
        enforceQuota();
    }

    private static byte[] bytes(File file) throws IOException {
        long length = file.length();
        if (length > MAX_RAW_BYTES) throw new IOException("chunk too large to be one");
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream((int) length + 1);
            byte[] buffer = new byte[64 * 1024];
            for (int count; (count = in.read(buffer)) != -1; ) bytes.write(buffer, 0, count);
            return bytes.toByteArray();
        }
    }

    private Pair read(byte[] chunk, byte[] expectedDigest) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(chunk));
        try {
            if (in.readInt() != MAGIC || in.readInt() != VERSION) throw new IOException("header");
            byte[] digest = new byte[DIGEST_BYTES];
            in.readFully(digest);
            if (!Arrays.equals(digest, expectedDigest)) throw new IOException("key");
            int rawLength = in.readInt();
            long expectedCrc = in.readInt() & 0xffffffffL;
            int compressedLength = in.readInt();
            if (rawLength <= 0 || rawLength > MAX_RAW_BYTES
                    || compressedLength <= 0 || compressedLength > chunk.length) {
                throw new IOException("length");
            }
            byte[] compressed = new byte[compressedLength];
            in.readFully(compressed);
            if (in.read() != -1) throw new IOException("trailing bytes");
            byte[] raw = inflate(compressed, rawLength);
            CRC32 crc = new CRC32();
            crc.update(raw);
            if (crc.getValue() != expectedCrc) throw new IOException("crc");
            return decode(raw);
        } finally {
            in.close();
        }
    }

    private static byte[] encode(Pair pair) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(pair.flags);
        writeField(out, pair.forward);
        writeField(out, pair.backward);
        out.close();
        return bytes.toByteArray();
    }

    private static void writeField(DataOutputStream out, FlowField field) throws IOException {
        out.writeInt(field.width);
        out.writeInt(field.height);
        out.writeLong(field.fromPtsUs);
        out.writeLong(field.toPtsUs);
        out.writeBoolean(field.hasConfidence());
        for (int y = 0; y < field.height; y++) {
            for (int x = 0; x < field.width; x++) {
                out.writeShort(quantizeVector(field.u(x, y)));
                out.writeShort(quantizeVector(field.v(x, y)));
                if (field.hasConfidence()) out.writeByte(quantizeConfidence(field.confidence(x, y)));
            }
        }
    }

    private static Pair decode(byte[] raw) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(raw));
        int flags = in.readUnsignedByte();
        FlowField forward = readField(in);
        FlowField backward = readField(in);
        if (in.read() != -1) throw new IOException("raw trailing bytes");
        return new Pair(forward, backward, flags);
    }

    private static FlowField readField(DataInputStream in) throws IOException {
        int width = in.readInt();
        int height = in.readInt();
        long fromPtsUs = in.readLong();
        long toPtsUs = in.readLong();
        boolean hasConfidence = in.readBoolean();
        long count = (long) width * height;
        if (width <= 0 || height <= 0 || count > MAX_RAW_BYTES / 4) throw new IOException("field size");
        float[] u = new float[(int) count];
        float[] v = new float[(int) count];
        float[] confidence = hasConfidence ? new float[(int) count] : null;
        try {
            for (int i = 0; i < count; i++) {
                u[i] = in.readShort() / VECTOR_SCALE;
                v[i] = in.readShort() / VECTOR_SCALE;
                if (confidence != null) confidence[i] = in.readUnsignedByte() / 255f;
            }
        } catch (EOFException shortChunk) {
            throw new IOException("short field", shortChunk);
        }
        return new FlowField(width, height, u, v, confidence, fromPtsUs, toPtsUs);
    }

    private static int quantizeVector(float value) {
        if (!Float.isFinite(value)) value = 0f;
        return Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(value * VECTOR_SCALE)));
    }

    static float canonicalVector(float value) {
        return quantizeVector(value) / VECTOR_SCALE;
    }

    private static int quantizeConfidence(float value) {
        if (!Float.isFinite(value)) value = 0f;
        return Math.max(0, Math.min(255, Math.round(value * 255f)));
    }

    private static byte[] deflate(byte[] raw) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DeflaterOutputStream out = new DeflaterOutputStream(bytes);
        out.write(raw);
        out.close();
        return bytes.toByteArray();
    }

    private static byte[] inflate(byte[] compressed, int rawLength) throws IOException {
        byte[] raw = new byte[rawLength];
        InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(compressed));
        int offset = 0;
        while (offset < raw.length) {
            int count = in.read(raw, offset, raw.length - offset);
            if (count < 0) throw new IOException("short inflated chunk");
            offset += count;
        }
        if (in.read() != -1) throw new IOException("inflated length");
        in.close();
        return raw;
    }

    private File fileFor(byte[] digest) {
        StringBuilder name = new StringBuilder(DIGEST_BYTES * 2 + 5);
        for (byte b : digest) name.append(String.format("%02x", b & 0xff));
        return new File(directory, name.append(".flow").toString());
    }

    /** Temporary files are named {@code <chunk>.flow.<number>.tmp}; see {@link #put}. */
    private void deleteAbandonedSideFiles() {
        File[] sides = directory.listFiles((dir, name) -> name.endsWith(".tmp") && name.contains(".flow."));
        if (sides == null) return;
        long now = System.currentTimeMillis();
        for (File side : sides) {
            if (!WRITING.contains(side) && now - side.lastModified() > SIDE_FILE_STALE_MS) side.delete();
        }
    }

    private void enforceQuota() {
        File[] listed = directory.listFiles((dir, name) -> name.endsWith(".flow"));
        if (listed == null) return;
        List<File> chunks = new ArrayList<>(Arrays.asList(listed));
        chunks.sort(Comparator.comparingLong(File::lastModified).thenComparing(File::getName));
        long total = 0;
        for (File chunk : chunks) total += chunk.length();
        for (File chunk : chunks) {
            if (total <= maxBytes) break;
            long length = chunk.length();
            if (chunk.delete()) total -= length;
        }
    }

    interface CommitHook {
        void beforeMove(File temporary, File target) throws IOException;
    }

    /** The caller may serialize this short rename with its generation changes. */
    interface CommitGate {
        boolean renameIfCurrent(File temporary, File target) throws IOException;
    }

    static void renameChunk(File temporary, File target) throws IOException {
        if (!temporary.renameTo(target)) throw new IOException("could not atomically replace flow chunk");
    }
}
