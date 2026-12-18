# Play Console: Data safety form, answers with the code behind each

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
| Is all of the user data collected by your app encrypted in transit? | **Yes** | Everything sent to a company goes over HTTPS: `app/src/main/res/xml/network_security_config.xml` line 13 (`cleartextTrafficPermitted="false"` as the base), the only exception being `localhost` / `127.0.0.1` (lines 20-22). Remote and the computer link are plain http, but only between the person's own devices on their own network (`streaming/LiveM3U8Server.java`, `ui/faditor/ai/bridge/BridgeServer.java` lines 24-25): not collected, so not in scope. If Play asks, say so in the note |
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
| Web browsing history | The app has no browser | Its web pages are its own assets (`app/src/main/assets/web/`) |
| App activity (interactions, search history, installed apps, other actions) | Nothing is logged off the phone | No analytics library: `grep -iE "firebase\|crashlytics\|admob\|gms\|sentry\|analytics\|billing"` over every build file returns nothing (checked 12-18) |
| Device or other IDs | No advertising ID or Android ID read | `grep -r "AdvertisingIdClient\|ANDROID_ID" app/src/main` returns nothing (checked 12-18) |
| Audio (voice recordings, music, other audio) | Recordings stay on the phone; speech to text runs on the phone | Speech models are downloaded, never uploaded: `ui/faditor/transcript/TranscriptionEngine.java` lines 67-74 |

## 3. Data types: collected (declare, all optional)

| # | Play's data type | Collected | Shared | Processed ephemerally? | Required or optional | Purposes | Goes to | Evidence |
|---|---|---|---|---|---|---|---|---|
| C1 | **Location: Precise** and **Approximate** | Yes | Yes | Yes | Optional (all switches off at the start) | App functionality | OpenStreetMap Nominatim (place name), Open-Meteo (weather) | Defaults `false`: `SharedPreferencesManager.java` `isLocalisationEnabled` (~line 1092), `isLocationEmbeddingEnabled` (~1099), weather `PREF_WATERMARK_WEATHER` (~1218). Calls: `services/LocationGeocoder.java` line 42, `network/WeatherService.java` line 26. Permission asked only when switched on: `ui/LocationPrivacySettingsFragment.java` lines 96-109 |
| C2 | **Messages: Other in-app messages** (what the person types to Joybot; transcripts sent as context; a Joybot reply the person reports) | Yes | Yes | Yes for the AI request; a report reaches the developer only if the person emails it | Optional (no key, no Joybot requests) | App functionality | The AI service the person set up: OpenRouter by default, OpenAI, Anthropic, Google, Groq, xAI, or an address they type | Default base `ui/faditor/ai/AiService.java` line 20; services `ui/faditor/ai/joybot/AiProviders.java` lines 33-39; key stored with Android Keystore AES-GCM `ui/faditor/ai/AiKey.java` lines 26-37, 77. Report: `ui/faditor/ai/joybot/ReplyReport.java` lines 37, 100 (`ACTION_SENDTO mailto:`, the person's own mail app) |
| C3 | **Photos and videos** (a picture or frame the person attaches or asks Joybot to look at; a picture they ask Joybot to make) | Yes | Yes | Yes | Optional | App functionality | Same AI service; pictures made through OpenRouter's picture service | `ui/faditor/ai/joybot/JoybotPictures.java` lines 107, 194 |
| C4 | **Files and docs** (the open project's outline: clip names, lengths, layers) | Yes | Yes | Yes | Optional | App functionality | Same AI service | Context built in `ui/faditor/ai/joybot/JoybotAgent.java` (request around lines 1229-1284) |
| C5 | **App info and performance: Crash logs** and **Diagnostics** (app version, phone model, Android version) | Yes (cautious: it reaches the developer when the person sends it) | No | No | Optional (asked every time; "Not now" deletes it) | App functionality (fixing crashes). Not analytics, not advertising | Wherever the person sends it from Android's share menu; the app transmits nothing itself | `cc/joycreator/crash/CrashOffer.java` lines 97-103 (`ACTION_SEND`, share sheet, then deleted); contents `cc/joycreator/crash/CrashCatcher.java` lines 152-157 and the scrub in `cc/joycreator/crash/CrashReport.java` (emails, content/file/web addresses, quoted words, file names and serials removed) |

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
| Remote (camera to another device on the person's Wi-Fi) and the computer link (BOT-6) | Between the person's own devices, never to the developer or a third party | `streaming/RemoteStreamService.java`; `ui/faditor/ai/bridge/BridgeServer.java` lines 24-25 (local network only while switched on, pairing code via `BridgeAuth`), `TalkClient.java` |
| Remote page's fallback video script | Only the viewing browser, only if the bundled copy fails | `app/src/main/assets/web/index.html` line 101 (`js/hls.min.js`, fallback `cdn.jsdelivr.net`) |
| Remote's network health check | Fetches two favicons to test the connection; no data attached | `streaming/util/NetworkMonitor.java` lines 36-37 |
| Update check and online release notes | **Off in the Play build** | `cc/joycreator/updates/UpdateChecker.java` line 31, `OnlineNotes.java` line 15, `com/fadcam/launch/LaunchGate.java` line 55, `ui/HomeFragment.java` lines 1405-1407 |
| Back up now / Restore / Share a project (.joy) | Goes only where the person picks (folder, SD, USB, a cloud drive's own app) | `joyfolder/studio/BackupActivity.java` line 254 (`ACTION_CREATE_DOCUMENT`) |
| Share a file, a voice clip, the bridge address | Android's share menu, the person's choice | `ui/faditor/ai/actions/FileActions.java` line 121; `ui/faditor/ai/bridge/BridgeActivity.java` line 295 |
| Open an AI app (ChatGPT, Gemini, Claude, OpenArt, Copilot) | Puts a prompt on the clipboard and opens the app; sends nothing | `ui/faditor/ai/joybot/AiLaunch.java` lines 13-20, `AiApps.java` lines 36-42 |
| Location written into a video file | Stays in the file; never transmitted by the app | `opengl/GLRecordingPipeline.java` line 1437 (`setLocation`) |
| "Trust this Wi-Fi" in Remote | Reads the Wi-Fi name on the phone (Android requires location for it) | `ui/remote/RemoteCardFragment.java` lines 324-334 |

## 5. Security practices

| Question | Answer | Evidence |
|---|---|---|
| Encrypted in transit | Yes | Section 1 |
| Can users request deletion | Yes (note in section 1) | |
| Free-text extras worth adding | "API keys are stored encrypted with the Android Keystore. Android cloud backup is off for the app's storage." | `AiKey.java`; `AndroidManifest.xml` line 99 (`allowBackup="false"`) |
| Third-party code | Open-source libraries only (MediaPipe, Vosk, OpenCV, FFmpegKit, whisper.cpp, ONNX Runtime, OkHttp, NanoHTTPD, osmdroid's location helper, ZXing). None is an analytics, ads or crash service. Their code was not audited line by line | `app/build.gradle.kts` lines 196-276. osmdroid is used only for its location type and a tile-cache path (`MainActivity.java` lines 741-745); no map is shown, so no tiles are fetched (no `MapView` found) |

## 6. Must stay true (re-check at upload)

- The answers describe the **Play build** (`app/src/play/AndroidManifest.xml`): no all-files access, no accessibility
  service, no update check. The side-loaded build differs and is not on Play.
- Any new feature that sends something (packs store, a website link that fetches, cloud anything) means editing this
  form **and** the privacy policy before that release.
- The reply-report address in `ReplyReport.java` line 37 is the stand-in `studio@joycreator.cc` until the owner's
  contact email is confirmed (row SH2-c in POINTS).
