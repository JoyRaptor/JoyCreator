import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.transcript.TwoListens;

import java.util.ArrayList;
import java.util.List;

/**
 * Hidden ums, on the words the Note 9 really wrote for two spoken clips with three ums each (12-23). Whisper wrote none of
 * the ums in A and all three in B; the fast engine wrote nothing, or "i", "i'm" and "they". PAUSES are the recordings' own
 * quiet spans. And the other way round: real words must stay.
 *
 * Usage: bash tools/jvm-harness/run-twolistens.sh
 */
public class TwoListensTest {
    static int pass, fail;

    static void check(String what, boolean ok, Object got) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   got " + got); }
    }

    static List<TranscriptWord> words(String s) {
        List<TranscriptWord> out = new ArrayList<>();
        for (String x : s.trim().split("\\s+")) {
            int at = x.lastIndexOf('@'), d = x.lastIndexOf('-');
            out.add(new TranscriptWord(x.substring(0, at), Long.parseLong(x.substring(at + 1, d)), Long.parseLong(x.substring(d + 1))));
        }
        return out;
    }

    /** The app keeps 40 ms of air on each side of a pause and ignores what is then under 120 ms. */
    static List<long[]> pauses(long... raw) {
        List<long[]> out = new ArrayList<>();
        for (int i = 0; i < raw.length; i += 2) if (raw[i + 1] - raw[i] >= 200) out.add(new long[]{raw[i] + 40, raw[i + 1] - 40});
        return out;
    }

    static String cuts(TwoListens t) {
        StringBuilder b = new StringBuilder();
        for (TranscriptWord w : t.words) if (w.struck) b.append(w.text).append('@').append(w.startMs).append('-').append(w.endMs).append(' ');
        return b.toString().trim();
    }

    static String kept(TwoListens t) {
        StringBuilder b = new StringBuilder();
        for (TranscriptWord w : t.words) if (!w.struck) b.append(w.text).append(' ');
        return b.toString().trim();
    }

    static String plain(String s) { return s.replaceAll("@\\d+-\\d+", "").replace("um, ", "").trim(); }

    /** Every sound found and nothing else: each cut covers its um and stays inside the pauses around it. */
    static void covers(String what, TwoListens t, long... ums) {
        int n = 0;
        boolean ok = true;
        for (TranscriptWord w : t.words) {
            if (!w.struck) continue;
            if (n * 2 + 1 >= ums.length || w.startMs > ums[n * 2] || w.endMs < ums[n * 2 + 1]
                    || ums[n * 2] - w.startMs > 60 || w.endMs - ums[n * 2 + 1] > 60) ok = false;
            n++;
        }
        check(what, ok && n * 2 == ums.length && t.marked == n, cuts(t));
    }

    static final String A_FAST =
            "this@120-390 morning@390-960 i@2310-2520 walked@2520-2875 down@2875-3210 to@3210-3360 the@3360-3510 harbour@3510-3960 to@3967-4140 "
            + "look@4140-4410 at@4410-4500 the@4500-4620 boats@4620-5190 there@6240-6420 was@6420-6660 a@6690-6930 i'm@7680-7860 a@8310-8430 "
            + "big@8430-8730 red@8730-9000 one@9000-9270 with@9270-9510 to@9510-9780 sales@9780-10410 and@10920-11160 an@11160-11310 old@11310-11580 "
            + "man@11580-11940 was@11940-12180 painting@12180-12660 the@12660-12780 deck@12780-13230 he@14250-14460 told@14460-14880 me@14880-15210 that@16560-16830 "
            + "he@16830-16980 built@16980-17310 it@17310-17430 himself@17430-18180 and@18690-18930 that@18930-19110 it@19110-19230 took@19260-19560 him@19560-19800 "
            + "nearly@19800-20250 eleven@20250-20700 years@20700-21060 to@21060-21210 finish@21210-21660 the@21660-21780 job@21780-22320";
    static final String A_WHISPER =
            "This@100-530 morning,@530-1490 I@1490-1590 walked@1590-2370 down@2370-2670 to@2670-2900 the@2900-3240 harbour@3240-3990 to@3990-4160 "
            + "look@4160-4590 at@4590-4800 the@4800-5110 boats.@5110-6080 There@6080-6750 was@6750-7280 a,@7280-7540 a@7540-7670 big@7670-8440 "
            + "red@8440-8470 one@8470-8980 with@8980-9400 two@9400-9800 sails,@9800-10800 and@10800-11110 an@11110-11620 old@11620-11620 man@11620-12240 "
            + "was@12240-12350 painting@12350-13370 the@13370-13500 deck.@13500-14120 He@14120-14390 told@14390-14940 me,@14940-15570 that@15570-16300 he@16300-16490 "
            + "built@16490-17020 it@17020-17260 himself,@17260-18560 and@18560-18790 that@18790-19090 it@19090-19210 took@19210-19500 him@19500-20160 nearly@20160-20390 "
            + "eleven@20390-20600 years@20600-21000 to@21000-21540 finish@21540-21560 the@21560-22440 job.@22440-23120";
    static final String B_FAST =
            "after@120-540 that@540-780 we@780-1140 i@1920-2010 went@2490-2790 to@2790-2880 the@2880-3030 market@3030-3540 and@3540-3750 "
            + "bought@3750-4050 some@4050-4320 bread@4320-4680 and@4680-4890 cheese@4890-5280 for@5280-5490 lunch@5490-6090 the@7140-7320 baker@7320-7860 "
            + "they@8400-8730 gave@9210-9600 us@9600-9810 to@9810-10110 extra@10110-10530 roles@10530-10950 because@10950-11370 it@11370-11520 was@11520-11790 "
            + "almost@11790-12300 closing@12300-12870 time@12870-13380 we@14400-14610 sat@14610-14970 on@14970-15150 the@15150-15240 wall@15240-15600 and@15600-16020 "
            + "i'm@16800-16980 eight@17400-17700 everything@17700-18270 while@18270-18540 the@18540-18660 goals@18660-19080 watched@19080-19500 us@19500-19770 and@19770-19950 "
            + "waited@19950-20340 for@20340-20550 the@20550-20670 crumbs@20670-21090 to@21090-21240 fall@21240-21780";
    static final String B_WHISPER =
            "After@150-700 that@700-1540 we,@1540-1820 um,@1820-2530 went@2530-2690 to@2690-2830 the@2830-3050 market@3050-3500 and@3500-3710 "
            + "bought@3710-4130 some@4130-4410 bread@4410-4760 and@4760-4970 cheese@4970-5390 for@5390-5600 lunch.@5600-7040 The@7040-7460 baker,@7460-8360 "
            + "um,@8360-8680 gave@8680-9020 us@9020-9570 two@9570-9580 extra@9580-10120 rolls@10120-10670 because@10670-11450 it@11450-11670 was@11670-12000 "
            + "almost@12000-12660 closing@12660-13440 time.@13440-14300 We@14300-14530 sat@14530-14880 on@14880-15110 the@15110-15930 wall@15930-15940 and,@15940-16620 "
            + "um,@16620-16830 ate@16830-17000 everything@17000-17850 while@17850-18180 the@18180-18410 girls@18410-18800 watched@18800-19350 us@19350-19500 and@19500-19730 "
            + "waited@19730-20170 for@20170-20900 the@20900-20900 crumbs@20900-21620 to@21620-21860 fall.@21860-22720";

    static final long[] A_PAUSES = {0, 141, 915, 1451, 1827, 2346, 2759, 2896, 5146, 6254, 6892, 7419, 7797, 8315, 9416, 9560, 10399, 10943, 13157, 14314, 15164, 15704, 16055, 16605, 18137, 18710, 22286, 23246};
    static final long[] B_PAUSES = {0, 143, 1088, 1632, 1988, 2531, 6062, 7173, 7810, 8340, 8702, 9276, 13307, 14451, 15966, 16534, 16920, 17433, 21723, 22682};

    public static void main(String[] a) {
        TwoListens t = TwoListens.merge(words(A_FAST), words(A_WHISPER), pauses(A_PAUSES));
        covers("A: the three ums nobody wrote down", t, 1451, 1827, 7419, 7797, 15704, 16055);
        check("A: every word is still there", kept(t).equals(plain(A_WHISPER)), kept(t));
        t = TwoListens.merge(words(B_FAST), words(B_WHISPER), pauses(B_PAUSES));
        covers("B: three written ums, cut where the sound is", t, 1632, 1988, 8340, 8702, 16534, 16920);
        check("B: every word is still there", kept(t).equals(plain(B_WHISPER)), kept(t));
        t = TwoListens.merge(words(B_FAST), words(B_WHISPER.replaceAll("um,@\\d+-\\d+ ", "")), pauses(B_PAUSES));
        covers("B with Whisper dropping them: the same three", t, 1632, 1988, 8340, 8702, 16534, 16920);
        check("times are the fast engine's", words(A_FAST).get(0).endMs == t.words.get(0).endMs - 150, t.words.get(0).endMs);

        // No pauses known (music under the voice, a silent failure): only what is written is marked.
        t = TwoListens.merge(words(A_FAST), words(A_WHISPER), pauses());
        check("no pauses, nothing written: nothing marked", t.marked == 0, cuts(t));
        t = TwoListens.merge(words(B_FAST), words(B_WHISPER), pauses());
        check("no pauses: the written ums", t.marked == 3, cuts(t));

        // Real words that look like an um from outside.
        long[] p = {500, 900, 1200, 1700};
        t = TwoListens.merge(words("he@0-200 said@200-480 know@920-1180 i@1720-1800 won't@1800-2100"),
                words("he@0-200 said,@200-480 no,@900-1200 I@1700-1800 won't@1800-2100"), pauses(p));
        check("a lone \"no\" heard as \"know\" stays", t.marked == 0 && kept(t).equals("he said, no, I won't"), cuts(t) + " | " + kept(t));
        t = TwoListens.merge(words("he@0-200 said@200-480 i@1720-1800 won't@1800-2100"),
                words("he@0-200 said,@200-480 no,@900-1200 I@1700-1800 won't@1800-2100"), pauses(p));
        check("a word only Whisper heard stays", t.marked == 0, cuts(t));
        t = TwoListens.merge(words("he@0-200 said@200-480 no@920-1180 i@1720-1800 won't@1800-2100"),
                words("he@0-200 said,@200-480 I@1700-1800 won't@1800-2100"), pauses(p));
        check("a \"no\" Whisper missed is not cut", t.marked == 0, cuts(t));
        t = TwoListens.merge(words("two@0-200 sales@520-880 and@1720-1800 a@1800-2100"),
                words("two@0-200 sails@500-900 and@1700-1800 a@1800-2100"), pauses(200, 500, 900, 1700));
        check("one word spelled two ways stays, once", t.marked == 0 && kept(t).equals("two sails and a"), cuts(t) + " | " + kept(t));
        t = TwoListens.merge(words("well@0-300 we@920-1050 left@1060-1180 it@1720-1900 there@1900-2200 then@3000-3300"),
                words("well@0-300 then@3000-3300"), pauses(500, 900, 1200, 1700, 2250, 2950));
        check("a passage Whisper skipped is not a row of ums", t.marked == 0, cuts(t));
        t = TwoListens.merge(words("look@0-300 there@9000-9300"), words("look@0-300 there@9000-9300"), pauses(300, 4000, 4300, 9000));
        check("a bang far from any speech is part of the film", t.marked == 0, cuts(t));
        t = TwoListens.merge(words("write@0-300 it@300-500 down@500-900"), words("Right@0-300 it@300-500 down@500-900"), pauses());
        check("\"right\" misheard is not cut", t.marked == 0, cuts(t));

        System.out.println("\n" + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
