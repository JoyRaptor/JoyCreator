package com.fadcam.ui.faditor.audio;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * P073: what a voiceover was made from (its words, voice, speed and height), kept inside its own WAV file, after the
 * sound. So the words can be changed later, and they go wherever the file goes: a copied project, a split clip, an undo.
 * Players pass over it. Pure: tested by {@code tools/jvm-harness/run-voiceover.sh}.
 */
public final class SpokenNote {
    private static final String TAG = "joyT";
    private static final int MOST = 1 << 20;

    public final String text;
    /** The phone's own name for the voice; empty: whichever fits the phone's language. */
    public final String voice;
    public final float speed, pitch;

    public SpokenNote(String text, String voice, float speed, float pitch) {
        this.text = text == null ? "" : text;
        this.voice = voice == null ? "" : voice;
        this.speed = speed;
        this.pitch = pitch;
    }

    /** Puts the note at the end of a WAV whose header is right ({@link WavJoin#join} writes such). */
    public void writeInto(File wav) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(all);
        o.writeInt(1);
        o.writeFloat(speed);
        o.writeFloat(pitch);
        for (String s : new String[]{voice, text}) {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            o.writeInt(b.length);
            o.write(b);
        }
        byte[] body = all.toByteArray();
        try (RandomAccessFile f = new RandomAccessFile(wav, "rw")) {
            long at = f.length();
            f.seek(at);
            if ((at & 1) == 1) f.write(0);
            f.write(TAG.getBytes(StandardCharsets.US_ASCII));
            f.writeInt(Integer.reverseBytes(body.length));
            f.write(body);
            if ((body.length & 1) == 1) f.write(0);
            long size = f.length() - 8;
            f.seek(4);
            f.writeInt(Integer.reverseBytes((int) size));
        }
    }

    /** The note in a sound file, or null: a recording, a song, a file of another kind. */
    public static SpokenNote read(File wav) {
        if (wav == null || !wav.isFile()) return null;
        try (RandomAccessFile f = new RandomAccessFile(wav, "r")) {
            byte[] tag = new byte[4];
            f.readFully(tag);
            if (!"RIFF".equals(new String(tag, StandardCharsets.US_ASCII))) return null;
            for (long at = 12; at + 8 <= f.length(); ) {
                f.seek(at);
                f.readFully(tag);
                long size = Integer.reverseBytes(f.readInt()) & 0xFFFFFFFFL;
                if (TAG.equals(new String(tag, StandardCharsets.US_ASCII))) {
                    if (size > MOST || at + 8 + size > f.length()) return null;
                    byte[] body = new byte[(int) size];
                    f.readFully(body);
                    DataInputStream in = new DataInputStream(new ByteArrayInputStream(body));
                    if (in.readInt() != 1) return null;
                    float speed = in.readFloat(), pitch = in.readFloat();
                    String[] s = new String[2];
                    for (int i = 0; i < 2; i++) {
                        int n = in.readInt();
                        if (n < 0 || n > in.available()) return null;
                        byte[] b = new byte[n];
                        in.readFully(b);
                        s[i] = new String(b, StandardCharsets.UTF_8);
                    }
                    return new SpokenNote(s[1], s[0], speed, pitch);
                }
                at += 8 + size + (size & 1);
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
        return null;
    }
}
