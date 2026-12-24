package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;

import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.fadcam.R;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** The fingers on a page of "see it while you set it" (LivePage). */
final class PageTouch {

    private PageTouch() { }

    static void open(int id) {
        View v = byId(id);
        if (main(v::isSelected)) return;
        main(() -> v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true));
        sleep(400);
        HoverRig.tapTwice(v, () -> main(v::isSelected));
        until(name(id) + " opens", 4000, v::isSelected);
        sleep(500);
    }

    /** The choices now laid out. */
    static List<TextView> chips() {
        return main(() -> {
            List<TextView> out = new ArrayList<>();
            gather((View) byId(R.id.livepage_stage).getParent().getParent(), out);
            return out;
        });
    }

    private static void gather(View v, List<TextView> out) {
        if (!(v instanceof ViewGroup) || !v.isShown()) return;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            if (g instanceof com.google.android.material.chip.ChipGroup) out.add((TextView) g.getChildAt(i));
            else gather(g.getChildAt(i), out);
        }
    }

    static List<String> words() {
        List<String> out = new ArrayList<>();
        for (TextView t : chips()) out.add(t.getText().toString());
        return out;
    }

    static void chip(String word) {
        for (TextView t : chips()) {
            if (!word.contentEquals(t.getText())) continue;
            main(() -> t.requestRectangleOnScreen(new android.graphics.Rect(0, 0, t.getWidth(), t.getHeight()), true));
            sleep(300);
            tap(t);
            sleep(500);
            return;
        }
        throw new AssertionError("no choice " + word + " in " + words());
    }

    /**
     * The film out of the Library's sight (it reads films with FFmpeg, which the x86 emulator cannot run), and copied so
     * it says how long it is: as recorded it says 0, and every moment asked for is then the first one.
     */
    static File aside(File film) throws Exception {
        File to = File.createTempFile("film", ".mp4", film.getParentFile().getParentFile() == null ? null
                : androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir());
        android.media.MediaExtractor in = new android.media.MediaExtractor();
        in.setDataSource(film.getAbsolutePath());
        android.media.MediaMuxer out = new android.media.MediaMuxer(to.getAbsolutePath(), android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int from = -1;
        android.media.MediaFormat f = null;
        for (int i = 0; i < in.getTrackCount() && from < 0; i++) {
            f = in.getTrackFormat(i);
            if (String.valueOf(f.getString(android.media.MediaFormat.KEY_MIME)).startsWith("video/")) from = i;
        }
        in.selectTrack(from);
        if (f.containsKey(android.media.MediaFormat.KEY_ROTATION)) out.setOrientationHint(f.getInteger(android.media.MediaFormat.KEY_ROTATION));
        int track = out.addTrack(f);
        out.start();
        java.nio.ByteBuffer room = java.nio.ByteBuffer.allocate(8 << 20);
        android.media.MediaCodec.BufferInfo one = new android.media.MediaCodec.BufferInfo();
        int mislabelled = 0;
        kinds.setLength(0);
        for (int n; (n = in.readSampleData(room, 0)) >= 0; in.advance()) {
            boolean whole = whole(room, n, String.valueOf(f.getString(android.media.MediaFormat.KEY_MIME)).endsWith("hevc"));
            kinds.append(whole ? "W" : "p").append((in.getSampleFlags() & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? "+" : "-")
                    .append(in.getSampleTime() / 1000).append('/').append(n).append(' ');
            if (whole != ((in.getSampleFlags() & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0)) mislabelled++;
            one.set(0, n, in.getSampleTime(), whole ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            out.writeSampleData(track, room, one);
        }
        out.stop();
        out.release();
        in.release();
        android.util.Log.i("PageTouch", film.getName() + ": " + kinds);
        if (mislabelled > 0) android.util.Log.w("PageTouch", film.getName() + ": " + mislabelled + " pictures said to be whole that are not, or the reverse");
        // As it was recorded, in case its picture turns out broken: green() says where it is kept.
        asRecorded = new File(to.getParentFile(), "as_recorded.mp4");
        java.nio.file.Files.copy(film.toPath(), asRecorded.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        if (!film.delete()) throw new AssertionError("could not take the film away");
        return to;
    }

    /** W or p: whole by the video itself or not; + or -: said to be whole or not; then its time and size. */
    static final StringBuilder kinds = new StringBuilder();
    private static File asRecorded;

    /** A picture almost all green is one decoded without the picture it builds on: keeps the film and says what is in it. */
    static boolean green(File files, Bitmap b, String name) throws Exception {
        int n = 0;
        for (int i = 0; i < 1024; i++) {
            int c = b.getPixel((i % 32) * b.getWidth() / 32, (i / 32) * b.getHeight() / 32);
            if ((c >> 16 & 255) < 40 && (c & 255) < 40 && (c >> 8 & 255) > 90) n++;
        }
        if (n < 512) return false;
        File keep = new File(files, "avatar-emu/hover/" + name + "_green.mp4");
        java.nio.file.Files.copy(asRecorded.toPath(), keep.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        android.util.Log.w("PageTouch", name + " is green; its pictures: " + kinds);
        return true;
    }

    /** Whether a picture can be shown without the ones before it, read from the picture itself. */
    private static boolean whole(java.nio.ByteBuffer b, int size, boolean hevc) {
        for (int i = 0; i + 3 < size; i++) {
            if (b.get(i) != 0 || b.get(i + 1) != 0 || b.get(i + 2) != 1) continue;
            int kind = hevc ? b.get(i + 3) >> 1 & 63 : b.get(i + 3) & 31;
            if (hevc ? kind < 32 : kind >= 1 && kind <= 5) return hevc ? kind >= 16 && kind <= 21 : kind == 5;
        }
        return false;
    }

    static void save(File files, String name, Bitmap b) throws Exception {
        File dir = new File(files, "avatar-emu/hover");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    static String name(int id) {
        return HoverRig.ins().getTargetContext().getResources().getResourceEntryName(id);
    }
}
