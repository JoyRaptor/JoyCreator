# Play store listing: draft text

Draft of 2026-12-18 (store-and-legal side session). Built from the owner-voiced 12-06 text in
`fastlane/metadata/android/en-US/`, with the new room names (MusicScape, was VisLab; TitleScreen, was TextLab), the
Library and Back up added. **Nothing uploaded.** When approved, the three text blocks go into
`fastlane/metadata/android/en-US/title.txt`, `short_description.txt` and `full_description.txt`.

**Names (SH2-m, closed 12-22):** the app says MusicScape and TitleScreen since NAME-1 (`173a63d13`), which also
renamed the 12-06 text in `fastlane/`; the bundled What's New (`app/src/main/assets/changelog/main.md`) now names every
room by its final name (`tools/jvm-harness/run-updates.sh` checks it). Play rejects a listing that promises what the
app does not show. The owner reads every claim once against his phone; only features with
phone proof in `tasks/STATE.md` are named.

Character counts were measured by script (Play's limits: title 30, short 80, full 4,000, what's new 500).

## Title (11 of 30)

```
Joy Creator
```

Optional, if the owner wants a hint in search results: `Joy Creator: Art & Video Studio` is 31, one over; `Joy Creator:
Paint & Video` (25) fits. Play discourages keyword lists in titles, so the plain name is the lead's pick.

## Short description (69 of 80)

```
Paint, animate, edit video, perform characters. No ads, no watermark.
```

## Full description (3,060 of 4,000)

```
Joy Creator is a whole creative studio on your phone. No ads. No subscription. No watermark. No account. I made it because I wanted one place to paint, animate, cut video, make music visuals and bring characters to life without paying a monthly fee for each.

Your work is kept in a folder that you choose. Open it with any file manager, back it up, move it. Remove the app and that folder stays, with your work in it.

WHAT IS INSIDE

JoyBrush: paint and animate
Pencil, oil and watercolour brushes, with pressure and tilt from a stylus. Layers, frames and animation clips. Watercolour runs on a wet sheet that you can watch dry. Bring in photos, bend and liquify paint, and export at full size. It is built for a phone first, so it works one-handed.

Studio: edit video and sound
A timeline with several tracks, split, trim and reorder, keyframes with easing, masks, green screen, speed, crop and zoom, titles, effects and transitions. Record a voice-over. Put your music visuals and your title looks right into a video. Export in the background, to the folder you chose.

Captions that stay on your phone
Speech to text runs on your phone, with no key and no upload. It downloads an English speech file once, then works offline. Turn what people say into animated captions.

MusicScape: music visuals you build
Dozens of looks that move with the music, and a lab where you build your own from parts you can mix and tweak. Use them as layers in a video, or float one over other apps while you play music. Words can be part of the art.

TitleScreen: film-poster titles
Title text with looks such as chrome, gold, neon and fire, drawn live on your own words and ready to drop into a video.

Avatar Studio and Sprite Lab: characters
Turn your own drawing into a character from a layered file, a sheet of parts or one whole picture. Perform it with a head pad, your voice, a joystick or your face on the front camera, and record in passes. Cut sprite sheets into frames, build animations, and puppeteer a drawing on your timeline.

Capture
Record with the camera, or record your screen, with your own face in a floating bubble on top.

Library
Every drawing, video, recording and export in one place, with moving previews. Back up the whole folder to an SD card, a USB drive or your cloud drive, and send a Studio project as a single file.

Joybot: an AI helper who knows the whole app
Ask it how to do something, no key needed. To have it do the job for you, connect your own key from the AI service you like. Nothing else in the app needs one. What it changes in your project, you can undo.

PRIVATE BY DESIGN
There are no analytics and no tracking, and I never receive your work. Something leaves your phone only when you choose a feature that sends it, such as asking Joybot with your own key. The privacy policy lists every case.

THIS IS A BETA
Some parts are newer than others and are still being tried on real phones. If something confuses you or breaks, I want to hear about it.

Joy Creator is open source (GPL v3) and is built on FadCam by FadSec Lab.
```

Changes from the 12-06 text: "and it is free" left out of the first line (Play's wording risk if paid packs come);
VisLab and TextLab renamed; "Forty-odd looks" became "Dozens of looks" (stays true as looks are added); Sprite Lab joined
Avatar; one JoyBrush line for photos, bend, liquify and full-size export (EVD-a/g/h/p, landed 12-17, Note 9 proof); new
Library paragraph (Library cards, BAK-1 Back up now and Share a project, landed 12-18 with Note 9 proof; owner try
still owed, so the owner decides whether it stays in).

Claims softened on 12-22 after a check against the app: "removing the app never deletes", "entirely on your phone"
(there is a one-time download of the speech file), "feel like the real thing", "in one tap", "only in steps you can undo",
and Joybot doing jobs without a key. The Play folder text is now this same text.

**12-23:** several phones filming together, sharing a drawing and a drawing's earlier versions are **left out** of the
store text: they were tried on emulators only. Voice clean-up is proven on a phone and could be added.

## What's new (first release, 343 of 500)

```
The first Joy Creator on Google Play. Paint and animate in JoyBrush, edit video in Studio, build music visuals in MusicScape, make film-poster titles in TitleScreen, perform your own characters in Avatar Studio, record with Capture, and keep your work in your own folder. Joybot helps with your own AI key. This is a beta: tell me what breaks.
```

## Category and tags

| Field | Lead's pick | Why |
|---|---|---|
| App or game | App | |
| Category | **Art & Design** | JoyBrush is the trademarked heart and the owner's go-to goal; Video Players & Editors is the other honest choice (owner question 5) |
| Tags (Play lets you pick up to 5 from its list) | Drawing, Animation, Video editor, Painting, Music visualizer (pick the nearest names Play offers) | The biggest wings |
| Free or paid | Free | No price |
| Contains ads | No | No ads code (see [data-safety.md](data-safety.md) section 2) |
| In-app purchases | No (today) | No billing code. If paid packs come later, this changes to Yes, the listing says "In-app purchases", and Play shows the developer's address (owner question 4) |
| Contact email (shown publicly) | `<contact email>` | Owner question 1 |
| Website | `<pages URL>` or the joycreator.cc site when it exists | |
| Privacy policy URL | `<pages URL>/privacy.html` | [privacy-policy.md](privacy-policy.md) |

## Store pictures (still to make; row SH2-g)

Icon 512 x 512 PNG; feature graphic 1024 x 500 (the one in `fastlane/metadata/android/en-US/images/` is FadCam's and
must be replaced); at least 2 phone screenshots (4 to 8 recommended: JoyBrush, Studio, MusicScape, Avatar, Library,
Joybot); 7- and 10-inch tablet screenshots are optional but help on tablets. Visual assets go to the Fable art
specialist ("stunning and award winning").
