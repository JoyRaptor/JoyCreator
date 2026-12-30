package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.SeenAt;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** The activity summary's sums: moments by hour of the day, by kind and by place in the picture. Plain Java. */
final class MomentHours {
    static final List<String> KINDS = Arrays.asList("PERSON", "VEHICLE", "PET", "OBJECT");
    static final int ALL = -1;
    static final float SURE = 0.75f;

    /** Of the kind asked for: by hour, and by ninth of the picture (three rows of three, from the top left). */
    final int[] hours = new int[24], places = new int[9];
    /** Of every kind, whatever was asked for. */
    final int[] kinds = new int[4];
    int everything, count, sure;
    long first, last;

    static MomentHours of(List<SeenAt> seen, int kind, TimeZone zone) {
        MomentHours h = new MomentHours();
        Calendar c = Calendar.getInstance(zone);
        for (SeenAt s : seen) {
            int k = KINDS.indexOf(s.type);
            h.everything++;
            if (k >= 0) h.kinds[k]++;
            if (kind != ALL && k != kind) continue;
            h.count++;
            if (s.sure >= SURE) h.sure++;
            if (h.count == 1 || s.at < h.first) h.first = s.at;
            if (h.count == 1 || s.at > h.last) h.last = s.at;
            h.hours[hour(s.at, c)]++;
            int p = place(s.box);
            if (p >= 0) h.places[p]++;
        }
        return h;
    }

    static int hour(long at, Calendar c) {
        c.setTimeInMillis(at);
        return c.get(Calendar.HOUR_OF_DAY);
    }

    /** Which ninth its middle is in; -1 when that is not known. */
    static int place(String box) {
        if (box == null) return -1;
        String[] p = box.split(",");
        if (p.length < 2) return -1;
        try {
            return third(Float.parseFloat(p[1])) * 3 + third(Float.parseFloat(p[0]));
        } catch (NumberFormatException odd) {
            return -1;
        }
    }

    private static int third(float v) {
        return Math.max(0, Math.min(2, (int) (v * 3)));
    }

    /** The hour with the most, the first of equals; -1 when nothing was seen. */
    int busiest() {
        return most(hours);
    }

    static int most(int[] of) {
        int best = -1;
        for (int i = 0; i < of.length; i++) if (of[i] > 0 && (best < 0 || of[i] > of[best])) best = i;
        return best;
    }

    /** The longest time of day without anything, also over midnight: the hour it begins and how many; null under two hours. */
    int[] quiet() {
        if (count == 0) return null;
        int from = 0, longest = 0;
        for (int h = 0; h < 24; h++) {
            if (hours[(h + 23) % 24] == 0) continue;        // begins only after an hour with something
            int n = 0;
            while (n < 24 && hours[(h + n) % 24] == 0) n++;
            if (n > longest) {
                longest = n;
                from = h;
            }
        }
        return longest < 2 ? null : new int[]{from, longest};
    }
}
