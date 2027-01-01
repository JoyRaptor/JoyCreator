package cc.joycreator.avatar.emu;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import com.fadcam.media.FileLine;
import com.fadcam.media.FilmFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** A long sound in a film as our own recorders write it, in pieces of two seconds: no table of times stands in it (STU-aacindex). */
public final class PiecedSound {
    private PiecedSound() { }

    /** late-0's sound again and again; {@code small}: only its smallest piece, for a very long film that is no great file. */
    public static File make(Context app, String name, int minutes, boolean small) throws Exception {
        File from = new File(app.getCacheDir(), "TEST_pieced_from.mp4"), to = new File(app.getFilesDir(), "TEST_latesound_" + name + ".mp4");
        try (InputStream in = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("latesound/late-0.mp4");
             FileOutputStream out = new FileOutputStream(from)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        List<ByteBuffer> pieces = new ArrayList<>();
        MediaFormat sound = null;
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(from.getPath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (!x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("audio/")) continue;
                sound = x.getTrackFormat(i);
                x.selectTrack(i);
            }
            ByteBuffer room = ByteBuffer.allocateDirect(1 << 16);
            for (int n; (n = x.readSampleData(room, 0)) >= 0; x.advance()) {
                ByteBuffer one = ByteBuffer.allocateDirect(n);
                room.position(0);
                room.limit(n);
                one.put(room);
                one.flip();
                room.clear();
                pieces.add(one);
            }
        } finally {
            x.release();
            from.delete();
        }
        int least = 0;
        for (int i = 1; i < pieces.size(); i++) if (pieces.get(i).remaining() < pieces.get(least).remaining()) least = i;
        MediaFormat plain = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sound.getInteger(MediaFormat.KEY_SAMPLE_RATE), sound.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
        plain.setByteBuffer("csd-0", sound.getByteBuffer("csd-0").duplicate());
        FileLine line = new FileLine();
        FilmFile film = FilmFile.at(to.getPath(), line);
        int track = film.addTrack(plain);
        film.start();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long all = minutes * 60L * sound.getInteger(MediaFormat.KEY_SAMPLE_RATE) / 1024;
        for (long k = 0; k < all; k++) {
            ByteBuffer b = pieces.get(small ? least : (int) (k % pieces.size())).duplicate();
            info.set(0, b.remaining(), k * 1024 * 1_000_000 / sound.getInteger(MediaFormat.KEY_SAMPLE_RATE), MediaCodec.BUFFER_FLAG_KEY_FRAME);
            film.writeSampleData(track, b, info);
            if (k % 20_000 == 19_999) line.settle(60_000);
        }
        film.stop();
        film.release();
        line.settle(60_000);
        return to;
    }
}