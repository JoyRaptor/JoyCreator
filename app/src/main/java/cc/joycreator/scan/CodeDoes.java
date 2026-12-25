package cc.joycreator.scan;

import android.app.SearchManager;
import android.content.Intent;
import android.net.Uri;
import android.net.wifi.WifiNetworkSuggestion;
import android.os.Build;
import android.provider.CalendarContract;
import android.provider.ContactsContract.Intents.Insert;
import android.provider.ContactsContract.RawContacts;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.fadcam.R;
import com.google.zxing.client.result.AddressBookParsedResult;
import com.google.zxing.client.result.CalendarParsedResult;
import com.google.zxing.client.result.EmailAddressParsedResult;
import com.google.zxing.client.result.GeoParsedResult;
import com.google.zxing.client.result.SMSParsedResult;
import com.google.zxing.client.result.TelParsedResult;
import com.google.zxing.client.result.WifiParsedResult;

import java.util.ArrayList;
import java.util.Collections;

/**
 * What can be done with a code: its name, and the one page of the phone it opens. Every one of these only opens a page that
 * is filled in; calling, sending and saving stay the person's to do there.
 */
public final class CodeDoes {

    private CodeDoes() { }

    /** "Wi-Fi network"; 0 for plain words. */
    @StringRes public static int name(@NonNull CodeKind k) {
        switch (k.kind) {
            case LINK: return R.string.scan_kind_link;
            case WIFI: return R.string.scan_kind_wifi;
            case PHONE: return R.string.scan_kind_phone;
            case MESSAGE: return R.string.scan_kind_message;
            case EMAIL: return R.string.scan_kind_email;
            case PLACE: return R.string.scan_kind_place;
            case PERSON: return R.string.scan_kind_person;
            case EVENT: return R.string.scan_kind_event;
            case PRODUCT: return R.string.scan_kind_product;
            case BOOK: return R.string.scan_kind_book;
            default: return 0;
        }
    }

    /** "Join network"; 0 when there is nothing but to copy it. */
    @StringRes public static int words(@NonNull CodeKind k) {
        switch (k.kind) {
            case LINK: return R.string.scan_open_link;
            case WIFI: return join(k) != null ? R.string.scan_do_join : R.string.scan_do_wifi_page;
            case PHONE: return R.string.scan_do_call;
            case MESSAGE: return R.string.scan_do_message;
            case EMAIL: return R.string.scan_do_email;
            case PLACE: return R.string.scan_do_map;
            case PERSON: return R.string.scan_do_person;
            case EVENT: return R.string.scan_do_event;
            case PRODUCT:
            case BOOK: return R.string.scan_do_look;
            default: return 0;
        }
    }

    /** The phone cannot be handed this network, only shown its own page: the password is to be pasted there. */
    public static boolean byHand(@NonNull CodeKind k) { return k.kind == CodeKind.Kind.WIFI && join(k) == null; }

    /** The page; null for plain words. */
    @Nullable public static Intent page(@NonNull CodeKind k, @NonNull String text) {
        switch (k.kind) {
            case LINK: return new Intent(Intent.ACTION_VIEW, Uri.parse(k.link));
            case WIFI:
                Intent join = join(k);
                return join != null ? join : new Intent(Settings.ACTION_WIFI_SETTINGS);
            case PHONE: return new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", ((TelParsedResult) k.parts).getNumber(), null));
            case MESSAGE:
                SMSParsedResult s = (SMSParsedResult) k.parts;
                return new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", String.join(";", s.getNumbers()), null)).putExtra("sms_body", s.getBody());
            case EMAIL:
                EmailAddressParsedResult m = (EmailAddressParsedResult) k.parts;
                return new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_EMAIL, m.getTos()).putExtra(Intent.EXTRA_CC, m.getCCs())
                        .putExtra(Intent.EXTRA_BCC, m.getBCCs()).putExtra(Intent.EXTRA_SUBJECT, m.getSubject()).putExtra(Intent.EXTRA_TEXT, m.getBody());
            case PLACE:
                String at = CodeKind.at((GeoParsedResult) k.parts);
                return new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at));
            case PERSON: return person((AddressBookParsedResult) k.parts, k.big);
            case EVENT:
                CalendarParsedResult e = (CalendarParsedResult) k.parts;
                Intent i = new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.getStartTimestamp())
                        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, e.isStartAllDay())
                        .putExtra(CalendarContract.Events.TITLE, e.getSummary())
                        .putExtra(CalendarContract.Events.EVENT_LOCATION, e.getLocation())
                        .putExtra(CalendarContract.Events.DESCRIPTION, e.getDescription());
                return e.getEndTimestamp() > 0 ? i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.getEndTimestamp()) : i;
            case PRODUCT:
            case BOOK: return new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text);
            default: return null;
        }
    }

    /** Android's own "add this network?", from Android 11 on, for the kinds of network it takes. */
    @Nullable private static Intent join(CodeKind k) {
        String how = k.security(), pass = k.password();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || how.contains("WEP") || how.contains("EAP")) return null;
        try {
            WifiParsedResult w = (WifiParsedResult) k.parts;
            WifiNetworkSuggestion.Builder b = new WifiNetworkSuggestion.Builder().setSsid(w.getSsid()).setIsHiddenSsid(w.isHidden());
            if (pass != null && (how.contains("SAE") || how.contains("WPA3"))) b.setWpa3Passphrase(pass);
            else if (pass != null) b.setWpa2Passphrase(pass);
            return new Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
                    .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, new ArrayList<>(Collections.singletonList(b.build())));
        } catch (IllegalArgumentException | IllegalStateException e) {      // a password no network could have
            return null;
        }
    }

    private static Intent person(AddressBookParsedResult a, String name) {
        Intent i = new Intent(Insert.ACTION).setType(RawContacts.CONTENT_TYPE).putExtra(Insert.NAME, name)
                .putExtra(Insert.COMPANY, a.getOrg()).putExtra(Insert.JOB_TITLE, a.getTitle()).putExtra(Insert.NOTES, a.getNote());
        put(i, a.getPhoneNumbers(), Insert.PHONE, Insert.SECONDARY_PHONE, Insert.TERTIARY_PHONE);
        put(i, a.getEmails(), Insert.EMAIL, Insert.SECONDARY_EMAIL, Insert.TERTIARY_EMAIL);
        put(i, a.getAddresses(), Insert.POSTAL);
        return i;
    }

    private static void put(Intent i, @Nullable String[] all, String... as) {
        for (int n = 0; all != null && n < all.length && n < as.length; n++) i.putExtra(as[n], all[n]);
    }
}
