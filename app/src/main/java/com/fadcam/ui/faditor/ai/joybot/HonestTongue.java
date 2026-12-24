package com.fadcam.ui.faditor.ai.joybot;

import java.util.Locale;

/**
 * {@link HonestClaim} for people who don't speak English with him: "Fertig!" over a film nobody touched is as untrue as
 * "Done!". One row a language (the first that fits wins; a word that ends in a space stands alone): how he says it is done, how he owns up, and the two plain sentences that put it right.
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
        /** Letters only this language of its neighbours uses; "" for none. After "^": letters it never uses. */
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
            new Row("", "fertig|erledigt|geschafft", "ich habe den|ich habe die|ich habe das|habe ich|ist jetzt|sind jetzt|wurde|heißt jetzt|wurden|ist nun|sind nun|ich habe deinen|ich habe deine|ich habe dein|ich habe alle",
                    "kann ich nicht|kann ich leider|ich kann das nicht|ich kann nicht|konnte nicht|konnte ich nicht|geht nicht|nicht geklappt|nicht möglich|nichts geändert|nicht geändert|wurde nicht|wurden nicht|nicht verändert|fehlgeschlagen",
                    "Es wurde nichts geändert.", "Nicht alles davon hat geklappt."),
            new Row("", "listo|hecho|ya está", "he cambiado|he puesto|he añadido|he eliminado|he borrado|he movido|he cortado|ahora es |ahora está|ahora dice |he modificado|he agregado|agregué|se ha cambiado|se ha añadido|se ha eliminado|se cambió|moví|puse|terminé de|cambié|añadí|eliminé",
                    "no puedo|no pude|no he podido|no es posible|no se puede|no funcionó|no ha funcionado|no ha cambiado nada|no se ha cambiado|no he cambiado|no cambié|no se cambió|ningún cambio|falló",
                    "No se ha cambiado nada.", "No todo eso ha funcionado."),
            new Row("", "c est fait|voilà c est|terminé|fait", "j ai mis|j ai modifié|j ai rendu|est désormais|sont désormais|j ai changé|j ai ajouté|j ai supprimé|j ai déplacé|j ai coupé|est maintenant|sont maintenant|a été|ont été",
                    "je ne peux pas|je n ai pas pu|impossible|pas possible|n a pas marché|n a pas fonctionné|rien n a changé|rien n a été|n a été faite|n a pas été|n ont pas été|aucun changement|aucune modification|a échoué",
                    "Rien n'a été changé.", "Tout n'a pas marché."),
            new Row("", "fatto|ecco fatto|tutto fatto", "ho cambiato|ho messo|ho aggiunto|ho rimosso|ho eliminato|ho spostato|ho tagliato|ora è|adesso è|è stato|è stata|sono stati|sono state|è ora|sono ora|ho modificato|ho reso|ho impostato",
                    "non posso|non riesco|non sono riuscito|non è possibile|non si può|non ha funzionato|non è cambiato|non è stato|non è stata|non ho cambiato|non ho modificato|non ho aggiunto|nessuna modifica",
                    "Non è stato cambiato niente.", "Non tutto è andato a buon fine."),
            new Row("", "pronto|feito|prontinho", "mudei|alterei|adicionei|removi|apaguei|movi|cortei|coloquei|agora está|agora é|agora diz|foi alterad|foram alterad|foi adicionad|foi removid|troquei|modifiquei",
                    "não consigo|não consegui|não posso|não é possível|não dá para|não funcionou|nada mudou|nada foi|não alterei|não mudei|não foi alterad|não foram alterad|nenhuma alteração|falhou",
                    "Nada foi alterado.", "Nem tudo funcionou."),
            new Row("", "klaar|gedaan|gelukt", "is nu |zijn nu |ik heb de|ik heb het|ik heb je|ik heb alle|is aangepast|is gewijzigd|is veranderd|is toegevoegd|is verwijderd|heb ik",
                    "kan ik niet|ik kan dat niet|ik kan niet|kon niet|lukt niet|niet gelukt|niet mogelijk|niets veranderd|niet veranderd|niet gewijzigd|niet aangepast|is mislukt",
                    "Er is niets veranderd.", "Niet alles daarvan is gelukt."),
            new Row("", "gotowe|zrobione", "zmieniłem|zmieniłam|dodałem|dodałam|usunąłem|usunęłam|przeniosłem|jest teraz|teraz jest|została |zostały |zostało zmieni|został zmieni|został doda|został usuni|został przeni|zmieniono|dodano|usunięto|ustawiłem|ustawiłam",
                    "nie mogę|nie mogłem|nie udało|nie da się|nie można|nic się nie zmieniło|nic nie zostało|nie został|nie zmienił|nic nie zmienił",
                    "Nic nie zostało zmienione.", "Nie wszystko się udało."),
            new Row("іїєґ", "готово|зроблено", "заголовок тепер |текст тепер |кліп тепер |відео тепер |я змінив|я додав|я видалив|я змінила|я додала|я видалила|змінено|додано|видалено",
                    "не можу|не зміг|не вдалося|неможливо|не вийшло|не змінено|не змінив|не змінила|нічого не змін",
                    "Нічого не змінено.", "Не все з цього вдалося."),
            new Row("", "зроблено", "заголовок тепер |текст тепер |кліп тепер |відео тепер |я змінив|я змінила|змінено|додано|видалено", "не вийшло|не змінено|не змінив|не змінила", "Нічого не змінено.", "Не все з цього вдалося."),
            new Row("", "готово|сделано|всё готово|все готово", "заголовок теперь|текст теперь|клип теперь|видео теперь|музыка теперь|я изменил|я добавил|я удалил|изменён|изменен|изменена|изменено|изменены|добавлен|добавлена|добавлено|добавлены|удалён|удален|удалена|удалено|удалены",
                    "не могу|не смог|не удалось|не получилось|невозможно|нельзя|ничего не измен|не изменён|не изменен|не изменил|не был|не вышло",
                    "Ничего не изменено.", "Не всё из этого получилось."),
            new Row("", "tamamdır|tamamlandı|bitti|hazır|oldu", "yaptım|değiştirdim|ekledim|sildim|taşıdım|kestim|oldu|yapıldı|değiştirildi|eklendi|silindi|taşındı|başlık artık|metin artık|klip artık|video artık",
                    "yapamam|yapamadım|yapamıyorum|mümkün değil|olmadı|değişmedi|değiştirilmedi|değiştiremedim|değiştirmedim|başarısız|hiçbir şey değişmedi",
                    "Hiçbir şey değişmedi.", "Bunların bir kısmı olmadı."),
            new Row("", "selesai|beres|sudah selesai|sudah siap|sudah beres", "sudah saya|telah saya|saya sudah|saya telah|sekarang berwarna|telah diubah|berhasil diubah|berhasil ditambahkan|berhasil dihapus|telah ditambahkan|telah dihapus|judulnya sekarang|sudah diubah",
                    "tidak bisa|tidak dapat|belum bisa|tidak berhasil|gagal|tidak ada yang berubah|belum diubah|tidak diubah",
                    "Tidak ada yang berubah.", "Tidak semuanya berhasil."),
            new Row("", "xong|đã xong|hoàn tất", "tôi đã|mình đã|đã được|đã đổi|đã thay đổi|đã thêm|đã xóa|đã xoá|đã chuyển|đã cắt|giờ có màu",
                    "không thể|không được|chưa có gì|chưa thay đổi",
                    "Chưa có gì được thay đổi.", "Không phải mọi thứ đều thành công."),
            new Row("ぁ-んァ-ン", "完了しました|完了です|完了 |完成し|完成で|できました|終わりました", "にしました|しました|なりました|変えました|追加しました|おきました|にしたよ|変えたよ",
                    "失敗しました|うまくいきません|していません|できません|できない|できませんでした|無理|変更されていません|変わっていません",
                    "何も変更されていません。", "一部、うまくいかなかったものがあります。"),
            new Row("變經將標題無沒刪", "已完成|完成了|完成啦|完成 |好了|搞定|做好了", "已经|已經|变成了|已改|已更改|已更新|已添加|已删除|已刪除|已移动|已设|已設|改为了|改為了|现在是|現在是|已將|已将|已把|改成了|變成了",
                    "无法|無法|我不能|失败|失敗|未能|没能|沒能|没有改|沒有改|还没有|還沒有|沒有任何更改|做不到|没有成功|沒有成功|没有任何更改",
                    "沒有任何更改。", "並不是全部都成功了。"),
            new Row("一-龥", "已完成|完成了|完成啦|完成 |好了|搞定|做好了", "已经|已經|变成了|已改|已更改|已更新|已添加|已删除|已刪除|已移动|已设|已設|改为了|改為了|现在是|現在是|已將|已将|已把|改成了|變成了",
                    "无法|無法|我不能|失败|失敗|未能|没能|沒能|没有改|沒有改|还没有|還沒有|沒有任何更改|做不到|没有成功|沒有成功|没有任何更改",
                    "没有任何更改。", "并不是全部都成功了。"),
            new Row("가-힣", "완료했|완료됐|완료되었|다 됐|됐어요|했어요", "바꿨|추가했|삭제했|옮겼|변경했|되었습니다|되었어요|됐습니다|됐어요|바뀌었|바뀠|적용했|이제 빨간",
                    "할 수 없|못 했|못했|안 돼|안 됐|변경된 것이 없|바뀐 것이 없|지 않았|실패|안 됩니다",
                    "변경된 것이 없어요.", "전부 다 되지는 않았어요."),
            new Row("", "हो गया|हो गई|पूरा हुआ", "कर दिया|कर दी|बदल दिया|जोड़ दिया|हटा दिया|बदल दी|जोड़ दी|हटा दी|कर दिए|हो गया|हो गई|हो गए|शीर्षक अब|टाइटल अब|रंग अब|टेक्स्ट अब",
                    "नहीं कर सकता|नहीं कर सकती|नहीं हो सकता|नहीं हो सका|नहीं कर पाया|नहीं बदला|नहीं हो पाया|नहीं हो पाई|नहीं हो पाए|नहीं कर पाई|संभव नहीं|नहीं किया|नहीं हुआ",
                    "कुछ नहीं बदला।", "इनमें से कुछ काम नहीं हो पाए।"),
            new Row("", "হয়ে গেছে|হয়েছে|সম্পন্ন", "করা হয়েছে|হয়ে গেছে|দিয়েছি|শিরোনামটি এখন|করেছি|করে দিয়েছি|বদলে দিয়েছি",
                    "পারি না|পারছি না|পারিনি|সম্ভব নয়|কিছুই বদলায়নি",
                    "কিছুই বদলায়নি।", "এর সবটা হয়নি।"),
            new Row("ںےٹڈڑہ", "ہو گیا|ہو گئی|ہوگیا|ہوگئی|مکمل", "کر دیا|کر دی|بدل دیا|کردیا|کردی|ہو گیا|ہو گئی|ہوگیا|ہوگئی|بدل دی|عنوان اب",
                    "نہیں کر سکتا|نہیں کر سکتی|نہیں ہو سکا|ممکن نہیں|نہیں ہو سکتا|نہیں کر سکا|نہیں ہوا|نہیں کیا|کچھ نہیں بدلا",
                    "کچھ نہیں بدلا۔", "ان میں سے کچھ کام نہیں ہو سکے۔"),
            new Row("", "وشو|بشپړ شو", "مې سور کړ|مې بدل کړ|ومې کړ|بدل شو|بدل کړ|سرلیک اوس",
                    "نشم کولی|نه شم کولی|ونه شو|هیڅ بدل نه شول|هیڅ شی بدل نه شو|نشم کولای|نه شم کولای",
                    "هیڅ شی بدل نه شو.", "ځینې یې ونه شول."),
            new Row("^ںےٹڈڑہکگچپی", "تم|تمت|انتهيت", "تم تغيير|تمت إضافة|تمت إزالة|تم حذف|تم إضافة|تم تعديل|تم نقل|تم تحديث|لقد تم|لقد غيّرت|أصبحت|قمت ب|أصبح|لقد غيرت|لقد أضفت",
                    "لا يمكنني|لا أستطيع|لم أتمكن|لم أستطع|غير ممكن|لا يمكن|لم يتغير|لم يتم|لم أغير|لم أغيّر|تعذر|تعذّر|فشل",
                    "لم يتغير شيء.", "لم ينجح كل ذلك."),
            new Row("", "έτοιμο|έγινε|ολοκληρώθηκε", "είναι τώρα|άλλαξα|πρόσθεσα|αφαίρεσα|έκανα|είναι πλέον|άλλαξε σε|έβαλα|διέγραψα|μετακίνησα",
                    "δεν μπορώ|δεν μπόρεσα|δεν γίνεται|δεν έγινε|δεν άλλαξε|δεν άλλαξα|δεν έκανα|δεν πρόσθεσα|απέτυχε|δεν είναι δυνατ",
                    "Δεν άλλαξε τίποτα.", "Δεν έγιναν όλα."),
            new Row("", "valmis|tehtud", "muutsin|lisasin|eemaldasin|kustutasin|liigutasin|on nüüd|on muudetud|on lisatud|on eemaldatud|tegin|panin",
                    "ma ei saa|ei saanud|ei õnnestunud|pole võimalik|ei ole võimalik|midagi ei muud|ei muutnud|ei muudetud|ei õnnestu|ebaõnnestus",
                    "Midagi ei muudetud.", "Osa sellest ei õnnestunud.")};

    /** Lower case, with every mark a space, so words stand alone: "C'est fait !" is " c est fait ". */
    private static String plain(String s) {
        return " " + java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC).toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\p{S}\\s\\p{Z}\\uFE0F]+", " ").trim() + " ";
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
            boolean not = r.letters.startsWith("^");
            if (!r.letters.isEmpty() && t.matches("(?s).*[" + (not ? r.letters.substring(1) : r.letters) + "].*") == not) continue;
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
