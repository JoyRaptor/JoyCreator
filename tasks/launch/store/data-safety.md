# Play Console: Data safety form, answers with the code behind each

> **Read again 12-23 at `83db4419b`, against the code and Google's own help page** (answer 10787469, read 12-23).
> Three answers changed: "encrypted in transit" (**No** at launch, decided, question 14), Remote's picture and
> sound (now declared), and "processed ephemerally" (now **No** where another company receives the data). Google defines
> "collect" as sending data off the phone and says nothing about sending it to the person's own devices on their own
> Wi-Fi, so these answers take the words as written.

Draft of 2026-12-18 (store-and-legal side session), read on `joy-creator` at `df73aef74`. **Nothing was submitted.**
It supersedes [../../store/DATA_SAFETY_DRAFT.md](../../store/DATA_SAFETY_DRAFT.md) (11-14), which is now out of date
in three places: Remote is back in the Play build (pairing-code lock, `3c1c04a0c`), the Play build never checks GitHub
for updates, and there is now an opt-in crash report (CRASH-1). Paths are under `app/src/main/java/` unless shown
otherwise. Line numbers drift: search for the quoted name if a file changed. Play's live form wording was not
re-read; match each answer to the form's own question when the account exists.

**Stance (lead's recommendation, owner approves):** the cautious route. The developer runs no server. Data leaves the
phone only when the person uses a feature that needs it, straight to a service they chose. Google counts that as
"collected" (and "shared" when another company receives it) unless an exemption applies; whether the
bring-your-own-key AI requests are exempt is Google's reading, not ours. So we declare them, as optional. Declaring
too much costs nothing; a form found to say too little can cost the listing.

## 1. Top-level questions

| Question | Answer | Evidence |
|---|---|---|
| Does your app collect or share any of the required user data types? | **Yes** | Section 3 |
| Is all of the user data collected by your app encrypted in transit? | **No** at launch, the owner's decision ([owner-questions.md](owner-questions.md) 14). Encrypting the rest comes after launch ([one page](../../specs/ENCRYPT_EVERYTHING.md), P123). To switch to Yes: first make the three things at the end of [what-the-app-sends.md](what-the-app-sends.md) true, then change this row, the note at the top of this file, and the Remote and computer rows in privacy-policy.md | Google allows "Yes" only if it is true of everything the app sends off the phone. **Encrypted:** everything sent to a company (HTTPS; `app/src/main/res/xml/network_security_config.xml` refuses plain addresses except this phone itself), and the pictures, recordings and details phones filming together send each other (AES-GCM, keys made on the two phones, `cc/joycreator/fleet/FleetKey.java` `seal`). **Not encrypted:** Remote's browser page (`cc/joycreator/remote/RemoteHttpServer.java`, plain http) and the computer link (`ui/faditor/ai/bridge/BridgeServer.java`), both only on the person's own Wi-Fi or USB cable; and the phones' small talk (make and model, start, stop, which file) |
| Do you provide a way for users to request that their data is deleted? | **Yes**. Note to paste: "The developer holds no user data and there is no account. Removing the app deletes its storage; the user's work is in a folder they chose and own." | No sign-in or account code (no `signUp`/`createUser` anywhere); folder chosen in `joyfolder/studio/JoyFolderSetupActivity.java` |
| Account creation | **None** | Same |
| Data deletion URL (if asked) | The privacy page `<pages URL>/privacy.html` | [privacy-policy.md](privacy-policy.md) "Your control" |
| Independent security review | No | |

## 2. Data types: NOT collected (answer "No")

| Play's data type | Why "No" | Evidence |
|---|---|---|
| Personal info (name, email, user IDs, address, phone, race, religion, orientation, political, other) | No form asks for any of it; no account | No account code (above) |
| Financial info | No purchases or payments in the app | No billing library in `app/build.gradle.kts` (lines 196-276) or `gradle/libs.versions.toml` |
| Health and fitness, Contacts, Calendar, SMS / call log | No such permission | `app/src/main/AndroidManifest.xml` lines 9-81: none of these permissions |
| Web browsing history | The app has no browser | Its web pages are its own assets (`app/src/main/assets/web/`); a card (slide) can load things from a website but cannot go to another page |
| App activity (interactions, search history, installed apps, other actions) | Nothing is logged off the phone | No analytics library: `grep -iE "firebase\|crashlytics\|admob\|gms\|sentry\|analytics\|billing"` over every build file returns nothing (checked 12-18) |
| Device or other IDs | No advertising ID or Android ID read, nothing sent to a company. (While "Join as a camera" is open, a random number the app made for itself is announced on the Wi-Fi, `cc/joycreator/fleet/FleetFinder.java` `say`; Google's page does not cover this case) | `grep -r "AdvertisingIdClient\|ANDROID_ID" app/src/main` returns nothing (checked 12-18) |

## 3. Data types: collected (declare, all optional)

| # | Play's data type | Collected | Shared | Processed ephemerally? (note below) | Required or optional | Purposes | Goes to | Evidence |
|---|---|---|---|---|---|---|---|---|
| C1 | **Location: Precise** and **Approximate** | Yes | Yes | No | Optional (all switches off at the start) | App functionality | OpenStreetMap Nominatim (place name), Open-Meteo (weather) | Defaults `false`: `SharedPreferencesManager.java` `isLocalisationEnabled` (~line 1092), `isLocationEmbeddingEnabled` (~1099), weather `PREF_WATERMARK_WEATHER` (~1218). Calls: `cc/joycreator/stamp/PlaceNews.java` (weather to about 1 km, address to about 1 m). Permission asked only when switched on: `ui/LocationPrivacySettingsFragment.java` lines 96-109 |
| C2 | **Messages: Other in-app messages** (what the person types to Joybot; transcripts sent as context; a Joybot reply the person reports) | Yes | Yes | No | Optional (no key, no Joybot requests) | App functionality | The AI service the person set up: OpenRouter by default, OpenAI, Anthropic, Google, Groq, xAI, or an address they type | Default base `ui/faditor/ai/AiService.java` line 20; services `ui/faditor/ai/joybot/AiProviders.java` lines 33-39; key stored with Android Keystore AES-GCM `ui/faditor/ai/AiKey.java` lines 26-37, 77. Report: `ui/faditor/ai/joybot/ReplyReport.java` lines 37, 100 (`ACTION_SENDTO mailto:`, the person's own mail app) |
| C3 | **Photos and videos** (a picture or frame the person attaches or asks Joybot to look at, or that he looks at to do what was asked; small pictures of the photos and videos he tags; a picture they ask Joybot to make) | Yes | Yes | No | Optional | App functionality | Same AI service; pictures made through OpenRouter's picture service | `ui/faditor/ai/joybot/JoybotPictures.java` lines 107, 194; tagging `ui/faditor/ai/AIToolExecutor.java` `toolTagLibraryMedia` |
| C4 | **Files and docs** (the open project's outline: clip names, lengths, layers; the name of the last project; file names of photos and videos he tags) | Yes | Yes | No | Optional | App functionality | Same AI service | Context built in `ui/faditor/ai/joybot/JoybotAgent.java` (request around lines 1229-1284) |
| C5 | **App info and performance: Crash logs** and **Diagnostics** (app version, phone model, Android version) | Yes (cautious: it reaches the developer when the person sends it) | No | No | Optional (asked every time; "Not now" deletes it) | App functionality (fixing crashes). Not analytics, not advertising | Wherever the person sends it from Android's share menu; the app transmits nothing itself | `cc/joycreator/crash/CrashOffer.java` lines 97-103 (`ACTION_SEND`, share sheet, then deleted); contents `cc/joycreator/crash/CrashCatcher.java` lines 152-157 and the scrub in `cc/joycreator/crash/CrashReport.java` (emails, content/file/web addresses, quoted words, file names and serials removed) |
| C6 | **Photos and videos: Videos** and **Audio: Voice or sound recordings** (Remote's live picture and sound; new 12-23) | Yes (as Google writes "collect") | No (it goes to a browser the person let in, not to a company) | Yes: held in memory only, the last few pieces of the running take | Optional (Remote is off until turned on) | App functionality | Browsers on the same Wi-Fi with the code, or any on a Wi-Fi the person trusted | The camera only: its recorder asks for it (`showOnRemote`), so a screen recording never gets there (`streaming/RemoteFeed.java`; `tools/jvm-harness/run-remotefeed.sh`). `media/FragmentedMp4MuxerWrapper.java` hands each piece to `streaming/RemoteStreamManager.java`; kept in memory by `cc/joycreator/remote/LivePieces.java` |

**Not declared: phones filming together.** Their pictures and recordings are locked end to end (only the two phones have
the key, no server in between), which Google's page puts out of scope. The first hello (the phones' makes and models, random numbers
and public keys) is not locked. Code: `FleetKey.java`, `FleetHost.java` `answer`, `FleetLine.java` (refuses any address
that is not on the local network).

**Note on "ephemerally":** the 12-18 draft said Yes for C1 to C4. Google means data held in memory only for that one
request. We cannot promise that for an AI, map or weather company, so the honest answer is No. It is declared either way.

**Why C5 is declared even though the app sends nothing itself:** the report exists to reach the developer, and it does
when the person presses Send and picks their mail app. Declaring it as optional is safe; leaving it out could be read
as hiding it. If the owner prefers the strict reading (the app transmits nothing, Android's share sheet does), C5 can
be "No" with the same evidence. Lead recommends declaring.

**"Shared" column:** ticked for C1 to C4 because another company's service receives the data. If the owner takes
Google's exemption for transfers the user starts knowingly to a service they chose, C2 to C4 become "shared: no".
Lead recommends leaving them ticked.

## 4. Not data-safety items, but worth knowing (true, and in the privacy policy)

| What | Why it is not declared | Evidence |
|---|---|---|
| Speech-model downloads | Download only, nothing about the person sent | `TranscriptionEngine.java` lines 67-74 (alphacephei.com, huggingface.co) |
| Joybot's model list and key check | Carries the key as the credential, no content | `ui/faditor/ai/joybot/ModelCatalog.java`, `KeyCheck.java` |
| The computer link (BOT-6) | Carries what C2 to C4 already declare, to the person's own computer instead of a company | `ui/faditor/ai/bridge/BridgeServer.java` (local network only while switched on, pairing code via `BridgeAuth`), `TalkClient.java` |
| Remote's page | Loads nothing from outside the phone (the 12-18 draft's jsdelivr script and favicon check are gone) | `RemoteHttpServer.java` `PAGE_RULES`; no web address in `app/src/main/assets/web/` |
| Remote's guard | One gate for every request; six-digit code or password (kept only as a salted hash), waits after wrong tries; 30-day sign-in; New code ends all | `streaming/RemoteGate.java`, `RemoteLogin.java`, `RemotePassword.java`, `RemoteAuthManager.java` `newPairingCode` |
| Cards (slides) that use something from the web | The website the card names gets the address asked for (a card can put what is on it into the address), the app's name and the phone's internet address; no cookies, no phone model. A website it passes the request on to gets the same; for someone else's card that website waits for Allow too. Our own cards load nothing; someone else's card waits for Allow. Landed 12-23 (65c2949e8c, 3663da6e3d) and read in the code; not tried with a real website or phone | `ui/faditor/slides/SlideWeb.java` `fetchNew`, `SlideOfflineClient.java`, `SlideOffline.java` |
| Talking to Joybot, and Joybot reading aloud | The phone's own speech service (often Google's) does it and may use the internet; the app asks for no offline-only mode (new 12-23) | `ui/faditor/ai/joybot/JoybotVoice.java` `startListening`, `utter` |
| Voice clean-up (noise, hum, wind, room echo) | Runs on the phone with models inside the app; nothing downloaded or sent | `app/src/main/assets/deepfilternet3/`, `localvqe/`, `studio_voice/`; `ui/faditor/audio/VoiceCleanService.java` |
| Earlier versions | Copies on the phone only: 20 per file in the folder, 8 per drawing in the app; they go to Trash with their item and leave with it | `studiokit/.../joyfolder/Versions.java`; `joybrush/.../io/DrawingVersions.kt` |
| Share a picture of a drawing | Android's share sheet; only the app the person picks may read it | `joybrush-android/.../handoff/SharePicture.kt` |
| Update check and online release notes | **Off in the Play build** | `cc/joycreator/updates/UpdateChecker.java` line 31, `OnlineNotes.java` line 15, `com/fadcam/launch/LaunchGate.java` line 55, `ui/HomeFragment.java` lines 1405-1407 |
| Back up now / Restore / Share a project (.joy) | Goes only where the person picks (folder, SD, USB, a cloud drive's own app) | `joyfolder/studio/BackupActivity.java` line 254 (`ACTION_CREATE_DOCUMENT`) |
| Share a file, a voice clip, the bridge address | Android's share menu, the person's choice | `ui/faditor/ai/actions/FileActions.java` line 121; `ui/faditor/ai/bridge/BridgeActivity.java` line 295 |
| Open an AI app (ChatGPT, Gemini, Claude, OpenArt, Copilot) | Puts a prompt on the clipboard and opens the app; sends nothing | `ui/faditor/ai/joybot/AiLaunch.java` lines 13-20, `AiApps.java` lines 36-42 |
| Town name in Library details (12-25) | The place saved in the file goes to the phone's own place service, not to us or a company we chose; that service may use the internet | `ui/library/DetailsReader.java` `town` |
| My online library (12-25) | The website the person typed gets the request and the app's name; it only brings files in | `cc/joycreator/library/LibraryWeb.java` |
| Location written into a video file | Stays in the file; never transmitted by the app | `opengl/GLRecordingPipeline.java` line 1437 (`setLocation`) |
| "Trust this Wi-Fi" in Remote | Reads the Wi-Fi name on the phone (Android requires location for it); keeps it and the router's local address there while trust is on | `ui/remote/RemoteCardFragment.java` `askToTrust`; `streaming/RemoteTrustStore.java` |

## 5. Security practices

| Question | Answer | Evidence |
|---|---|---|
| Encrypted in transit | No, until the owner decides | Section 1 |
| Can users request deletion | Yes (note in section 1) | |
| Free-text extras worth adding | "API keys are stored encrypted with the Android Keystore. Android cloud backup is off for the app's storage." | `AiKey.java`; `AndroidManifest.xml` line 99 (`allowBackup="false"`) |
| Third-party code | Open-source libraries only (MediaPipe, Vosk, OpenCV, FFmpegKit, whisper.cpp, ONNX Runtime, OkHttp, NanoHTTPD, ZXing). None is used as an analytics, ads or crash service. **One carries telemetry that we keep off:** ONNX Runtime (Microsoft, for voice clean-up) has a telemetry sender started by `ai.onnxruntime.TelemetryInitializer`; our manifest removes it. Checked 12-23 in a built side-loaded app: the part is absent from its manifest, and nothing else in the app's code starts the sender. `tools/play/check_play_bundle.py` now fails a Play bundle that has it. Not checked by watching network traffic. The other libraries were not audited line by line | `app/build.gradle.kts` lines 196-276. (The map library osmdroid is gone.) |

## 6. Must stay true (re-check at upload)

- The answers describe the **Play build** (`app/src/play/AndroidManifest.xml`): no all-files access, no accessibility
  service, no update check. The side-loaded build differs and is not on Play.
- `ai.onnxruntime.TelemetryInitializer` stays out of the manifest (the bundle check looks for it), or "no analytics" stops being true.
- Any new feature that sends something (packs store, a website link that fetches, cloud anything) means editing this
  form **and** the privacy policy before that release.
- The reply-report address in `ReplyReport.java` line 37 is the stand-in `studio@joycreator.cc` until the owner's
  contact email is confirmed (row SH2-c in POINTS).
