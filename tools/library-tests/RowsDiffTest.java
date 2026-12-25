package com.fadcam.ui.library;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** The Library's list from one order to another: the right cards go, come and stay, and 5,000 of them don't freeze it. */
public final class RowsDiffTest {

    private static int failed;

    public static void main(String[] a) {
        Random r = new Random(5);
        int bad = 0, short_ = 0;
        for (int t = 0; t < 4000; t++) {
            List<String> old = some(r, r.nextInt(12)), now = some(r, r.nextInt(12));
            int[] stayed = {0};
            if (!follow(old, now, stayed).equals(now)) bad++;
            if (stayed[0] != common(old, now)) short_++;
        }
        check("4,000 pairs of lists: following what is told gives the new list (" + bad + " wrong)", bad == 0);
        check("and as many cards stay as can (" + short_ + " with fewer)", short_ == 0);

        List<String> many = new ArrayList<>();
        for (int i = 0; i < 5000; i++) many.add("folder:Pictures/Trip/IMG_" + i + ".jpg");
        List<String> mixed = new ArrayList<>(many), back = new ArrayList<>(many);
        Collections.shuffle(mixed, r);
        Collections.reverse(back);
        for (int i = 0; i < 5; i++) RowsDiff.tell(many, mixed, new Quiet());
        under("5,000 in another order", many, mixed);
        under("5,000 turned round", many, back);
        under("5,000 to the 20 found", many, many.subList(700, 720));
        under("the 20 found to 5,000", many.subList(700, 720), many);
        int[] told = {0};
        RowsDiff.tell(many, many, new Quiet() {
            @Override public void went(int at, int n) { told[0]++; }
            @Override public void came(int at, int n) { told[0]++; }
        });
        check("nothing changed: nothing goes or comes", told[0] == 0);
        System.out.println(failed == 0 ? "RowsDiffTest: all passed" : "RowsDiffTest: " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static List<String> some(Random r, int n) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < 12; i++) l.add("k" + i);
        Collections.shuffle(l, r);
        if (r.nextBoolean()) Collections.sort(l);
        List<String> out = new ArrayList<>(l);
        while (out.size() > n) out.remove(r.nextInt(out.size()));
        return out;
    }

    private static List<String> follow(List<String> old, List<String> now, int[] stayed) {
        List<String> l = new ArrayList<>(old);
        boolean[] wrong = {false};
        RowsDiff.tell(old, now, new RowsDiff.Told() {
            @Override public void went(int at, int n) { for (int i = 0; i < n; i++) l.remove(at); }
            @Override public void came(int at, int n) { l.addAll(at, now.subList(at, at + n)); }
            @Override public void stayed(int was, int is) {
                stayed[0]++;
                wrong[0] |= !old.get(was).equals(now.get(is)) || !l.get(is).equals(now.get(is));
            }
        });
        return wrong[0] ? null : l;
    }

    /** The longest common run, the slow and certain way. */
    private static int common(List<String> a, List<String> b) {
        int[][] c = new int[a.size() + 1][b.size() + 1];
        for (int i = 1; i <= a.size(); i++) for (int j = 1; j <= b.size(); j++)
            c[i][j] = a.get(i - 1).equals(b.get(j - 1)) ? c[i - 1][j - 1] + 1 : Math.max(c[i - 1][j], c[i][j - 1]);
        return c[a.size()][b.size()];
    }

    private static void under(String what, List<String> old, List<String> now) {
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            long t = System.nanoTime();
            RowsDiff.tell(old, now, new Quiet());
            best = Math.min(best, System.nanoTime() - t);
        }
        check(String.format("%s: %.1f ms (DiffUtil: up to 3,200)", what, best / 1e6), best < 60_000_000L);
    }

    private static class Quiet implements RowsDiff.Told {
        @Override public void went(int at, int n) { }
        @Override public void came(int at, int n) { }
        @Override public void stayed(int was, int is) { }
    }

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) failed++;
    }
}
