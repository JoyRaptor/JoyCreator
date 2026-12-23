# Everything the app sends, and what is encrypted

Read from the code on 2026-12-23 (branch `claude/remote-camera-only-3`). Not watched on a real network.
Paths are under `app/src/main/java/`. Behind [owner question 14](owner-questions.md) and [data-safety.md](data-safety.md).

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
| **Joybot making a picture** | Your description, a picture if you give one. To OpenRouter | `JoybotPictures.java` |
| **Lists of AI models** | Nothing about you. From OpenRouter or your AI service | `ModelCatalog.java`, `ai/ModelCapabilities.java` |
| **Speech model downloads** | Nothing about you. From alphacephei.com, huggingface.co | `com/fadcam/ui/faditor/transcript/TranscriptionEngine.java` |
| **Weather, place names** (off at the start) | Your location. To Open-Meteo, OpenStreetMap | `com/fadcam/network/WeatherService.java`, `com/fadcam/services/LocationGeocoder.java` |
| **Cards (slides) that use something from the web** (built, not landed yet; told by the Joybot closeout session, not read in the code) | The full address asked for, the app's name "JoyCreator", and what any website sees (internet address, time). No cookies, no phone model. Asked again whenever the card is shown or drawn. To whichever website the card names, always over https. Our own cards load nothing; a person's own card isn't asked about; someone else's card waits for Allow | `com/fadcam/ui/faditor/slides/` |
| **Update check and What's New** (not in the Play build) | Nothing about you. From github.com | `cc/joycreator/updates/` |

`app/src/main/res/xml/network_security_config.xml` makes Android refuse unencrypted web addresses, except this phone itself.

## Sent by something else, on your say-so

- **Talking to Joybot:** the phone's own speech service (often Google's) turns the voice into words, and may send the
  sound to its maker. The app asks for no offline-only mode. `joybot/JoybotVoice.java` `startListening`.
- **Joybot reading aloud:** the phone's own voice speaks; some phone voices work online. Voice-overs made from text use
  offline voices only (`com/fadcam/ui/faditor/audio/TextVoiceover.java`).
- **Share, export, backup, crash report, reporting a reply:** the app or folder you pick carries it.

## To check

- **Joybot talking to an AI on the computer over Wi-Fi doesn't work for now** (confirmed by the Joybot closeout session). It uses a plain address such as
  `http://192.168.1.20:4096`, which the rule above refuses; over the USB cable it is allowed. Once their work
  lands, Joybot says so on screen.
- **Cards (slides):** until that work lands, outside scripts are refused but an outside https picture is not
  (`slides/SlideContract.java`). After it lands, read the code and compare it with the row above.

## What must be true before we may answer "Yes"

1. Remote's page is encrypted. 2. Both computer links are encrypted. 3. The phones' small talk is encrypted too, or
Google's wording is judged not to cover it. Then change the one row in data-safety.md and the lines it names.
