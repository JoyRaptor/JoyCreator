# Release checklist: from today to "live on Google Play"

Draft of 2026-12-18 (store-and-legal side session). One line per step, in order, with who does it and the POINTS row
that counts it. **Nothing here has been done by this session except writing it.** Play rules below are as known in
mid-2026; re-read Play Console's own wording on the day.

Legend: **O** = owner's hands (his account, his money, his signature), **W** = a worker session.

## A. Before anything is uploaded

| # | Step | Who | Row | State 12-18 |
|---|---|---|---|---|
| A1 | Owner reads and approves the drafts in this folder in one sitting (privacy, data safety, listing, permissions, this list) and answers [owner-questions.md](owner-questions.md) | O | SH2-a, SH2-b | waiting |
| A2 | **App ID** stays `cc.joycreator.app` (permanent after the first upload) | O | S1 (ROADMAP S table) | stand-in set in `gradle.properties` line 33 |
| A3 | Contact email into the app (`ui/faditor/ai/joybot/ReplyReport.java` line 37 has the stand-in `studio@joycreator.cc`; `ui/AboutContent.java` line 10 `CONTACT_EMAIL` is empty, so About hides its contact row), the policy and the site; copy [privacy-policy.md](privacy-policy.md) over `PRIVACY.md`, run `python -B tools/make_site.py` | W | SH2-c | after A1 |
| A4 | GitHub Pages switched on (repository Settings > Pages > branch `joy-creator`, folder `/docs`); the privacy URL opens in a browser | O (one setting) | SH2-c | after A3. Note: Pages publishes everything in `docs/` |
| A5 | **Done 12-22:** Play manifest tidy (drop `HIGH_SAMPLING_RATE_SENSORS`), first Play version `1.0.0` | W | SH2-d | [permissions.md](permissions.md) section 4 |
| A6 | The bundled What's New (`app/src/main/assets/changelog/main.md`) is Joy Creator's and uses the final room names; store text matches the names on screen (MusicScape, TitleScreen rename in progress) | W | SH2-m | changelog is Joy Creator's since 10-14; names pending the rename |
| A7 | Store pictures: icon 512, feature graphic 1024 x 500 (the fastlane one is FadCam's), 4-8 phone screenshots | W (Fable art specialist + screenshots) | SH2-g | phone and tablet pictures drafted 12-24, the owner chooses; icon and graphic drafted 12-24 too |
| A8 | Foreground-service demo videos, one per type, uploaded unlisted | W | SH2-f | not started; list in [permissions.md](permissions.md) 2b |

## B. Size and build (Play's hard rules)

| # | Step | Who | Row | State 12-18 |
|---|---|---|---|---|
| B1 | **Target SDK:** `targetSdk = 36`, `compileSdk = 36` (`app/build.gradle.kts` lines 17, 35). Play's yearly rule asks new apps to target a recent level (35 since Aug 2025; expect 36 for apps from Aug 2026). Already met | - | - | ✅ |
| B2 | **16 KB native libraries:** all 22 arm64 libraries 16 KB aligned (12-09); `tools/play/check_play_bundle.py` fails the cloud build otherwise | - | - | ✅ |
| B3 | **200 MB base size (SH1-c):** the 12-09 bundle was 293.6 MB (base 292.8 MB; JoyBrush papers 210.9 MB). Ship step by owner ruling: trim papers after his S21 picks, move extras into a downloadable pack, base under 200 MB. Parked starting point: branch `claude/pad-assets-1209` (never merge as is) | W after O's S21 | SH1-c (3), S21 | 🔴 over until done |
| B4 | Play build smoke (SH1-a ✅ 12-17), storage without all-files (SH1-d ✅ 12-17), live person / speech / face tracking (SH1-b) | W | SH1-b (2) | 2 of 3 proven |
| B4a | The debug log's list of lines made anew: `python -B tools/make_log_lines.py`, and `app/src/main/assets/log/lines.txt` committed. Without it, log lines written since lose their words in a log someone sends (nothing leaks). `--missing` tells how many | W | FREE-1 | made 12-25; again before each release |
| B5 | Build `playRelease` bundle from today's `joy-creator` with the cloud tool | W | SH2-h | after B3 |

## C. Signing (the upload key)

| # | Step | Who | Row |
|---|---|---|---|
| C1 | Owner backs up the upload key, following [../PLAY_UPLOAD_KEY.md](../PLAY_UPLOAD_KEY.md) (password manager entry + the key file attached or on a USB stick; then delete the note file). The key lives off the repository on D:; **never copy key material into the repo, a message or a note** | O | SH2-i |
| C2 | The signing tool gets the password from the PC's git-ignored `local.properties` or `JOY_KEYSTORE_PASSWORD`; `cloud-build.ps1 sign` signs the bundle | W | SH2-h |
| C3 | First upload: accept **Play App Signing** (the default). Google keeps the real signing key; ours only proves uploads. If ours is ever lost, Play Console > App signing > "Request upload key reset" | O | SH2-h |

## D. Play Console (owner's account)

| # | Step | Who | Row |
|---|---|---|---|
| D1 | Developer account (one-time fee, identity check). Personal or organisation: owner question 3. Contact email shown publicly | O | S6 |
| D2 | Create the app: name Joy Creator, App, Free, declarations (developer programme policies, US export laws) | O | SH2-e |
| D3 | Store listing: paste [store-listing.md](store-listing.md), pictures from A7, category, tags, contact, privacy URL | O (W can sit beside with the text) | SH2-e |
| D4 | App content: privacy policy URL; Ads = No; App access = "everything works without sign-in; first open asks for a folder, any folder works; Joybot needs the tester's own AI key"; Advertising ID = No; Government / financial / health / news = No | O | SH2-e |
| D5 | Data safety: [data-safety.md](data-safety.md), question by question | O | SH2-e |
| D6 | Content rating: section E below | O | SH2-e |
| D7 | Target audience: **13 and over**, not designed for children (owner question 6) | O | SH2-e |
| D8 | Sensitive permissions: Photo and video declaration and foreground-service declarations with the A8 video links ([permissions.md](permissions.md)) | O | SH2-e |
| D9 | Generative AI: Joybot has "report this reply" (flag beside Copy, `ReplyReport.java`), which Play's AI-content policy expects | - | ✅ built 11-14 |

## E. Content rating questionnaire (IARC) answers

| Question group | Answer | Why |
|---|---|---|
| Category | Utility, productivity, communication or other (not a game) | Creation tools |
| Violence, blood, sexual content, nudity, crude humour, profanity, drugs, alcohol, tobacco, gambling, horror | **No** to each | The app ships brushes, papers, looks, fonts, a demo song and sprite tools; no story or mature content (`app/src/main/assets/`) |
| Can users interact or exchange content with each other in the app? | **No** | No accounts, feeds or chat between people. Remote, several phones and the computer link join devices on one Wi-Fi, each let in by hand (a code, or a yes on that phone); Android's share menu hands a file to another app |
| Shares the user's location with other users? | **No** | Location only labels the person's own recordings, off by default |
| Digital purchases? | **No** today | No billing code; revisit when paid packs come |
| Unrestricted internet or a browser? | **No** | The app's web views show its own pages |
| AI-generated content / a chatbot | **Yes, say so** | Joybot shows replies from an AI service the person chose with their own key, and can make pictures; the app cannot control what that service writes; replies can be reported |
| Expected result | Everyone / PEGI 3, perhaps Teen because of the open AI chat | Comes out of the form; either is fine |

## F. Testing tracks (new personal developer accounts)

| # | Step | Who | Row |
|---|---|---|---|
| F1 | Internal testing track first (up to 100 testers, minutes to review) for a quick install check on the owner's Note 20 and the test phones | W + O | SH2-h |
| F2 | **Closed testing track:** at least **12 testers opted in for 14 days in a row** (Play's rule for new personal accounts before production). Tester page `docs/testers.html` and messages in [../../SHOW2_closed_test_kit.md](../../SHOW2_closed_test_kit.md); a Google Group makes opt-in easy | O (testers), W (page links) | S6, SH2-j |
| F3 | Apply for production: Play asks how the test went (number of testers, feedback, what changed). Draft the answers from the testers' feedback | W drafts, O sends | SH2-j |

## G. Before the store page goes public

| # | Step | Who | Row |
|---|---|---|---|
| G1 | History scrub of the repository, once, right before public (owner ruling 11-14; runbook in [SHOW-2](../../jobs/SHOW-2_store_and_legal.md), needs a 45-minute quiet window) | W | SH2-k |
| G2 | Repository public with the GPL v3 licence, or a written source offer: the app is GPL (built on FadCam), so everyone who gets it from Play must be able to get the source. The listing and About already say "open source" and link the repository | O decides, W does | SH2-l |
| G3 | Production release, staged rollout (for example 20%, then 100%) | O | SH2-n |

## H. Every later release

- Raise `versionCode` (it can only go up).
- Any new feature that sends data off the phone: update [data-safety.md](data-safety.md), the privacy policy and the
  Play form **before** that release.
- Paid packs: billing, "Contains in-app purchases", developer address shown on Play, rating question on purchases.
