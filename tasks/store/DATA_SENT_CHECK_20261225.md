# What the app sends, and where: checked against the code

Read on 2026-12-25 on `joy-creator` at `3fcc596e5e`. **Read only: nothing was run, and no network traffic was watched.**
Brought up to date the same day after the fix for the face library's usage reports landed (`7797cf7ea4`): sections 1, 3, 4, 5 and 7. The Wikipedia card's
row was added on 2026-12-29, read at `086d6e0c61`. The other
line numbers are still those of `3fcc596e5e`.
Compared with [DATA_SAFETY_DRAFT.md](DATA_SAFETY_DRAFT.md) (11-14), [PRIVACY.md](../../PRIVACY.md), and the newer drafts in
[../launch/store/](../launch/store/) (`what-the-app-sends.md`, `data-safety.md`, `privacy-policy.md`). No words were
changed in any of them, nor in the app: what they should say is the owner's to decide.

Paths are under `app/src/main/java/` unless they start with `app/`, `joybrush` or `tasks/`. `ai/` stands for
`com/fadcam/ui/faditor/ai/`. Line numbers move; search for the name if one is off. Any website asked also sees the phone's
internet address and the time.

## 1. What matters most

1. **The face, body and object library reported its use to Google; since `7797cf7ea4` it has nothing to send with.** The code library
   `com.google.mediapipe:tasks-vision:0.10.26.1` (`app/build.gradle.kts`) carries a reporter with no off switch. Its carrier is now taken out of the
   app. Shown on an emulator by calling the library's own reporter. **Checked on a real phone with the real face finder too (Note 9, 12-25): nothing kept, nothing sent.**
   Builds made before the fix still report. Details in section 3.
2. **Joybot can go through the whole Library.** Asked to tag it, Joybot sends a small picture and the file name of each photo and video,
   a batch at a time (`ai/AIToolExecutor.java:1546-1583`). The drafts speak only of pictures the person attaches or asks Joybot to look at.
3. **Library details ask the phone's place service for a town name**, for a film or photo that holds a place, each time its details open and
   without a switch (`com/fadcam/ui/library/DetailsSheet.java:239`, `DetailsReader.java:214-217`). In no draft.
4. **My online library** is new: the app reads a list and files from a website the person types. In no draft.

## 2. What the app itself sends

"Starts it": does the person start it each time?

| What | What goes out | Where to | When, and who starts it | File and line |
|---|---|---|---|---|
| Weather on the film | Place, 2 decimals (about 1 km) | api.open-meteo.com | While the label is drawn, if the weather switch is on (off at the start). Again after 10 minutes or 3 km | `cc/joycreator/stamp/PlaceNews.java:44-45`, `Stamp.java:88,173`; switch `com/fadcam/SharedPreferencesManager.java:591` |
| Address on the film | Place, 5 decimals (about 1 m) | nominatim.openstreetmap.org | While the label is drawn, if the location label is on (off at the start) **and** its form is "address". Again after 40 m, at most every 10 seconds | `PlaceNews.java:51-52`, `Stamp.java:89,147-148`; switch `SharedPreferencesManager.java:472,557` |
| Talking to Joybot | The person's words and the chat; the project's name, clip and layer names and times, the first 900 letters of each transcript, the first 30 of each text, what is selected; with no project open, the name of the last one; the key | The AI service the person set up: OpenRouter at the start, or OpenAI, Anthropic, Google, Groq, xAI, or an address they type | Each message | `ai/joybot/JoybotAgent.java:1407-1451`, context `1855-1985`, last project `1869-1870`; `ai/AiService.java:20`; `ai/joybot/AiProviders.java:35-40` |
| Joybot looks | A picture from the project, longest side up to 1600 | Same service | When the person attaches one, **or when Joybot decides to look** while working on a request | `JoybotAgent.java:1371-1399,1414-1423`; `ai/joybot/JoybotEyes.java:48` |
| Joybot orders a story, or proposes cutaways | **All** the words of the clip's visible part with times; for cutaways also the list of spare footage | Same service | Inside a request | `ai/AIToolExecutor.java:1021-1030`, `1384-1393` |
| Joybot writes a card | The card's text and style wishes; the person's own words when they asked for something from the web | Same service | Inside a request | `ai/AIToolExecutor.java:888-904` |
| Joybot tags spare footage or the Library | A small picture and the file name of each photo or film, in batches (at most 6 a batch on free models) | Same service | Inside a request. One request can cover many files the person did not name | `ai/AIToolExecutor.java:1459-1492`, `1546-1583` |
| Joybot makes a picture | The description, the shape, a picture if one was given, the key; a price question first | openrouter.ai | When asked | `ai/joybot/JoybotPictures.java:107,171-197` |
| Lists of AI models | Nothing about the person to OpenRouter; for other services the key | openrouter.ai, or the service set up | By itself, when Joybot's page shows its model name, during a request, and when the model list is opened; kept some hours | `ai/ModelCapabilities.java:50,117` from `ai/ChatPane.java:6283,6712`; `ai/joybot/ModelCatalog.java:112-116,145,187-191,218-232` |
| Key check | The key | The service chosen | When a key is set up | `ai/joybot/KeyCheck.java:28-37` from `SetupFlow.java:135` |
| Speech models | Nothing about the person | alphacephei.com, huggingface.co | First transcription with that model | `com/fadcam/ui/faditor/transcript/TranscriptionEngine.java:67,70,74,361,413` |
| Update check | Nothing but the name "JoyCreator" | github.com | A tap in About; or by itself when the app or the classic camera page opens, if the switch is on (off at the start). Never in the Play build | `cc/joycreator/updates/ReleaseFeed.java:12`, `HttpFetcher.java:17-21`, `UpdateDaily.java:34-57`; `com/fadcam/ui/HomeFragment.java:1406-1425`; `SharedPreferencesManager.java:96-97` |
| Notes of a newer version | Same | raw.githubusercontent.com | With the update sheet. Never in the Play build. "What's New" itself reads notes shipped in the app | `cc/joycreator/updates/OnlineNotes.java:9`, `Updates.java:28` |
| **My online library** (new) | The address typed (it may hold a secret part, as some share links do), the name "JoyCreator"; no cookies | The one website typed, https only | When the person opens it or picks something; only brings files in, sends none | `cc/joycreator/library/OnlineLibrarySheet.java:188-196,293-307`, `LibraryWeb.java:25`; `cc/joycreator/web/SafeFetch.java:251,345-348` |
| Wikipedia card (landed 12-29) | The words searched for; the title of the article tapped; its picture's file name; the language, as the first part of the address; the app's name, version and the project's page. No cookies, nothing from the project | `<language>.wikipedia.org`; the picture from `thumb.wikimedia.org` or `upload.wikimedia.org`. Passed on only within these and `commons.wikimedia.org`, https only | The person: Search, a tap on an article, Try again, or a language picked with words already typed (the same one again counts too). Nothing when its page opens or while typing, and nothing once the card is made | `cc/joycreator/wiki/WikiApi.java:20,27-52`, `WikiCardSheet.java:125-157,264-274`, `WikiFinder.java:82-139`, `WikiWeb.java:30-31`; `cc/joycreator/web/SafeFetch.java:345-348` |
| Cards that use the web | The address asked for, the name "JoyCreator". A card's script can put what is on the card into that address | The website the card names, over https | When the card is shown or drawn. The person's own card: without asking. Someone else's: after Allow | `com/fadcam/ui/faditor/slides/SlideOfflineClient.java:85-137`, `SlideWeb.java:169-225` |

**On the person's own network or cable, not to a company**

| What | What goes out | Protected? | File and line |
|---|---|---|---|
| Remote's page | Live picture and sound; battery, storage, memory, kind of network, lamp, zoom | A code or password guards it; **not encrypted**. The page loads nothing from outside | `cc/joycreator/remote/RemoteHttpServer.java:40-41,51-88`, `RemoteStatus.java:39-53` |
| Phones filming together | A name and a random number, said to the network; then picture, recordings and status | Name, first hello and which thing is asked for: open. The content: encrypted | `cc/joycreator/fleet/FleetFinder.java:48-74`, `FleetLine.java:132-134`, `FleetKey.java:94-99` |
| Computer link | What the computer's AI asks, Joybot's answers, project facts, pictures; or the person's messages to an AI on their computer | A code guards it; **not encrypted** | `ai/bridge/BridgeServer.java:28-48`, `BridgeService.java:136`, `TalkClient.java:365` |

**Handed to another app or to the phone itself**

| What | What is handed over | Who starts it | File and line |
|---|---|---|---|
| Talking to Joybot by voice | The sound, to the phone's own speech service, which may use the internet; the app asks for no offline-only way | The person | `ai/joybot/JoybotVoice.java:75-90`, `ai/ChatPane.java:674,3911,4015` |
| Joybot reading aloud | Its words, to the phone's own voice, which may use the internet. Off at the start; hands-free talk speaks anyway | The person | `JoybotVoice.java:156-211` |
| Town name in Library details (new) | The exact place in the file, to the phone's place service, which may use the internet | **By itself**, when details open | `com/fadcam/ui/library/DetailsReader.java:214-217` |
| Map button in Library details; a place in a scanned code | The place, to a map app | A tap | `com/fadcam/ui/library/DetailsSheet.java:305`; `cc/joycreator/scan/CodeDoes.java:91` |
| Crash report | App version, phone model, Android version, time, cleaned fault lines | Asked each time; share menu | `cc/joycreator/crash/CrashOffer.java:163-170`, `CrashReport.java:112-127` |
| Debug log, export fault report | The log (only written while switched on, and cleaned of names and places line by line); the report shown on screen | A tap; share menu | `com/fadcam/ui/DebugLogBottomSheetFragment.java:127-129`; `com/fadcam/ui/faditor/FaditorEditorActivity.java:14568-14574` |
| Report a Joybot reply | The question, the reply, the helper's name, the app version, to the person's mail app | A tap, then Send in the mail app | `ai/joybot/ReplyReport.java:95-107` |
| Picture request to an AI app | The request, on the clipboard and in the share menu | A tap | `ai/ChatPane.java:4468-4480`, `ai/joybot/AiLaunch.java:21-33` |
| Files the person shares | The file chosen | A tap; share menu | `cc/joycreator/avatar/file/CharacterSend.java:69`, `cc/joycreator/avatar/studio/RoomExportSheet.java:273`, `cc/joycreator/avatar/ui/SceneRoom.java:1576`, `com/fadcam/joyfolder/studio/ProjectSend.java:122`, `com/fadcam/ui/RecordsAdapter.java:2070-2242`, `com/fadcam/ui/WatchRecordsFragment.java:255`, `com/fadcam/ui/capture/voice/VoiceShareRow.java:56`, `ai/actions/FileActions.java:121`, `com/fadcam/ui/faditor/sprite/ClipGifShare.java:89`, `com/fadcam/ui/library/LibraryActions.java:552`, `com/fadcam/ui/player/PlayerEdits.java:116`, `joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/handoff/SharePicture.kt:18`, `.../library/PaperPicksHost.kt:46` |
| Scanned text, the computer link's address | The text | A tap; share menu | `com/fadcam/ui/miniapps/QRScannerActivity.java:428`, `ai/bridge/BridgeActivity.java:295` |
| Links | The address, to the browser | A tap | `com/fadcam/ui/library/DocLinks.java:74`, `cc/joycreator/scan/CodeDoes.java:77`, `cc/joycreator/updates/LinkOpener.java:22`, `com/fadcam/ui/about/AboutKit.java:165` |

**Stays in the file:** with "Embed location" on (off at the start), the place is written into the film
(`com/fadcam/opengl/GLRecordingPipeline.java:1446`, `com/fadcam/media/FragmentedMp4MuxerWrapper.java:502`, switch
`SharedPreferencesManager.java:476`). It goes wherever the film goes.

## 3. What the libraries send by themselves

**MediaPipe (faces, bodies, objects).** Read from the library's own code, version 0.10.26.1. This is what it did **before the fix**, and still does in older builds:

- **When:** each time a detector starts and ends, and about every 30 seconds in between. Kept on the phone first, sent a little later.
- **What:** the app's name and version, which detector and in which way it runs, how many pictures and how long they took. The carrier
  (`com.google.android.datatransport`) adds the phone's maker, model and build, Android version, language, country, time zone, kind of
  network and the code of the mobile operator. **No pictures and no face points were found in it.**
- **Where to:** Google (firebaselogging.googleapis.com).
- **Who starts it:** nobody knowingly. It runs with: reading a face or body from a video for a character (`cc/joycreator/avatar/studio/ActingRun.java:186`),
  face capture (`com/fadcam/ui/faditor/avatar/face/FaceCapture.java:174`), the avatar room (`.../avatar/AvatarStudioActivity.java:343`), the floating
  webcam's character (`com/fadcam/fadrec/ui/FloatingWebcamService.java:655`), face following and face blur in quick edits
  (`com/fadcam/ui/player/edit/QuickEditRunner.java:737,967`), and naming things in the camera's view (`com/fadcam/ui/capture/SceneWatch.java:173`).
- **Since the fix (`7797cf7ea4`):** the carrier's entries are taken out of the app (`app/src/main/AndroidManifest.xml:114-116`), so the library finds no
  carrier and keeps and sends nothing; old kept reports are deleted (`cc/joycreator/quiet/OldReports.java`).
- **Shown on an emulator (Android 11), the test calling the library's own reporter:** without the fix 2 reports kept, 1 job, 1 request, answered with 200;
  with the fix 0, 0 and 0. The run with the fix did not record that the network was up.
- **Done on a real phone, 12-25 about 1 pm** (Note 9, queue `000-usage-reports3-note9`, joy-creator of that noon, phone online): the real face finder saw a face in every look and blurred it;
  reports kept 0, jobs 0, requests 0, bytes sent by the app 0. `NoUsageReportsTest`, `ReportCarrierTest` and `OldReportsOnPhoneTest` green. Wherever this page says that check is owed, it is now done.
- **Not tried:** the body and object finders. They hand their reports to the same carrier, which can no longer send.

**ONNX Runtime (voice clean-up).** Holds an address of Microsoft's for usage reports. Its starter is taken out of the app
(`app/src/main/AndroidManifest.xml:106-108`), and no other starter was found.

**Others read:** `emoji2` asks only a font service on the phone for a font with a fixed name. No connection of their own was found in `okhttp`'s starter,
`profileinstaller`, `lifecycle-process`, `window`, `room`, the ZXing scanner, or `camera-core` and `camera-extensions`. The build file names no
Firebase, Play services, ads or crash library (`app/build.gradle.kts:207-283`); the carrier above comes in through MediaPipe.

## 4. Sentences in the app that are not true today

The `strings` files named here are the English ones, in `app/src/main/res/values/`.

| Sentence | Where | Why |
|---|---|---|
| "...prioritizes privacy by not tracking or collecting any data." | `app/src/main/res/values/strings.xml:40` (classic About, `com/fadcam/ui/AboutFragment.java:79`) | The app sends what section 2 lists, when used. (The face library's reports were a second reason until `7797cf7ea4`) |
| "It is available exclusively on GitHub..." | same line | Not about data, but a Play build exists |
| "No, Joy Creator does not collect any user data." | `strings.xml:684` | Google's form counts Joybot, weather and address as "collected" |
| "Why does Joy Creator request location access?" "For adding location info to your watermarks." | `strings.xml:666,686` | Too narrow: also written into the film's file; and weather and address send the place out |
| "Why the internet permission is required?" "For auto update checking." | `strings.xml:667,687` | Far too narrow: section 2. And the Play build never checks for updates |
| "Is any data stored on external servers?" "No, all data is stored on your device." | `strings.xml:668,688` | What an AI, map or weather service keeps is not known to the app |
| "No, Joy Creator does not share or collect any data, not even crash logs." | `strings.xml:670,690` | As above. Crash reports exist now, sent only by the person |
| "No account, no ads, no tracking. Nothing about you is sold or shared." | `strings_onboarding_shell.xml:8` | "No tracking" was untrue until `7797cf7ea4`. True by the code since then; checked on a real phone 12-25 |
| "Something leaves your phone only when you use a feature that needs the internet..." | `strings_onboarding_shell.xml:9` | The town name in Library details goes out by itself, for a feature that doesn't say it needs the internet. (The face tools reported too until `7797cf7ea4`) |

The questions and answers (`strings.xml:662-690`) show in the classic About (`com/fadcam/ui/AboutFragment.java:128`) **and** in the new one (`com/fadcam/ui/about/AboutPrivacy.java:107-108`). Other
languages hold their own copies in `app/src/main/res/values-*/strings.xml`; those were not checked one by one.

## 5. The drafts against today's code

**New, and missing in them**
- The Library's town name; Joybot's tagging of the whole Library; My online library.
- The daily update check, off at the start (builds outside Play).
- With no project open, Joybot is told the last project's name.
- PRIVACY.md also lacks: phones filming together, crash report, cards that use the web, the phone's speech service hearing talk to Joybot.

**Gone, but still in them**
- PRIVACY.md: Remote's "network health check" (google.com, github.com); outside parts in Remote's page and in What's New (cdnjs, jsdelivr).
  Remote's page may load only from the phone (`RemoteHttpServer.java:40-41`), and no web address is left in `app/src/main/assets/web/`.
- Files the drafts cite that no longer exist: `LocationGeocoder.java`, `WeatherService.java`, `WatermarkManager.java`, `UpdateCheckService.java`,
  `ChangelogParser.java`, `NetworkMonitor.java`, `LiveM3U8Server.java`. PlaceNews and `cc/joycreator/updates/` took over the work that is left.
- `osmdroid`, named in `tasks/launch/store/data-safety.md:100`.

**No longer true, or never was**
- PRIVACY.md: "contains no code from any": the face library still holds its reporter, though it can no longer send. "No analytics..." was untrue until `7797cf7ea4`; it holds by the code since then, checked on a real phone 12-25. The same in `tasks/launch/store/privacy-policy.md:27,99`,
  `tasks/launch/store/store-listing.md:68` and `docs/privacy.html:42,50`.
- `privacy-policy.md:49-50`: face tracking "run[s] entirely on your phone". The pictures do stay. The library's report about the use did not, until `7797cf7ea4`.
- Untrue until `7797cf7ea4`, true by the code since then: `data-safety.md:100`: "None is used as an analytics ... service", and DATA_SAFETY_DRAFT.md, line 73: "None was found to call out to a server".
- DATA_SAFETY_DRAFT.md: "encrypted in transit: Yes". The newer draft already says No.
- PRIVACY.md calls the place sent for weather "approximate" (true) and the one for the address just "your location": it is exact to about a metre.

**Still true:** no account; no server of the maker's in the code; phone backup off (`app/src/main/AndroidManifest.xml:99`); plain http refused except to the phone
itself (`app/src/main/res/xml/network_security_config.xml:5,12-15`); location, weather, address, reading aloud and update check off at the start.

## 6. Coming, not in the app yet

- **Web page objects** (P120, `surface/web-page-object` at `e239798f41`): the page the person names and up to 150 of its pictures, styles and fonts, https,
  from whichever websites hold them. No scripts, frames or forms (`cc/joycreator/webpage/WebPageGate.java:12-31,83-99`). Those websites see the request. The
  link is kept in the saved file, so it travels with it (`WebPageFile.java:80,205`).
- The **Wikipedia card** (P122) is in the app since 12-29: see section 2.

## 7. What reading could not show

- What really crosses the network. Nobody has watched it, but for the face library's one request in the emulator test of section 3.
- What the phone's own parts do: web view, speech, voice, place service, share targets.
- The inside of the native code libraries (FFmpeg, OpenCV, Vosk, Whisper, MediaPipe, ONNX Runtime). Only their Java side was read, plus the addresses
  that can be seen in ONNX Runtime's file.
- Libraries that others bring along, beyond those named in section 3.
- What each AI, map or weather service keeps.
