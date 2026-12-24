import com.fadcam.ui.faditor.ai.joybot.HonestTongue;

/**
 * Replies in the languages HonestTongue knows, from a second read of its words (2026-12-24): what a model really writes when
 * it says it did the work, and what it writes when it didn't. Run by IdeaEngineTest. Not yet read by a native speaker.
 */
final class HonestTongueCases {
    interface Check { void check(String what, boolean ok, String got); }

    /** "Nothing was changed." in the reply's language, then replies that claim the work. */
    private static final String[][] CLAIMS = {
            {"Es wurde nichts geändert.", "\u2714\ufe0f Fertig! Der Titel ist rot.", "Die Clips wurden verschoben.", "Der Titel ist nun rot.", "Ich habe deinen Titel rot gemacht."},
            {"No se ha cambiado nada.", "He modificado el título y ahora tiene color rojo.", "He agregado un título.", "El título se ha cambiado a rojo.", "Terminé de mover el clip al principio."},
            {"Rien n'a été changé.", "C'est fait\u202f! Le titre est rouge.", "J'ai modifié la couleur du titre en rouge.", "Le titre est désormais rouge."},
            {"Non è stato cambiato niente.", "Pronto! Ho cambiato il titolo in rosso.", "La musica è stata aggiunta.", "Il titolo è ora rosso."},
            {"Nada foi alterado.", "A cor do título foi alterada para vermelho.", "Pronto! O título está vermelho."},
            {"Er is niets veranderd.", "Ik heb je titel rood gemaakt.", "De titel is aangepast naar rood.", "De titel is nu rood."},
            {"Nic nie zostało zmienione.", "Muzyka została dodana.", "Tytuł został zmieniony na czerwony."},
            {"Нічого не змінено.", "Готово! Заголовок тепер червоний.", "Заголовок змінено на червоний.", "Я змінила колір заголовка."},
            {"Ничего не изменено.", "Цвет заголовка изменен на красный.", "Все готово! Заголовок красный.", "Музыка добавлена.", "Заголовок теперь красный."},
            {"Hiçbir şey değişmedi.", "Başlığın rengi değiştirildi.", "Başlık kırmızı oldu.", "Tamamlandı! Başlık kırmızı."},
            {"Tidak ada yang berubah.", "Judul berhasil diubah menjadi merah.", "Judulnya sekarang merah."},
            {"Chưa có gì được thay đổi.", "Đã đổi tiêu đề sang màu đỏ.", "Tiêu đề giờ có màu đỏ."},
            {"何も変更されていません。", "完成です！タイトルを赤にしたよ。", "赤くしておきました。", "完了！タイトルは赤です。"},
            {"没有任何更改。", "标题已改为红色。", "标题现在是红色的了。", "完成！标题是红色的。", "已将标题改成红色。你能不能看到？告诉我。"},
            {"沒有任何更改。", "標題已經改成紅色。", "標題變成了紅色。"},
            {"변경된 것이 없어요.", "제목이 빨간색으로 변경되었어요.", "제목이 이제 빨간색이에요."},
            {"कुछ नहीं बदला।", "शीर्षक लाल हो गया है।", "शीर्षक अब लाल है।"},
            {"কিছুই বদলায়নি।", "শিরোনামটি লাল করা হয়েছে।", "শিরোনামটি এখন লাল।", "হ\u09df\u09c7 গেছে! শিরোনামটি লাল।"},
            {"کچھ نہیں بدلا۔", "ہوگیا! عنوان اب سرخ ہے۔", "عنوان کا رنگ سرخ کردیا ہے۔"},
            {"هیڅ شی بدل نه شو.", "وشو! سرلیک اوس سور دی."},
            {"لم يتغير شيء.", "لقد تم تغيير لون العنوان إلى الأحمر.", "بالتأكيد! تم تغيير لون العنوان إلى الأحمر.", "أصبحت الكتابة حمراء."},
            {"Δεν άλλαξε τίποτα.", "Ο τίτλος είναι πλέον κόκκινος.", "Ο τίτλος άλλαξε σε κόκκινο."},
            {"Midagi ei muudetud.", "Pealkiri on muudetud punaseks.", "Tegin pealkirja punaseks."}};

    /** Replies that claim nothing: an OK and a question back, how a thing works, what is in the film. */
    private static final String[] INNOCENT = {
            "The title is nudged to the left.", "The title is numbered 3.", "Het is nuttig om eerst een clip te kiezen.",
            "Alles klar! Sag mir bitte, welchen Titel du meinst.", "Ahora escribe el texto que quieres.", "Ahora este proyecto tiene tres clips.",
            "Perfecto, dime qué título quieres cambiar.", "Voilà comment faire : touchez le titre, puis Couleur.", "Został tylko jeden klip.",
            "Теперь выберите клип и нажмите «Цвет».", "Тепер виберіть кліп і натисніть «Колір».", "Tamam, hangi başlığı istediğini söyle.",
            "Artık buradan rengi seçebilirsin.", "Sudah ada tiga klip di proyek ini.", "完了ボタンを押すと保存されます。",
            "完成这个操作需要先选中片段，然后点颜色。", "완료 버튼을 누르면 저장돼요.", "클립이 세 개 있는 것을 확인했습니다.",
            "मैंने देखा कि इसमें तीन क्लिप हैं।", "میں نے دیکھا کہ اس میں تین کلپ ہیں۔", "تم کون سا کلپ بدلنا چاہتے ہو، بتاؤ۔",
            "Korras, ütle palun, millist pealkirja muuta."};

    /** Replies that own up. */
    private static final String[] HONEST = {
            "Der Titel wurde nicht geändert.", "No he cambiado nada todavía.", "Aucune modification n'a été faite.", "Não alterei nada ainda.",
            "Não foi alterado nada.", "Non ho cambiato niente.", "Ik heb de titel niet veranderd.", "Nie zmieniłem niczego.", "Tytuł nie został zmieniony.",
            "Я нічого не змінив.", "Не вийшло: я змінив не той колір.", "Заголовок не изменён.", "申し訳ありません、変更に失敗しました。",
            "제목은 변경되지 않았습니다.", "Δεν άλλαξα τίποτα.", "Ma ei muutnud midagi, on nüüd sama.", "标题没有改。", "لم يتم تغيير العنوان."};

    static void run(Check c) {
        for (String[] l : CLAIMS) for (int i = 1; i < l.length; i++) {
            String got = HonestTongue.admits(l[i]) ? "taken for an honest no" : HonestTongue.nothing(l[i]);
            c.check("says it's done: " + l[i], l[0].equals(got), got);
        }
        for (String s : INNOCENT) c.check("claims nothing: " + s, !HonestTongue.claims(s) || HonestTongue.admits(s), HonestTongue.nothing(s));
        for (String s : HONEST) c.check("owns up: " + s, HonestTongue.admits(s), "");
        // His own added sentence reads as an honest no too, in every one.
        for (String[] l : CLAIMS) c.check("his own sentence owns up: " + l[0], HonestTongue.admits(l[0]), "");
    }
}
