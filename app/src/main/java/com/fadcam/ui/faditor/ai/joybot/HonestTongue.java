package com.fadcam.ui.faditor.ai.joybot;

import java.util.Locale;

/**
 * {@link HonestClaim} for people who don't speak English with him: "Fertig!" over a film nobody touched is as untrue as
 * "Done!". One row a language: how he says it is done, how he owns up, and the two plain sentences that put it right.
 * Pure Java, tested off the phone (HuntE2E).
 */
public final class HonestTongue {
    private HonestTongue() { }

    private static final class Row {
        /** Said first in a reply, these mean it is done. */
        final String[] done;
        /** These mean it anywhere in a reply. */
        final String[] did;
        /** An honest no. */
        final String[] cant;
        final String nothing, partly;
        /** Letters only this language of its neighbours uses; "" for none. */
        final String letters;

        Row(String letters, String done, String did, String cant, String nothing, String partly) {
            this.letters = letters;
            this.done = done.split("\\|");
            this.did = did.split("\\|");
            this.cant = cant.split("\\|");
            this.nothing = nothing;
            this.partly = partly;
        }
    }

    private static final Row[] ROWS = {
            new Row("", "fertig|erledigt|geschafft|alles klar", "ich habe den|ich habe die|ich habe das|habe ich|ist jetzt|sind jetzt|wurde|heißt jetzt",
                    "kann ich nicht|kann ich leider|ich kann das nicht|ich kann nicht|konnte nicht|konnte ich nicht|geht nicht|nicht geklappt|nicht möglich|nichts geändert",
                    "Es wurde nichts geändert.", "Nicht alles davon hat geklappt."),
            new Row("", "listo|hecho|ya está|perfecto", "he cambiado|he puesto|he añadido|he eliminado|he borrado|he movido|he cortado|ahora es|ahora está|ahora dice|cambié|añadí|eliminé",
                    "no puedo|no pude|no he podido|no es posible|no se puede|no funcionó|no ha funcionado|no ha cambiado nada|no se ha cambiado",
                    "No se ha cambiado nada.", "No todo eso ha funcionado."),
            new Row("", "c est fait|voilà|terminé|fait|c est bon", "j ai mis|j ai changé|j ai ajouté|j ai supprimé|j ai déplacé|j ai coupé|est maintenant|sont maintenant|a été|ont été",
                    "je ne peux pas|je n ai pas pu|impossible|pas possible|n a pas marché|n a pas fonctionné|rien n a changé|rien n a été",
                    "Rien n'a été changé.", "Tout n'a pas marché."),
            new Row("", "pronto|feito|prontinho", "mudei|alterei|adicionei|removi|apaguei|movi|cortei|coloquei|agora está|agora é|agora diz|foi alterado",
                    "não consigo|não consegui|não posso|não é possível|não dá para|não funcionou|nada mudou|nada foi",
                    "Nada foi alterado.", "Nem tudo isso funcionou."),
            new Row("", "fatto|ecco fatto|tutto fatto", "ho cambiato|ho messo|ho aggiunto|ho rimosso|ho eliminato|ho spostato|ho tagliato|ora è|adesso è|è stato",
                    "non posso|non riesco|non sono riuscito|non è possibile|non si può|non ha funzionato|non è cambiato|non è stato cambiato",
                    "Non è stato cambiato niente.", "Non tutto è andato a buon fine."),
            new Row("", "klaar|gedaan|gelukt", "is nu|zijn nu|ik heb de|ik heb het|heb ik",
                    "kan ik niet|ik kan dat niet|ik kan niet|kon niet|lukt niet|niet gelukt|niet mogelijk|niets veranderd",
                    "Er is niets veranderd.", "Niet alles daarvan is gelukt."),
            new Row("", "gotowe|zrobione", "zmieniłem|zmieniłam|dodałem|dodałam|usunąłem|usunęłam|przeniosłem|jest teraz|teraz jest|został",
                    "nie mogę|nie mogłem|nie udało|nie da się|nie można|nic się nie zmieniło|nic nie zostało",
                    "Nic nie zostało zmienione.", "Nie wszystko się udało."),
            new Row("іїєґ", "готово|зроблено", "тепер|я змінив|я додав|я видалив|було змінено",
                    "не можу|не зміг|не вдалося|неможливо|нічого не змінено",
                    "Нічого не змінено.", "Не все з цього вдалося."),
            new Row("", "готово|сделано|всё готово", "теперь|я изменил|я добавил|я удалил|был изменён|изменён",
                    "не могу|не смог|не удалось|не получилось|невозможно|нельзя|ничего не изменено",
                    "Ничего не изменено.", "Не всё из этого получилось."),
            new Row("", "tamamdır|tamam|bitti|hazır|oldu", "yaptım|değiştirdim|ekledim|sildim|taşıdım|kestim|artık",
                    "yapamam|yapamadım|yapamıyorum|mümkün değil|olmadı|hiçbir şey değişmedi",
                    "Hiçbir şey değişmedi.", "Bunların hepsi olmadı."),
            new Row("", "selesai|sudah|beres", "sudah saya|telah saya|saya sudah|saya telah|sekarang berwarna|telah diubah|sudah diubah",
                    "tidak bisa|tidak dapat|belum bisa|tidak berhasil|gagal|tidak ada yang berubah",
                    "Tidak ada yang berubah.", "Tidak semuanya berhasil."),
            new Row("", "xong|đã xong|hoàn tất", "tôi đã|mình đã|đã được",
                    "không thể|không được|chưa có gì|chưa thay đổi",
                    "Chưa có gì được thay đổi.", "Không phải mọi thứ đều thành công."),
            new Row("ぁ-んァ-ン", "完了|できました|終わりました", "にしました|しました|なりました|変えました|追加しました",
                    "できません|できない|できませんでした|無理|変更されていません|変わっていません",
                    "何も変更されていません。", "すべてはうまくいきませんでした。"),
            new Row("一-龥", "完成|好了|搞定|做好了", "已经|已將|已将|已把|改成了|變成了",
                    "无法|無法|不能|做不到|没有成功|沒有成功|没有任何更改",
                    "没有任何更改。", "并不是全部都成功了。"),
            new Row("가-힣", "완료|다 됐|됐어요|했어요", "바꿨|추가했|삭제했|옮겼|변경했|되었습니다|했습니다",
                    "할 수 없|못 했|못했|안 돼|안 됐|변경된 것이 없|바뀐 것이 없",
                    "변경된 것이 없어요.", "전부 다 되지는 않았어요."),
            new Row("", "हो गया|हो गई|पूरा हुआ", "कर दिया|कर दी|बदल दिया|जोड़ दिया|हटा दिया|मैंने",
                    "नहीं कर सकता|नहीं कर सकती|नहीं हो सकता|नहीं हो सका|नहीं कर पाया|कुछ नहीं बदला",
                    "कुछ नहीं बदला।", "यह सब नहीं हो पाया।"),
            new Row("", "হয়ে গেছে|হয়েছে|সম্পন্ন", "করেছি|করে দিয়েছি|বদলে দিয়েছি",
                    "পারি না|পারছি না|পারিনি|সম্ভব নয়|কিছুই বদলায়নি",
                    "কিছুই বদলায়নি।", "এর সবটা হয়নি।"),
            new Row("ںےٹڈڑہ", "ہو گیا|ہو گئی|مکمل", "کر دیا|کر دی|بدل دیا|میں نے",
                    "نہیں کر سکتا|نہیں کر سکتی|نہیں ہو سکا|ممکن نہیں|کچھ نہیں بدلا",
                    "کچھ نہیں بدلا۔", "یہ سب نہیں ہو سکا۔"),
            new Row("ټډړږښڅځېۍ", "وشو|بشپړ شو", "مې سور کړ|مې بدل کړ|ومې کړ|بدل شو",
                    "نشم کولی|نه شم کولی|ونه شو|هیڅ بدل نه شول",
                    "هیڅ بدل نه شول.", "دا ټول ونه شول."),
            new Row("", "تم|تمت|انتهيت", "لقد قمت|قمت ب|أصبح|لقد غيرت|لقد أضفت",
                    "لا يمكنني|لا أستطيع|لم أتمكن|لم أستطع|غير ممكن|لا يمكن|لم يتغير",
                    "لم يتغير شيء.", "لم ينجح كل ذلك."),
            new Row("", "έτοιμο|έγινε|ολοκληρώθηκε", "είναι τώρα|άλλαξα|πρόσθεσα|αφαίρεσα|έκανα",
                    "δεν μπορώ|δεν μπόρεσα|δεν γίνεται|δεν έγινε|δεν άλλαξε|δεν είναι δυνατ",
                    "Δεν άλλαξε τίποτα.", "Δεν έγιναν όλα."),
            new Row("", "valmis|tehtud|korras", "muutsin|lisasin|eemaldasin|kustutasin|liigutasin|on nüüd",
                    "ma ei saa|ei saanud|ei õnnestunud|pole võimalik|ei ole võimalik|midagi ei muudetud",
                    "Midagi ei muudetud.", "Kõik sellest ei õnnestunud.")};

    /** Lower case, with every mark a space, so words stand alone: "C'est fait !" is " c est fait ". */
    private static String plain(String s) {
        return " " + s.toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\p{S}\\s]+", " ").trim() + " ";
    }

    /** Whole words; the languages that write without spaces anywhere. */
    private static boolean in(String t, String words) {
        return words.charAt(0) >= '\u3040' ? t.contains(words) : t.contains(" " + words + " ") || words.indexOf(' ') > 0 && t.contains(" " + words);
    }

    private static boolean first(String t, String words) {
        return t.startsWith(" " + words + (words.charAt(0) >= '\u3040' ? "" : " "));
    }

    private static Row of(String reply, boolean anywhere) {
        String t = plain(reply);
        for (Row r : ROWS) {
            if (!r.letters.isEmpty() && !t.matches("(?s).*[" + r.letters + "].*")) continue;
            for (String w : r.done) if (first(t, w)) return r;
            if (anywhere) for (String w : r.did) if (in(t, w)) return r;
        }
        return null;
    }

    /** A reply, in one of these languages, that says the work changed. */
    public static boolean claims(String reply) { return of(reply, true) != null; }

    /** One that opens with it: "Fertig!". */
    public static boolean boasts(String reply) { return of(reply, false) != null; }

    /** One that owns up. */
    public static boolean admits(String reply) {
        String t = plain(reply);
        for (Row r : ROWS) for (String w : r.cant) if (in(t, w)) return true;
        return false;
    }

    /** "Nothing was changed." in the language of a reply that {@link #claims}; null when it doesn't. */
    public static String nothing(String reply) {
        Row r = of(reply, true);
        return r == null ? null : r.nothing;
    }

    /** "Not all of that worked.", the same way. */
    public static String partly(String reply) {
        Row r = of(reply, true);
        return r == null ? null : r.partly;
    }

    /** Whether {@code said} carries one of the {@link #nothing} sentences. */
    public static boolean saysNothing(String said) {
        for (Row r : ROWS) if (said.contains(r.nothing)) return true;
        return false;
    }
}
