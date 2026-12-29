# Everything the app sends, and what is encrypted

Read from the code on 2026-12-23 (branch `claude/remote-camera-only-3`); rows marked 12-25 at `efec50cd24`, 12-29 at `086d6e0c61`. Not watched on a real network.
Paths are under `app/src/main/java/`. Every website named in the code: [outside-hosts.md](outside-hosts.md).
Behind [owner question 14](owner-questions.md) and [data-safety.md](data-safety.md).

## Not encrypted (own Wi-Fi or a USB cable, never the internet)

| What | What crosses | Where in the code |
|---|---|---|
| **Remote's browser page** | The camera's live picture and sound, the pairing code or password, the phone's status | `cc/joycreator/remote/RemoteHttpServer.java`, `com/fadcam/streaming/` |
| **Computer link: the computer's AI drives the app** | What it asks, Joybot's answers, project facts, pictures it asks to see, the pairing code | `com/fadcam/ui/faditor/ai/bridge/BridgeServer.java` |
| **Computer link: Joybot talks to an AI on the computer** (OpenCode, Hermes) | Your messages, its answers, that program's password. See "To check" | `com/fadcam/ui/faditor/ai/bridge/TalkClient.java` |
| **Phones filming together, the small talk only** | Make and model and a random number while "Join as a camera" is open; the first hello; which thing is asked for (start, stop, which lens, which file). Asking is signed, so a stranger can't fake it, but it can be read | `cc/joycreator/fleet/FleetFinder.java`, `FleetLine.java` |

## Encrypted

| What | What crosses | Where in the code |
|---|---|---|
| **Phones filming together: all the content** | Live picture, recordings, status, camera list (AES-GCM, keys made on the two phones) | `cc/joycreator/fleet/FleetKey.java` `seal` |
| **Joybot on your own AI key** | Messages, project outline, transcripts, pictures you attach, the key. To OpenRouter, OpenAI, Anthropic, Google, Groq, xAI or an address you type (https only, except this phone itself) | `com/fadcam/ui/faditor/ai/joybot/AiRequest.java`, `KeyCheck.java` |
| **Joybot tagging the Library or spare footage** (12-25) | A small picture and the file name of each photo and video, in batches (at most 6 on free models, 10 otherwise); one request can lead to many | `com/fadcam/ui/faditor/ai/AIToolExecutor.java` `toolTagLibraryMedia`, `toolTagBrollAssets` |
| **Joybot making a picture** | Your description, a picture if you give one. To OpenRouter | `JoybotPictures.java` |
| **Lists of AI models** | Nothing about you. From OpenRouter or your AI service | `ModelCatalog.java`, `ai/ModelCapabilities.java` |
| **Speech model downloads** | Nothing about you. From alphacephei.com, huggingface.co | `com/fadcam/ui/faditor/transcript/TranscriptionEngine.java` |
| **Weather, place names** (off at the start) | Weather: your place to about 1 km, to Open-Meteo. Address: to about 1 m, to OpenStreetMap | `cc/joycreator/stamp/PlaceNews.java` |
| **My online library** (12-25) | The address the person typed, the app's name; no cookies. Only brings files in. To that one website, https only | `cc/joycreator/library/LibraryWeb.java`, `OnlineLibrarySheet.java` |
| **Wikipedia card** (Studio, Add; 12-29) | The words searched for, then the title of the article tapped and the file name of its picture. The language chosen is the first part of the address. The app names itself, its version and the project's page: "JoyCreator/<version> (https://github.com/JoyRaptor/JoyCreator)". No cookies, no phone model, nothing from the project. Words and picture details: to `<language>.wikipedia.org`. The picture: to the address Wikipedia gives for it, on `thumb.wikimedia.org` or `upload.wikimedia.org`. A request may be passed on only within these and `commons.wikimedia.org`; any other website is refused. **Nothing is sent when the card's page opens, nor while typing:** only on Search, on a tap on an article, on Try again, or when a language is picked with words already typed (the same one again counts too). Once the card is on the video its words and picture are in the project, and nothing more is asked | `cc/joycreator/wiki/WikiApi.java` `HOSTS`, `userAgent`; `WikiWeb.java`, `WikiFinder.java`, `WikiCardSheet.java`; `cc/joycreator/web/SafeFetch.java` |
| **Cards (slides) that use something from the web** (landed 12-23, 65c2949e8c and 3663da6e3d; read in the code) | The full address asked for, the app's name "JoyCreator", and what any website sees (internet address, time). No cookies, no phone model. A card's script can ask for data too, and can put what is on the card into the address, so an allowed website can learn it. Asked again whenever the card is shown or drawn, until a copy is saved in the project; then only on "Refresh web copies". To the website the card names, always over https, and to another website that one passes the request on to (at most five times): **for the person's own card without asking**, for someone else's card only once that website is allowed too (with or without "www." is one website). Our own cards load nothing; a person's own card isn't asked about; someone else's card waits for Allow, which covers that website for the whole project | `com/fadcam/ui/faditor/slides/SlideWeb.java`, `SlideOfflineClient.java`, `SlideOffline.java`, `SlideWebPrompts.java` |
| **Update check and What's New** (not in the Play build) | Nothing about you. From github.com and raw.githubusercontent.com | `cc/joycreator/updates/` |

`app/src/main/res/xml/network_security_config.xml` makes Android refuse unencrypted web addresses, except this phone itself.

## Sent by something else, on your say-so

- **Talking to Joybot:** the phone's own speech service (often Google's) turns the voice into words, and may send the
  sound to its maker. The app asks for no offline-only mode. `joybot/JoybotVoice.java` `startListening`.
- **Joybot reading aloud:** the phone's own voice speaks; some phone voices work online. Voice-overs made from text use
  offline voices only (`com/fadcam/ui/faditor/audio/TextVoiceover.java`).
- **Town name in Library details (12-25):** by itself, each time the details of a photo or film that holds a place are opened, the exact place goes
  to the phone's own place service, which may use the internet. No switch. `com/fadcam/ui/library/DetailsReader.java` `town`.
- **Links opened on a tap:** an AI's own website or app, the page where an AI service gives out a key, the app's page on GitHub, its page on Google
  Play. The phone's browser or that app opens the address; the app itself asks nothing there. `joybot/AiApps.java`, `joybot/SetupTalk.java`,
  `com/fadcam/ui/about/AboutCredits.java`, `cc/joycreator/updates/UpdateSheet.java`.
- **Share, export, backup, crash report, reporting a reply:** the app or folder you pick carries it.

## To check

- **Joybot talking to an AI on the computer over Wi-Fi doesn't work for now** (confirmed by the Joybot closeout session). It uses a plain address such as
  `http://192.168.1.20:4096`, which the rule above refuses; over the USB cable it is allowed. Joybot says so
  on screen.
- **Cards (slides):** tested with a stand-in website on an emulator. Not tried: a real website over https, or any of it on a
  real phone. A hostile test page reached nothing of the app's with the page guard on; that is a test, not a guarantee.

## What must be true before we may answer "Yes"

1. Remote's page is encrypted. 2. Both computer links are encrypted. 3. The phones' small talk is encrypted too, or
Google's wording is judged not to cover it. Then change the one row in data-safety.md and the lines it names.
