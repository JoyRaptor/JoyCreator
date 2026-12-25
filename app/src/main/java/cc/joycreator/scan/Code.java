package cc.joycreator.scan;

import android.app.SearchManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.wifi.WifiNetworkSuggestion;
import android.os.Build;
import android.provider.CalendarContract;
import android.provider.ContactsContract;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.fadcam.R;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.client.result.AddressBookParsedResult;
import com.google.zxing.client.result.CalendarParsedResult;
import com.google.zxing.client.result.EmailAddressParsedResult;
import com.google.zxing.client.result.GeoParsedResult;
import com.google.zxing.client.result.ISBNParsedResult;
import com.google.zxing.client.result.ParsedResult;
import com.google.zxing.client.result.ProductParsedResult;
import com.google.zxing.client.result.ResultParser;
import com.google.zxing.client.result.SMSParsedResult;
import com.google.zxing.client.result.TelParsedResult;
import com.google.zxing.client.result.URIParsedResult;
import com.google.zxing.client.result.WifiParsedResult;
import com.google.zxing.common.HybridBinarizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One code that was read: what it says, what kind of thing that is, and what can be done with it. */
public final class Code {

    private static final Map<DecodeHintType, Object> HARD = new EnumMap<>(DecodeHintType.class);
    static {
        HARD.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        HARD.put(DecodeHintType.POSSIBLE_FORMATS, Arrays.asList(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC,
                BarcodeFormat.PDF_417, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
                BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93));
    }
    /** Schemes that make another app run or read something nobody asked for. */
    private static final List<String> NEVER = Arrays.asList("javascript", "intent", "file", "content", "data", "android-app", "about");

    /** Exactly as it is in the code. */
    @NonNull public final String text;
    @NonNull public final String format;
    /** "Link", "Wi-Fi network"... */
    @StringRes public final int kind;
    @NonNull public final String icon;
    /** The part a person looks for: the site, the network, the name. */
    @NonNull public final String big;
    /** What the button does; 0 when there is nothing but to copy it. */
    @StringRes public final int does;
    @Nullable public final Intent doing;
    /** To be copied first, for a phone that cannot join by itself. */
    @Nullable public final String password;

    private Code(String text, String format, int kind, String icon, String big, int does, Intent doing, String password) {
        this.text = text;
        this.format = format;
        this.kind = kind;
        this.icon = icon;
        this.big = big == null || big.trim().isEmpty() ? text : big.trim();
        this.does = does;
        this.doing = doing;
        this.password = password;
    }

    // ---- reading -------------------------------------------------------------------------------------

    /**
     * From the camera: its brightness only, turned the way the phone is held, because stripes are only read across. Some
     * codes are light on dark, and some lie on their side: those are looked for in turn.
     *
     * @param turn the picture's own turn in degrees
     * @param go   counts the pictures
     */
    @Nullable
    static Code read(@NonNull byte[] light, int w, int h, int turn, int go) {
        boolean flip = turn % 180 != 0;
        if (go % 3 == 2) {                               // on its side
            turn += 90;
            flip = !flip;
        }
        byte[] up = turned(light, w, h, turn % 360);
        LuminanceSource s = new PlanarYUVLuminanceSource(up, flip ? h : w, flip ? w : h, 0, 0, flip ? h : w, flip ? w : h, false);
        return read(go % 3 == 1 ? s.invert() : s);
    }

    /** From a picture; takes its time. */
    @Nullable
    public static Code read(@NonNull Bitmap b) {
        for (int most : new int[]{2000, 1000, 500}) {
            float by = Math.min(1f, most / (float) Math.max(b.getWidth(), b.getHeight()));
            if (by == 1f && most != 500 && Math.max(b.getWidth(), b.getHeight()) <= most / 2) continue;      // the next is the same
            Bitmap s = by == 1f ? b : Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * by)), Math.max(1, Math.round(b.getHeight() * by)), true);
            int w = s.getWidth(), h = s.getHeight();
            int[] px = new int[w * h];
            s.getPixels(px, 0, w, 0, 0, w, h);
            if (s != b) s.recycle();
            LuminanceSource light = new RGBLuminanceSource(w, h, px);
            byte[] side = turned(light.getMatrix(), w, h, 90);
            Code c = read(light);
            if (c == null) c = read(light.invert());
            if (c == null) c = read(new PlanarYUVLuminanceSource(side, h, w, 0, 0, h, w, false));
            if (c != null) return c;
        }
        return null;
    }

    @Nullable
    private static Code read(LuminanceSource light) {
        try {
            Result r = new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(light)), HARD);
            return r.getText() == null || r.getText().isEmpty() ? null : of(r);
        } catch (NotFoundException | RuntimeException e) {       // (a torn code can trip the reader)
            return null;
        }
    }

    /** Clockwise. */
    @NonNull
    static byte[] turned(@NonNull byte[] in, int w, int h, int turn) {
        if (turn == 0) return in;
        byte[] out = new byte[w * h];
        for (int y = 0, i = 0; y < h; y++) {
            for (int x = 0; x < w; x++, i++) {
                int to = turn == 90 ? x * h + h - 1 - y : turn == 180 ? (h - 1 - y) * w + w - 1 - x : (w - 1 - x) * h + y;
                out[to] = in[i];
            }
        }
        return out;
    }

    // ---- what it means -------------------------------------------------------------------------------

    /** One that was read before. */
    @NonNull
    public static Code of(@NonNull String text, @NonNull String format) {
        BarcodeFormat f = BarcodeFormat.QR_CODE;
        try {
            f = BarcodeFormat.valueOf(format);
        } catch (IllegalArgumentException ignored) { }
        return of(new Result(text, null, null, f));
    }

    private static Code of(Result r) {
        String text = r.getText(), format = r.getBarcodeFormat().name();
        ParsedResult p = null;
        try {
            p = ResultParser.parseResult(r);
        } catch (RuntimeException ignored) { }          // half a contact card: words, then

        if (p instanceof URIParsedResult) {
            Uri to = Uri.parse(((URIParsedResult) p).getURI()).normalizeScheme();
            String scheme = to.getScheme() == null ? "" : to.getScheme();
            if (NEVER.contains(scheme)) return words(text, format);
            return new Code(text, format, R.string.scan_kind_link, "link", to.getHost(), R.string.scan_do_open, new Intent(Intent.ACTION_VIEW, to), null);
        }
        if (p instanceof WifiParsedResult) return wifi(text, format, (WifiParsedResult) p);
        if (p instanceof TelParsedResult) {
            String n = ((TelParsedResult) p).getNumber();
            return new Code(text, format, R.string.scan_kind_phone, "call", n, R.string.scan_do_call, new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)), null);
        }
        if (p instanceof SMSParsedResult) {
            SMSParsedResult s = (SMSParsedResult) p;
            String to = join(";", s.getNumbers());
            return new Code(text, format, R.string.scan_kind_message, "sms", to, R.string.scan_do_message,
                    new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", to, null)).putExtra("sms_body", s.getBody()), null);
        }
        if (p instanceof EmailAddressParsedResult) {
            EmailAddressParsedResult m = (EmailAddressParsedResult) p;
            return new Code(text, format, R.string.scan_kind_email, "mail", join(", ", m.getTos()), R.string.scan_do_email,
                    new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_EMAIL, m.getTos()).putExtra(Intent.EXTRA_CC, m.getCCs())
                            .putExtra(Intent.EXTRA_BCC, m.getBCCs()).putExtra(Intent.EXTRA_SUBJECT, m.getSubject()).putExtra(Intent.EXTRA_TEXT, m.getBody()), null);
        }
        if (p instanceof GeoParsedResult) {
            GeoParsedResult g = (GeoParsedResult) p;
            String at = String.format(Locale.US, "%.6f,%.6f", g.getLatitude(), g.getLongitude());
            return new Code(text, format, R.string.scan_kind_place, "place", at, R.string.scan_do_map, new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at)), null);
        }
        if (p instanceof AddressBookParsedResult) return person(text, format, (AddressBookParsedResult) p);
        if (p instanceof CalendarParsedResult) {
            CalendarParsedResult e = (CalendarParsedResult) p;
            Intent i = new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.getStartTimestamp()).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, e.isStartAllDay())
                    .putExtra(CalendarContract.Events.TITLE, e.getSummary()).putExtra(CalendarContract.Events.EVENT_LOCATION, e.getLocation())
                    .putExtra(CalendarContract.Events.DESCRIPTION, e.getDescription());
            if (e.getEndTimestamp() > 0) i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.getEndTimestamp());
            return new Code(text, format, R.string.scan_kind_event, "event", e.getSummary(), R.string.scan_do_event, i, null);
        }
        if (p instanceof ProductParsedResult || p instanceof ISBNParsedResult)
            return new Code(text, format, p instanceof ISBNParsedResult ? R.string.scan_kind_book : R.string.scan_kind_product, "shopping_bag", text,
                    R.string.scan_do_look, new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text), null);
        return words(text, format);
    }

    private static Code words(String text, String format) { return new Code(text, format, R.string.scan_kind_text, "notes", text, 0, null, null); }

    private static Code wifi(String text, String format, WifiParsedResult w) {
        String how = String.valueOf(w.getNetworkEncryption()).toUpperCase(Locale.US), pass = w.getPassword();
        boolean open = pass == null || pass.isEmpty() || how.contains("NOPASS");
        Intent join = null;
        if (Build.VERSION.SDK_INT >= 30 && !how.contains("WEP") && !how.contains("EAP")) {
            try {
                WifiNetworkSuggestion.Builder b = new WifiNetworkSuggestion.Builder().setSsid(w.getSsid()).setIsHiddenSsid(w.isHidden());
                if (!open && (how.contains("SAE") || how.contains("WPA3"))) b.setWpa3Passphrase(pass);
                else if (!open) b.setWpa2Passphrase(pass);
                join = new Intent(Settings.ACTION_WIFI_ADD_NETWORKS).putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST,
                        new ArrayList<>(Collections.singletonList(b.build())));
            } catch (IllegalArgumentException ignored) { }       // a password no network could have
        }
        return new Code(text, format, R.string.scan_kind_wifi, "wifi", w.getSsid(), join == null ? R.string.scan_do_wifi_page : R.string.scan_do_join,
                join == null ? new Intent(Settings.ACTION_WIFI_SETTINGS) : join, open ? null : pass);
    }

    private static Code person(String text, String format, AddressBookParsedResult a) {
        String name = a.getNames() == null || a.getNames().length == 0 ? null : a.getNames()[0];
        Intent i = new Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
                .putExtra(ContactsContract.Intents.Insert.NAME, name).putExtra(ContactsContract.Intents.Insert.COMPANY, a.getOrg())
                .putExtra(ContactsContract.Intents.Insert.JOB_TITLE, a.getTitle()).putExtra(ContactsContract.Intents.Insert.NOTES, a.getNote());
        put(i, a.getPhoneNumbers(), ContactsContract.Intents.Insert.PHONE, ContactsContract.Intents.Insert.SECONDARY_PHONE, ContactsContract.Intents.Insert.TERTIARY_PHONE);
        put(i, a.getEmails(), ContactsContract.Intents.Insert.EMAIL, ContactsContract.Intents.Insert.SECONDARY_EMAIL, ContactsContract.Intents.Insert.TERTIARY_EMAIL);
        put(i, a.getAddresses(), ContactsContract.Intents.Insert.POSTAL);
        return new Code(text, format, R.string.scan_kind_person, "person", name == null ? a.getOrg() : name, R.string.scan_do_person, i, null);
    }

    private static void put(Intent i, String[] all, String... as) {
        for (int n = 0; all != null && n < all.length && n < as.length; n++) i.putExtra(as[n], all[n]);
    }

    private static String join(String by, String[] all) { return all == null ? "" : String.join(by, all); }

    /** "QR code", "EAN 13". */
    @NonNull
    public String formatWords() { return format.equals("QR_CODE") ? "QR code" : format.replace('_', ' '); }
}
