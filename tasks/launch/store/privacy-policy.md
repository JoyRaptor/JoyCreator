# Privacy Policy: Joy Creator

> Internal note (block quotes are not published by `tools/make_site.py`). Draft of 2026-12-18 by the store-and-legal
> side session, read against `joy-creator` at `df73aef74`. It replaces `PRIVACY.md` (11-14) once the owner approves:
> copy this file over `PRIVACY.md`, fill the square-bracket blanks, run `python -B tools/make_site.py`, and the page is
> `docs/privacy.html`. The `[CAPITALS]` blanks are deliberate: they keep the "Draft" banner on the page until filled.
> What changed since 11-14: the opt-in crash report (CRASH-1), Back up now and Share a project (BAK-1); the Play build
> does no update check; What's New loads no outside icon file; Remote's page uses its own copy of its video script.
> Every sentence has its code evidence in [data-safety.md](data-safety.md). This describes the Google Play build.
> Nothing was tested by watching the phone's network traffic.
> **12-23, read again at `83db4419b`:** Remote is our own server now (its page loads nothing from the internet, so the
> jsdelivr line is gone); several phones filming together is new and is encrypted, unlike the browser page; earlier versions, sharing a drawing and voice clean-up added; Trash named as on screen;
> what Android may keep after removal corrected.
> **12-23, cards:** the lines about cards loading from the web were read against the landed code (65c2949e8c, 3663da6e3d). Tested with a
> stand-in website on an emulator, not with a real https website or on a real phone.
> **12-25, read again at `efec50cd24`:** added: Joybot tagging the Library, town names in Library details, My online library; how exact
> the place is that weather and the address send.

**Last updated:** [PUBLISH DATE]

Joy Creator is a creative studio for your phone: painting and animation (JoyBrush), video and sound editing (Studio),
characters and sprites (Avatar and SpriteLab), music visuals (MusicScape), title looks (TitleScreen), camera and screen
recording (Capture), your Library, and Joybot, an AI helper. It is made by one independent artist. This page says
plainly what stays on your phone and what can leave it.

## The short version

- **Your work stays on your phone**, in the Joy Creator folder you choose. Removing the app never deletes that folder.
- **No account. No ads. No analytics or tracking.** Nothing about you is sold.
- **Joy Creator has no servers.** We never receive your work, your messages or your location.
- Something leaves your phone **only when you use a feature that sends it**, and it goes straight to the service,
  website or device described below, never through us. Or when **you** choose to send something, with your own share or email app.

## What stays on your phone

Projects, drawings, recordings, exports, pictures you bring in, looks, packs and settings. Your work is kept in the
Joy Creator folder you pick; the app also keeps working copies and caches in its own storage, which Android deletes
when the app is removed (unless you tick Android's "Keep app data" as you remove it). Joy Creator does not use Android's cloud backup for its own storage. Your own backups (below)
go only where you send them.

**Earlier versions.** So that a mistake is never final, the app keeps older copies of your work, on your phone only: up
to 20 of each project, drawing, character, look or document, in a hidden part of your Joy Creator folder
(`.joycreator/Versions`), and up to 8 of each JoyBrush drawing in the app's own storage. When you delete an item, its
earlier versions go to Trash with it. They come back if you put it back, and are removed for good when Trash removes it.

**Cleaning up a voice** (noise, hum, wind, room echo) runs entirely on your phone. The cleaned sound is a new copy; your
original is kept, and nothing is sent anywhere.

**Camera and microphone** are used only while you record, take a photo, dictate, make a voice-over, perform a
character with your face or voice, ask MusicScape to listen, use Remote, or lend this phone to another one as a camera. What they capture is saved on your phone; Remote and
filming with several phones also send it where the table below says. Face
tracking and transcribing your recordings run entirely on your phone. **Talking to Joybot** is different: your phone's own
speech service (often Google's) turns your voice into words, and may send the sound to its maker under that maker's
privacy policy. The same goes for the phone's voice when Joybot reads aloud. You can type instead.

**Location** is off unless you turn it on. Three switches use it, all off at the start: writing your location into a
video file (the way a camera does: it stays in the file and **travels with the video if you share it**), a place name
on a recording's label, and the weather on that label. A photo or video that already holds a place shows its town in the Library (see the table). Remote also asks for location, only if you choose "Trust this
Wi-Fi", because Android needs it to read the name of your Wi-Fi network. The app keeps that name and the router's local
address on the phone while the trust is on, and sends them nowhere.

## What can leave your phone, and when

| When you... | What is sent | Where it goes |
|---|---|---|
| **Talk to Joybot with your own AI key** | Your message, and what the request needs from the open project: its outline (clip names, lengths, layers), transcripts, and any picture or video frame you attach, ask Joybot to look at, or that he needs to see to do what you asked. With no project open, the name of the last one | The AI service you set up: OpenRouter by default, or OpenAI, Anthropic, Google, Groq, xAI, or an address you enter. **You use your own key.** That service's own privacy policy covers what it does with your request, and its answers are its own, so check anything important. Your key is stored encrypted on your phone. Joybot also asks the service for its list of models and checks your key; these carry no project content |
| **Ask Joybot to tag your Library or your spare footage** | A small picture and the file name of each photo and video he goes through, a few at a time. One request can cover many files | The same AI service, on your key |
| **Ask Joybot to make a picture** | Your description, and a picture if you hand it one | OpenRouter's picture service, on your key. Joybot shows the price first |
| **Connect your computer's AI to Joybot** (off until you turn it on) | What your computer's AI asks Joybot to do, and Joybot's answers (project facts, pictures it asks to see) | Straight between your phone and your own computer, over your Wi-Fi or a USB cable, after you confirm a pairing code. Plain http on your own network. Never through us |
| **Use Remote** (watch and control this phone from a browser on the same Wi-Fi; off until you turn it on) | While the camera records, the live picture and sound of the camera. A recording of your screen is never shown. Also its battery, storage and memory levels, its cameras, and whether it is recording | Straight to browsers on your Wi-Fi that entered the pairing code (or a password you set), never over the internet or through us. **It is not encrypted**, so someone else on that Wi-Fi with the right tools could see it: use a Wi-Fi you trust. More below |
| **Film with several phones** (off unless you open "Join as a camera" or add a phone) | The camera phone sends its live picture, its battery, storage and memory levels, its list of cameras, and the recordings made for the other phone | Straight to the phone its owner said yes to, on the same Wi-Fi. Pictures, details and recordings are **encrypted** so only those two phones can read them. While "Join as a camera" is open, the phone also announces its make and model (such as "Samsung SM-N960U", not the name you gave the phone) and a random number to everyone on that Wi-Fi, so the other phone can find it |
| **Transcribe speech for the first time** | Nothing about you: the app downloads a speech model | alphacephei.com or huggingface.co. The transcribing itself runs on your phone |
| **Turn on a place name for recordings** | Your location, exact to about a metre, to look up the address | OpenStreetMap's Nominatim service |
| **Turn on weather on the label** | Your location, rounded to about a kilometre, to fetch the weather | Open-Meteo |
| **Open the details of a photo or video that has a place saved in it** | That place, to show the name of the town | Your phone's own place service (often Google's), which may use the internet under its maker's privacy policy |
| **Open My online library** (off until you type a website's address) | Requests for the list and the files you pick, with the address you typed and the app's name, "JoyCreator". No cookies. It only brings files in | The one website you typed, always over https |
| **Send a crash report** (after a crash, the app asks; nothing is sent unless you press Send) | A short plain-text report: what went wrong in the app's own code, the app version, the phone model and the Android version. Folder paths, web addresses, email addresses, file names, quoted words and serial numbers are taken out first, and "See what's in it" shows you the exact text | Wherever you send it from Android's share menu (for example your email app). Joy Creator itself sends nothing. "Not now" deletes it |
| **Report a Joybot reply** (the flag beside Copy; it asks first) | The reply and the question before it, saved as a file in your Joy Creator folder; your email app opens with them filled in | To [CONTACT EMAIL], only if you press send in your email app |
| **Share, back up or export** (a drawing as a picture, a video, a project, a backup) | The files you chose | Only where you send them: a folder, SD card, USB drive or cloud drive you pick, or another app from Android's share menu |
| **Show or export a card (slide) that uses something from the web** | A request for each picture, font, style, script, video or piece of data the card asks for: the full web address asked for. A card can put anything into that address, including what is on the card, so a website you allow can learn that and the app's name, "JoyCreator". No cookies and no phone model. It can be asked for again whenever the card is shown or drawn, until you save a copy | The website named in the card. If that website passes the request on to another one: for your own card the app follows; for someone else's card it asks you about the other website first. Cards that come with the app load nothing from the web. Your own cards load what you put in them, without asking; Joybot adds a web address only when you ask for one, and says so. A card from someone else loads nothing until you press Allow. More below |
| **Open a link** (an AI app, Joy Creator's source code, a key page) | Nothing from the app; your browser or the other app opens | That website or app |

**More about Remote.** A phone notice shows for as long as Remote is on, with how many are watching and a Turn off
button. A signed-in browser can start, pause and stop a recording, change camera and zoom, switch the torch, set the live
picture's quality, and ring the phone. It cannot open your files. It stays signed in for up to 30 days with a cookie; "New
code" on the phone signs every browser out. To do this the phone keeps a list of signed-in browsers (their address on your
Wi-Fi and the browser's type). **"Trust this Wi-Fi"** is off until you turn it on, on the phone itself: while it is on,
**anyone on that Wi-Fi can watch and control the phone without a code**. It turns itself off on any other network, and
cannot be used on a Wi-Fi without a password.

**More about cards.** When a card you pasted in, or one inside a project someone gave you, wants something from the web,
the app names the website and asks: Allow or Not now. Your answer covers that website for every card in that project. It is
kept in the app and does not travel with the project. If something was not allowed or did not load, the app says so before it
makes your film, and you can allow it then. The app is built so that a card cannot send forms, open a live connection, go to
another page, or read your other projects, the app's settings or your keys.

What a card loaded is kept in the app's cache. "Save a copy" puts it in the project: from then on the copy is used and the
website is not asked, until you (or Joybot, when you ask him) choose "Refresh web copies". If you share that project, the
copies go with it.

Any web request shows your internet (IP) address to the service that answers it, as with every app. Joy Creator adds
nothing else about you.

Joy Creator does no advertising, analytics or tracking, and uses no third-party crash-reporting service.

## Permissions

Joy Creator asks for a permission when you first use the feature that needs it:

- **Camera** and **microphone**: to record, take photos, dictate, make voice-overs, perform characters, and let
  MusicScape listen.
- **Screen recording** (Android asks you each time): to record your screen, or to let a floating MusicScape look follow
  the sound your phone plays.
- **Photos and videos**: so the editor and Library can show and use your videos.
- **Location**: only for the switches above and "Trust this Wi-Fi".
- **Notifications**: to show recording and export progress, and that Remote is on.
- **Display over other apps**: for the floating recorder, drawing-on-screen and MusicScape controls you switch on.
- **Nearby devices (Bluetooth connect)**: to record with a Bluetooth microphone or headset.
- **Biometrics**: only if you turn on the optional app lock; Android does the checking and the app never sees your
  fingerprint or face.
- **Internet**: for the features in the table above.

## Your control

- Everything Joy Creator makes is a file in your folder: open it, move it, back it up or delete it with any file
  manager. Deleted items go to the app's Trash first, and are removed for good after 30 days unless you change that.
  Their earlier versions go with them.
- Removing the app deletes its own storage (Android may offer to keep it), never your Joy Creator folder.
- **We hold none of your data**, so there is nothing for us to delete or send back. For anything a service you chose
  kept (such as your AI service), ask that service.
- To keep everything on your phone: don't add an AI key, leave location, weather, Remote, "Join as a camera" and the computer link off,
  use no web addresses in your cards, and press "Not now" on crash reports and when a card asks to load something.

## Children

Joy Creator is not directed at children under 13 and does not knowingly collect information from anyone, children
included.

## Changes

If this policy changes, the new version is posted here with a new date.

## Contact

Questions about this policy: [CONTACT EMAIL]

---

Joy Creator is built on FadCam by FadSec Lab, free software under the GNU GPL v3. "Joy Creator" and "JoyBrush" are the
developer's marks (see [TRADEMARK.md](TRADEMARK.md)).
