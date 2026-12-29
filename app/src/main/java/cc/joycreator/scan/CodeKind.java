package cc.joycreator.scan;

import com.google.zxing.BarcodeFormat;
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
import com.google.zxing.client.result.WifiParsedResult;

import java.net.URI;
import java.util.Locale;

/** What sort of thing a code is, and the part of it a person looks for. Knows nothing of Android. */
public final class CodeKind {

    public enum Kind { WORDS, LINK, WIFI, PHONE, MESSAGE, EMAIL, PLACE, PERSON, EVENT, PRODUCT, BOOK }

    public final Kind kind;
    /** The site, the network, the name; null when the words say it themselves. */
    public final String big;
    /** The web page of a link. */
    public final String link;
    /** Its parts; null for words and links. */
    public final ParsedResult parts;

    private CodeKind(Kind kind, String big, String link, ParsedResult parts) {
        this.kind = kind;
        this.big = big == null || big.trim().isEmpty() ? null : big.trim();
        this.link = link;
        this.parts = parts;
    }

    public static CodeKind of(String words, String format) {
        String link = CodeWords.link(words);
        if (link != null) return new CodeKind(Kind.LINK, site(link), link, null);
        ParsedResult p;
        try {
            p = ResultParser.parseResult(new Result(words, null, null, BarcodeFormat.valueOf(format)));
        } catch (RuntimeException half) {               // half a contact card, a format nobody knows: words, then
            p = null;
        }
        if (p instanceof WifiParsedResult) return new CodeKind(Kind.WIFI, ((WifiParsedResult) p).getSsid(), null, p);
        if (p instanceof TelParsedResult) return new CodeKind(Kind.PHONE, ((TelParsedResult) p).getNumber(), null, p);
        if (p instanceof SMSParsedResult) return new CodeKind(Kind.MESSAGE, all(((SMSParsedResult) p).getNumbers()), null, p);
        if (p instanceof EmailAddressParsedResult) return new CodeKind(Kind.EMAIL, all(((EmailAddressParsedResult) p).getTos()), null, p);
        if (p instanceof GeoParsedResult) return new CodeKind(Kind.PLACE, at((GeoParsedResult) p), null, p);
        if (p instanceof AddressBookParsedResult) {
            AddressBookParsedResult who = (AddressBookParsedResult) p;
            String name = all(who.getNames());
            return new CodeKind(Kind.PERSON, name != null ? name : who.getOrg(), null, p);
        }
        if (p instanceof CalendarParsedResult) return new CodeKind(Kind.EVENT, ((CalendarParsedResult) p).getSummary(), null, p);
        if (p instanceof ISBNParsedResult) return new CodeKind(Kind.BOOK, null, null, p);
        if (p instanceof ProductParsedResult) return new CodeKind(Kind.PRODUCT, null, null, p);
        return new CodeKind(Kind.WORDS, null, null, null);      // other apps' own links too: a code may not start those
    }

    /** A network's password; null when it has none, or this is no network. */
    public String password() {
        if (kind != Kind.WIFI) return null;
        String p = ((WifiParsedResult) parts).getPassword();
        return p == null || p.isEmpty() || security().contains("NOPASS") ? null : p;
    }

    /** WPA, WPA2, SAE, WEP, WPA2-EAP... in capitals; empty when it does not say. */
    public String security() {
        String s = kind == Kind.WIFI ? ((WifiParsedResult) parts).getNetworkEncryption() : null;
        return s == null ? "" : s.toUpperCase(Locale.ROOT);
    }

    public static String at(GeoParsedResult g) { return String.format(Locale.ROOT, "%.6f,%.6f", g.getLatitude(), g.getLongitude()); }

    /** Where a link really goes: "https://bank.example@evil.example" goes to evil.example. */
    private static String site(String link) {
        try {
            return new URI(link).getHost();
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }

    private static String all(String[] s) { return s == null || s.length == 0 ? null : String.join(", ", s); }
}
