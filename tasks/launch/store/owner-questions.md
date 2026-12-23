# Questions for the owner (store and legal)

Short answers are fine. Each has the lead's suggestion, so "yes to all suggestions" is a valid answer. Nothing goes
public until these are answered and the drafts are approved.

1. **Contact email.** Which email should be on the store page, the privacy policy and Joybot's "report this reply"?
   It is shown to everyone. Suggestion: a new address only for Joy Creator (the drafts use `studio@joycreator.cc`
   as a stand-in; it must really receive mail).

2. **Developer name on Google Play.** What name should appear under the app ("by ...")? It can be a studio name rather
   than your own. Google checks your real identity privately either way. Suggestion: "Joy Creator Studio" or similar.

3. **Personal or organisation account?** A personal account is quickest. An organisation account needs a registered
   business and a D-U-N-S number. Suggestion: personal now.

4. **Your address.** If you ever sell packs, Google shows the developer's address on the store page. Fine with that
   later, or would you want a business address first? (Not needed for the free launch.)

5. **Store category.** Art & Design (JoyBrush first) or Video Players & Editors (Studio first)? Suggestion: Art & Design.

6. **Who is it for?** Ages 13 and over, not designed for children. Including younger ages brings Google's stricter
   Families rules, and Joybot's open AI chat is a problem there. Your children can still use it at home with you.
   Suggestion: 13 and over.

7. **Data safety: declare the optional features?** The form will say Joy Creator sends things only when the person
   uses Joybot, location labels or Remote, or sends a crash report, all optional. Declaring them is the safe side. Suggestion: yes.

8. **Make the source code public at launch?** The app is built on FadCam, which is GPL: anyone who installs it may ask
   for the source, so the repository goes public (after the one-time history clean) or we offer the source on request.
   Suggestion: public, right after the clean.

9. **Privacy page address.** GitHub Pages (free, ready now; the address carries your GitHub account name) or the
   joycreator.cc domain? Suggestion: GitHub Pages now, the domain later.

10. **Store title.** Just "Joy Creator", or "Joy Creator: Paint & Video"? Suggestion: just "Joy Creator".

11. **Backup in the store text.** "Back up now" is in the Library paragraph, but your own try is still owed. Keep it in?
    Suggestion: keep, once you have tried it.

12. **The upload key backup.** Have you done the five steps in `tasks/launch/PLAY_UPLOAD_KEY.md`? (Never paste the
    password anywhere but your password manager.)

13. **Support link.** A Ko-fi, GitHub Sponsors, Liberapay or Patreon address for the quiet "Support" button on About,
    or none at launch? Suggestion: none at launch is fine.

## Added 12-23, after Remote was rebuilt

14. **Google asks: "Is everything the app sends encrypted?"** Almost everything is. Two things are not: Remote's browser
    page and the computer link to Joybot. Both stay on your own Wi-Fi. Google's rule is all or nothing, so we can (a) answer
    No, and the store page will say data isn't encrypted; (b) answer Yes, reasoning that your own Wi-Fi doesn't count,
    which Google might not accept; or (c) leave those two out of the first Play version and answer Yes.
    **Answer for now (12-23, relayed by the lead): No. Not final:** you asked how hard it would be to encrypt everything.
    The full list, and what must change before Yes is true: [what-the-app-sends.md](what-the-app-sends.md).
    What it would take, and that it would not slow the picture: [one page](../../specs/ENCRYPT_EVERYTHING.md).

15 to 17. **Decided by the lead on 12-23, built the more private way.** Say so if you want any of them back.
    - Remote's page shows the camera only, never a recording of your screen.
    - A phone joining as a camera shows its make and model ("Samsung SM-N960U"), not the name you gave it.
    - Earlier versions go to Trash with their project or drawing, and come back with it.
