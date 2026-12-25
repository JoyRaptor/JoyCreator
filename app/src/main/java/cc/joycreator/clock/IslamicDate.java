package cc.joycreator.clock;

import androidx.annotation.NonNull;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;

/** A day by the Islamic calendar (Umm al-Qura, as Java has it), written in Arabic, in English, or the month in Arabic with 123. */
public final class IslamicDate {

    /** Saved on phones under these names; anything else means the first. */
    public static final String ARABIC = "FULL_ARABIC", MIXED = "MONTH_ARABIC_NUMBERS_ENGLISH", ENGLISH = "FULL_ENGLISH";

    private static final String[] IN_ARABIC = {"محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان",
            "شوال", "ذو القعدة", "ذو الحجة"};
    private static final String[] IN_ENGLISH = {"Muharram", "Safar", "Rabi al-Awwal", "Rabi al-Thani", "Jumada al-Ula", "Jumada al-Thani", "Rajab",
            "Shaban", "Ramadan", "Shawwal", "Dhu al-Qadah", "Dhu al-Hijjah"};

    private IslamicDate() { }

    @NonNull public static String today(@NonNull String way) { return of(LocalDate.now(), way); }

    /** "" for a day the calendar's tables do not reach. */
    @NonNull
    public static String of(@NonNull LocalDate day, @NonNull String way) {
        int d, m, y;
        try {
            HijrahDate h = HijrahDate.from(day);
            d = h.get(ChronoField.DAY_OF_MONTH);
            m = h.get(ChronoField.MONTH_OF_YEAR) - 1;
            y = h.get(ChronoField.YEAR);
        } catch (DateTimeException e) {
            return "";
        }
        if (ENGLISH.equals(way)) return d + " " + IN_ENGLISH[m] + " " + y;
        if (MIXED.equals(way)) return d + " " + IN_ARABIC[m] + " " + y;
        return arabic(d) + " " + IN_ARABIC[m] + " " + arabic(y);
    }

    private static String arabic(int n) {
        StringBuilder s = new StringBuilder();
        for (char c : Integer.toString(n).toCharArray()) s.append((char) (c - '0' + '٠'));
        return s.toString();
    }
}
