# Replacing the retired ffmpeg toolkit (P105, first half)

Written 2026-12-25 on branch `surface/ffmpeg-plan`, from joy-creator at `cf31cc38a`. File lines are from that commit. Web sources were read the same day.
Nothing the app ships was changed: this half is the plan and a test.

## The short version

- **What we ship** is FFmpeg 6.0 inside FFmpegKit 6.0. The kit's makers retired it; its source is archived and its official downloads are gone. Our copy is a community rebuild. It works and it passes Google Play's 16 KB page rule, so **nothing forces a change this week**. The reason to change is that nobody will fix it: its FFmpeg has had no fixes since it was built.
- **Recommended:** build our own copy of **FFmpegKitNext 9.0.2**, the same author's official successor, and put it in the old one's place. It keeps the same class and method names, so few of our files change. Then, one at a time and with no hurry, move the plain copies and length checks to Android's own tools.
- **Way back:** the old file stays in place until a release with the new one has gone well. Going back is one line in `app/build.gradle.kts` and one small check in `BakedAudioCache`.
- **Do not take FFmpeg 9.1 yet.** Its AAC sound encoder never finished two of our own test sounds, one of them with the older method too (section 6). FFmpegKitNext 9.0.2 carries FFmpeg 9.0.2, from before the rewrite in 9.1; we have not tried it on these sounds.
- **The licence is the owner's decision.** The shipped file is GPL 3 or later, not LGPL as some of our notes said. The facts are in section 1.
- **Proof:** on the cloud emulator, Android's own tools did the four hardest kinds of call that need no ffmpeg filter: the ordinary copy, the long-export join, the reverse and the loudness reading. Every frame was there and in order. **What it did not do:** set them beside today's library, which crashes on the emulator. The comparison is with ffmpeg 9.1 on a PC; the one with 6.0 needs a phone (section 7). FFmpegKitNext itself was not built or tested.

## How sure we are

| | |
|---|---|
| **Proven on a phone** (older records in this repository, not new runs) | The toolkit loads and works on the Note 9. x264 reversed a clip there on 2 July (`292cd62`). `libopenh264` is refused there (16 July). `h264_mediacodec` there needs nv12 and a key frame each second (18 December) |
| **Proven on the emulator** (new) | The Android-only route: section 6. Also that today's library loads there, says 6.0, and crashes at its first command |
| **Proven on a PC** (new) | Our real commands on FFmpeg 9.1, with one hang and two colour differences: section 6 |
| **Read from the file or from source code** | Licence, contents, sizes, page alignment. That FFmpegKitNext 9.0.2 has the methods we call |
| **Guessed** | Which source built our file. How big our own build would be. Why the 12-17 check missed x264. Marked as guesses where they appear |

**The emulator cannot run today's library at all.** Every before-and-after comparison of the toolkit therefore needs a real phone. The list is in section 7.

## What the person deciding is asked

1. **May we build FFmpegKitNext ourselves, in the cloud?** Its makers publish source only. It needs a Linux or Mac machine, so it means one new cloud workflow. No ready-made file from a stranger is needed.
2. **With x264 or without it?** Section 1 has the facts. Without it, two fallbacks need another encoder first (section 3).
3. **When?** Not needed for launch on technical grounds. The source and notice questions in section 1 exist today, whatever we choose here.

---

## 1. The licence

This section states facts. It does not recommend a licence. Points marked **[lawyer]** need one.

### What the shipped file says about itself

Read from `app/libs/ffmpeg-kit-full-6.0-2.LTS.aar` by searching the bytes of its native libraries and unpacking its text files:

| Where | What it says |
|---|---|
| `libavcodec.so`, `libavformat.so`, `libavfilter.so` | "GPL version 3 or later" |
| `libavcodec.so` | contains x264: the names `libx264`, `libx264rgb`, and x264's own copyright line, 2003-2023 |
| `res/raw/license.txt` | the full text of GPL version 3 |
| `res/raw/license_x264.txt` | the full text of GPL version 2 |
| `res/raw/source.txt` | points to the retired project's wiki, which is **not** where this rebuilt file came from |

FFmpeg sets that licence line itself when it is built. The public recipe for this file has `--enable-gpl` and `--enable-x264`, which agrees. The library's own build settings line is empty in this file (the emulator printed it), so the recipe is the only place that lists them.

### What our own notes said

Four places called it LGPL or explained a missing feature by an LGPL licence. The licence words were corrected in `d27650ab7`, comments and a card only:

- `tasks/jobs/PTK-1_joybot_player_toolkit.md:13`
- `app/src/main/java/com/fadcam/ui/faditor/slides/SlideEncoder.java:30`
- `app/src/main/java/com/fadcam/ui/player/edit/EditRecipe.java:12`
- `app/src/main/java/com/fadcam/ui/player/edit/QuickEdits.java:96`

Three of the notes also said there is **no x264** in our build (`EditRecipe.java:25`, "checked 12-17"; `SlideEncoder.java:30-31`; the card, line 13). There is:

- The file holds x264, as the table above shows.
- On 2 July 2026 the reverse bake was forced to x264 and worked on the Note 9 (commit `292cd62`, `tasks/handoff.md`). The library file has not changed since 5 June.
- The emulator could not confirm it, because the library crashes there (section 6).
- Guess: this build leaves out the encoders' long descriptive names, so a search for one of those would find nothing. The 12-17 search itself was not written down.

Corrected in `81d8a33c1`, words only. The 12-17 check missed it.

### The app's own licence

`LICENSE` is GPL version 3, because Joy Creator is built on FadCam, which is GPL 3 (`AboutCredits.java:18`). A GPL-3 app and a library that is "GPL 3 or later" fit together. x264 is offered under the GPL version 2 or later, which allows version 3. So using this library **does not add a new kind of licence** to an app that is GPL 3 anyway.

`tasks/audits/fadcam_inventory_20261028.md:114-121` says the app stays GPL 3 while FadCam code ships in it. If the app were ever to leave the GPL, this library would have to change as well.

### What the GPL asks for this library

From the GPL 3 text in our `LICENSE`:

- **Source (section 6).** Whoever gives out the program must also give the "Corresponding Source": the source of the exact version, plus the scripts used to build it. When people download the app, the source may sit on another server, with clear directions beside the download, for as long as the app is offered.
- **Notices (sections 4 and 5).** Keep the copyright and licence notices and give people the licence text.
- **No extra limits (section 10).** We may not add restrictions on what people do with it. **[lawyer]** Whether an app shop's own terms fit with this is an old argument that we cannot settle.

**Where we stand today:**

| Asked | Today |
|---|---|
| The app's own source is reachable | Yes: public repository, linked from About |
| The licence is named | Yes: "Licensed under GPL-3.0" is in the app's texts |
| The app names FFmpeg and x264 | **Not found** in the app's screens or its `assets/licenses` (that folder has localvqe and mediapipe only) |
| The library's source and build recipe, for the exact file | **Not settled.** The built file is in our repository but not its source, and we cannot yet say which source made it (section 2). **[lawyer]** Whether pointing to the recipe's public repository is enough |

A build we make ourselves closes the last row, because we would know the exact source and could publish it. Naming FFmpeg and x264 in About could be done today without changing any library. `tasks/POINTS.md:310` (SH2-l) and `launch/store/release-checklist.md:80` already track the source offer.

### Patents are a separate matter

A software licence does not cover patents on the H.264 video format. FFmpeg's makers say they cannot tell which patents apply ([ffmpeg.org/legal.html](https://ffmpeg.org/legal.html)). Via LA runs a licence programme for H.264 which, by its own page, has thresholds below which certain royalties are not charged ([via-la.com](https://www.via-la.com/licensing-2/avc-h-264/)). **[lawyer]** Whether any of that touches this app. One technical fact for that talk: with the phone's own encoder the phone maker supplies the H.264 encoder; with x264 we do.

### What each choice changes

| | With x264 | Without x264 and `--enable-gpl` |
|---|---|---|
| Library's licence | GPL 3 | LGPL 3 (FFmpegKitNext's own licence; FFmpeg itself is LGPL 2.1 or later) |
| The app's licence | GPL 3 (FadCam) | Still GPL 3 (FadCam) |
| Source and notices owed | Yes | Yes, for the library; and people must be able to swap the library. **[lawyer]** for the details |
| Work first | None | Another encoder for two fallbacks (section 3, "Who uses x264") |

x264 is also sold under a commercial licence ([videolan.org](https://www.videolan.org/developers/x264.html)). Its price was not looked up.

---

## 2. What the app ships now

The 6.0 that the orchestrator read off the phone is right: the file says FFmpeg `n6.0`, kit `6.0`.

| | |
|---|---|
| File | `app/libs/ffmpeg-kit-full-6.0-2.LTS.aar`, 24,860,112 bytes |
| SHA-256 | `878680E479B5340012E2B1289A68EE3DE8B57B44BA37915FD5C21EBC23355000` |
| Into the app by | `app/build.gradle.kts:276`, with `com.arthenica:smart-exception-java:0.2.1` on `:277`; in the repository since `5abcbbe52` (2026-06-05) and unchanged since |
| Processor | 64-bit ARM (`arm64-v8a`) is the only one we ship |
| Size in the app | ten ARM libraries, 26.3 MB unpacked, 12.7 MB packed. `libc++_shared.so` (1.8 MB of it) is shared with OpenCV and would stay |
| 16 KB pages | **Passes.** All ten ARM libraries have 16,384-byte load alignment, and the RELRO check that Google also describes passes for all ten. Play's own report of 2026-11-14 agreed: 21 of 21 of the app's libraries |
| Built for | Android 9 (API 28), while the app says it runs from API 24. On Android 7 to 8.1 the library may fail to load. **Not tested** |
| Built with | NDK r27, clang 18.0.4 |

Google: updates without 16 KB support cannot be released from 1 February 2027 ([developer.android.com](https://developer.android.com/guide/practices/page-sizes)). Ours has it.

**Inside:** x264, LAME (MP3), Opus, Vorbis, Theora, VP8/VP9, WebP, PNG, FreeType, zimg, soxr, OpenSSL, iconv. **Not inside:** x265, OpenH264, fdk-aac, vid.stab, libass (subtitles), rubberband; nor libjpeg-turbo, libtiff and giflib, whose licence texts the kit does carry (JPEG, TIFF and GIF are done by FFmpeg's own code).

### Who made it, and what if they vanish

- Our file is **byte for byte the same** as the one in FadCam's repository ([anonfaded/FadCam](https://github.com/anonfaded/FadCam), `app/libs/`, put there on 2025-12-18 by commit `920fd6804e`).
- The recipe is public: [fadsec-lab/ffmpeg-kit-16KB](https://github.com/fadsec-lab/ffmpeg-kit-16KB). It writes down the full build command.
- **Our file is not that repository's v3.0 download.** That one has the same name but is 24,969,522 bytes with another SHA-256.
- **Which source built ours: probably, not proven,** the v3.0 source (`d633c47`) plus a fix for NDK r27 that was committed as `f6c76eac` 41 minutes after our file went into FadCam. The file cannot settle it: asked for its build date, it answers 0. Only FadCam's author can say for certain. This matters because the GPL's source duty is about the exact version.
- **If they vanished,** our app would still build: the file is in our own repository. We would lose the recipe unless we had copied it. Copying it is step 0 below.

---

## 3. Every place that uses it

Search for the toolkit's names in the app and its tools: **68 files mention it (the notes in `tasks` and other .md files not counted); 24 shipping Java files really call it**, plus 2 debug screens and 1 older phone test. The others are comments, test stand-ins and scripts.

- **Reflection:** none. No class is looked up by name.
- **Our own native code:** none calls it. `cpp/CMakeLists.txt:69-70` and `cpp/studio_voice_rnn.c` only explain why we wrote our own voice cleaner: the kit's `arnndn` filter reads memory it never set.
- **Build files:** `app/build.gradle.kts:160-164` (one copy of `libc++_shared.so`), `:276-277`; `gradle/libs.versions.toml:68`; `app/proguard-rules.pro:56-68` and `:167`. Line 68 keeps a class that no longer exists.

Paths below are under `app/src/main/java/com/fadcam/`. "Copy" means the picture and sound are moved to a new file without being re-made.

### A. Plain copies and joins (no ffmpeg needed in principle)

| Where | What it runs | When a person meets it | If it fails |
|---|---|---|---|
| `playback/FragmentedMp4Remuxer.java:431`, `:501` | copy to an ordinary MP4, index first (`-c copy -movflags +faststart`) | opening a recording in Studio | the original is used; it may seek badly |
| `service/BatchMediaActionService.java:258` | the same | Records, "convert" | counted as failed in the summary |
| `service/BatchMediaActionService.java:328` | join by list, copy | Records, "merge" | tries D below |
| `ui/RecordsAdapter.java:3358` | copy | Records, "Fix Video" | "Couldn't repair the video. The original is unchanged." |
| `ui/faditor/export/ExportManager.java:3282` | join the parts of a long export and add the sound; `-f concat`, `-map`, copy | **every long export** | **the export fails** at its last step |
| `ui/faditor/export/ExportManager.java:3481` | take the sound out, copy, `-f ipod` | sound-only export of a range | the export fails |
| `ui/faditor/export/PreTrimCache.java:205` | cut a piece, copy, keep times (`-copyts`) | before an export | the whole original is used, slower |
| `ui/faditor/export/ReversedSegmentCache.java:266`, `:438` | join pieces; copy with `hevc_metadata` crop | reversing a clip | as in D |

### B. Questions about a file (ffprobe)

| Where | Asks | If it fails |
|---|---|---|
| `ui/RecordsAdapter.java:2535`, `:2561`; `ui/faditor/FaditorEditorActivity.java:56813`; `ui/faditor/VideoSourceBottomSheet.java:730`; `ui/faditor/ai/actions/SourcesActions.java:458`; `ui/library/VideoLengths.java:121` | length | Android's own reader is asked, or no length is shown |
| `service/BatchMediaActionService.java:549` | tracks and formats | treated as not known |
| `ui/library/DetailsReader.java:99` | all details | fewer details are shown |
| `ui/player/edit/MediaProbe.java:38` | size, length, sound, turn | the player edit stops with a message |
| `ui/player/edit/QuickEditRunner.java:712`; `ui/faditor/export/ReversedSegmentCache.java:299` | the time of every frame | the edit stops; the reversed clip plays forward |
| `ui/faditor/audio/StudioVoiceRender.java:223` | sound tracks | "Couldn't clean this audio. The original is still there." |

### C. Sound work (needs ffmpeg's sound filters)

| Where | Needs | When a person meets it | If it fails |
|---|---|---|---|
| `ui/faditor/audio/BakedAudioCache.java:515`, `:578`, `:733` | `highpass afftdn acompressor loudnorm atrim adelay apad aresample`, AAC 192k | clean-up on a clip | a message; the clip is unchanged |
| `ui/faditor/audio/VoiceCleanBake.java:301-308` (called from `:146` to `:231`) | `highpass agate equalizer highshelf deesser acompressor asoftclip bandreject loudnorm`, raw float in and out, AAC, WAV | Clean my voice | a message; the clip is unchanged |
| `ui/faditor/audio/StudioVoiceRender.java:200-208` | `pan afftdn astats ametadata join anullsrc concat`, AAC, FLAC 5.1 | Studio Voice | as above |
| `ui/faditor/audio/LoudnessAnalyzer.java:94`, `:137` | `ebur128` | loudness readout | no reading |
| `ui/faditor/audio/LoudnessAnalyzer.java:231`, `:261` | `loudnorm` twice, picture copied, AAC 256k | exports with a loudness target | the export is kept, not levelled |
| `ui/faditor/audio/CleanSoundReversed.java:72` | `areverse`, AAC | reversed clip with cleaned sound | that sound is not used |
| `ui/faditor/export/EncoderDelay.java:80` | AAC to raw | hidden check of the phone's encoder | no correction is made |
| `ui/faditor/export/ExportManager.java:1524`, `:1530` | `loudnorm`; MP3 (LAME), WAV, AAC | "send just the sound" | the export fails |
| `ui/faditor/transcript/TranscriptionEngine.java:519`, `:530` | 16 kHz mono, `aresample=async=1` | captions and transcripts | no transcript |
| `ui/library/VideoKeepRun.java:68` | copy, AAC 192k, or MP3 | "keep the sound" of a video | "Couldn't save the sound" |

### D. Picture work (needs ffmpeg's encoders or filters)

| Where | Needs | When a person meets it | If it fails |
|---|---|---|---|
| `ui/faditor/export/ReversedSegmentCache.java:252`, `:275` with `ReversePieces.java` | `reverse areverse`; `hevc_mediacodec` twice (nv12, yuv420p), then **`libx264`** | reversing a clip | the clip plays forward |
| `service/BatchMediaActionService.java:347` | `concat` filter, **`libx264`**, AAC | merging clips that cannot be joined by copy | counted as failed. It also fails when any clip has no sound |
| `ui/faditor/slides/SlideEncoder.java:78` | numbered PNGs, `pad anullsrc`; `libopenh264` (never there), then `mpeg4` | slides | "Slide import failed" |
| `ui/player/edit/QuickEditRunner.java:694`, `:793`, `:999`, `:1073` with `EditRecipe.java` and its helpers | `h264_mediacodec` twice, then `mpeg4`; `transpose hflip vflip rotate scale crop setpts fps atempo hue colorbalance eq curves noise unsharp lutrgb blend sendcmd gblur overlay split reverse concat palettegen paletteuse fade color dynaudnorm amix asendcmd volume afade alimiter`; GIF, FLAC | every edit in the player's toolkit | a message; the original is unchanged |
| `ui/player/edit/FaceTracker.java:78` | small raw frames through a **named pipe** | face blur, lock on eyes, crop follows face | the edit stops with a message |
| `ui/player/edit/FramePipe.java:71` | takes drawn pictures through a **named pipe** | titles and MusicScape looks | the edit stops with a message |

Stop buttons: `VoiceCleanBake.java:56`, `StudioVoiceRender.java:203-205`, `ExportManager.java:4225` (this one stops **every** ffmpeg run in the app, not only the export's).

Debug and test only: `app/src/debug/.../FieldTakeProbe.java:210`, `app/src/debug/.../QuickEditBenchActivity.java:840`, `:893`, `app/src/androidTest/.../VoiceAwkwardPhoneTest.java:79`.

### Who uses x264, and who avoids it because of the old note

- **Use it, as a last resort:** `BatchMediaActionService.java:347` (merge) and the third try in `ReversedSegmentCache.java` (reverse).
- **Avoid it because of the note:** `EditRecipe.ENCODERS` goes from the phone's encoder straight to `mpeg4`, an older format with larger files. `SlideEncoder` tries `libopenh264`, then `mpeg4`. Neither was changed here.
- **A possible small gain in `SlideEncoder`:** its first try, `libopenh264`, can never work with this library. Trying `libx264` there instead could give smaller slides that look better. If x264 is to be left out, that dead try can simply go. The test it needs on a phone: import one slide with moving parts, once each way; compare the time, the file size and the picture; then put the slide **first** in a project before a clip with sound, play it and export it. `SlideEncoder.java:58` ("OpenH264 (BSD, in ffmpeg-kit-full)") is a leftover note that is also wrong for our file.

### Faults seen on the way, not fixed here

- `RecordsAdapter.java:3358` puts file paths into the command without quotes. From reading it, a name with a space would break "Fix Video". Not run. Nobody can meet it now: its menu line is commented out (`RecordsAdapter.java:1330`).
- `BakedAudioCache.java:748` looks for text that starts with `saf:`. The new toolkit writes `ffkitsaf:`. Unchanged, a second pass would reuse a one-time handle and fail. **This is the one line that must change with the swap.**

---

## 4. What a replacement must do

A test can run each line. "Now" is what covers it today.

| # | Must | Now |
|---|---|---|
| 1 | A fragmented recording becomes an ordinary MP4: all frames, in order, index first, sound within 1 ms of where it was | new test here |
| 2 | The same for a film with B-frames | new test here |
| 3 | Two parts and one sound track join: all frames, in order, sound within 25 ms | new test here |
| 4 | A reversed clip has all frames, last first, sound within 40 ms | new test here; `run-reversebake.sh` |
| 5 | Loudness reads within 0.2 LUFS of ffmpeg's `ebur128`; silence reads as silence | new test here; `run-loudness.sh` |
| 6 | Every player edit gives the right length, size and sound | `run-quickedit.sh ffmpeg` |
| 7 | `loudnorm` still prints the text our code reads | `run-loudness.sh`, `run-bakedparse.sh` |
| 8 | The encoder list holds what we call: `aac libmp3lame flac pcm_s16le pcm_f32le mpeg4 gif h264_mediacodec hevc_mediacodec`, and `libx264` if kept | `ToolkitStartsTest` writes the lists to a file |
| 9 | Every filter named in section 3 is there | as 8 |
| 10 | A file picked through Android's file picker can be read **twice** in one job | **needs a phone** |
| 11 | Stopping a job stops it, and only it | **needs a phone** |
| 12 | Named pipes work both ways (face blur, titles) | **needs a phone** |
| 13 | The phone's encoders accept our settings (Note 9: nv12 and a key frame each second) and the files play in the phone's own gallery | **needs a phone** |
| 14 | AAC at 192k ends on **both** hanging sounds of section 6 | keep both recipes as a test |
| 15 | All ARM libraries pass 16 KB alignment and RELRO | script on the built file |
| 16 | The app starts and loads the library on Android 7 or 8 | **needs a phone or an ARM image** |

---

## 5. The options

### Option 1: FFmpegKitNext, built by us (recommended)

[github.com/arthenica/ffmpeg-kit-next](https://github.com/arthenica/ffmpeg-kit-next)

| | |
|---|---|
| Who | The original FFmpegKit author, and a few others. It calls itself the official continuation. In practice it rests on one main person |
| Newest | v9.0.2, 24 October 2026, with FFmpeg 9.0.2. **Source only, no built files** |
| Licence | LGPL 3; GPL 3 when built with `--enable-gpl` |
| Processors | ARM 64 and 32 bit, x86 64 and 32 bit. Android 7 (API 24) and up, which matches our app |
| 16 KB | Its build script passes `max-page-size=16384` for 64-bit ARM and x86, and its change list says it was added in v6.1.0. We would check our own file |
| Size | Unknown until built. The same choices as today should land near today's 12.7 MB; leaving out what we do not use should make it smaller |
| Covers | All of A, B, C and D |
| Our code | We checked its v9.0.2 source: the classes and methods we call are there under the same names, now written in Kotlin and callable from Java |

Known differences and risks:

- `saf:` became `ffkitsaf:` (section 3, faults).
- **Named pipes are marked as deprecated** since 9.0.1. They are still there. `FaceTracker` and `FramePipe` use them and should move to its new streams later.
- An open report says video made with the phone's encoders (`h264_mediacodec`, `hevc_mediacodec`) plays black or stuck in some players ([issue 51](https://github.com/arthenica/ffmpeg-kit-next/issues/51)). One person traced it on a Samsung S24 Ultra. The author will not patch it. **Our reverse and player edits use these encoders, so this must be looked at on our phones before release.**
- An open report about `saf:` handles that are not found ([issue 91](https://github.com/arthenica/ffmpeg-kit-next/issues/91), 24 December 2026). We only pass handles we just made.
- It must be built on Linux or a Mac. Windows is not supported for Android builds, and its WSL route is untested by them. This PC has no WSL.

### Option 2: a ready-made file from someone else

| | [ffmpegkit-maintained](https://github.com/ffmpegkit-maintained/ffmpeg) | [vickyoo7/ffmpeg-kit-android](https://github.com/vickyoo7/ffmpeg-kit-android) |
|---|---|---|
| Who | Says itself that it is not connected to the original project. Also sells a paid version | One person |
| Newest | 8.1.9 and 6.0.4, 26 September 2026, on Maven Central | v9.0.2, 18 October 2026 |
| Licence | LGPL and GPL versions | LGPL build scripts |
| Processors | ARM 64, x86 64 | five |
| Size | full: 31.1 MB, full GPL: 37.1 MB, for two processors | 78.1 MB for five |
| 16 KB | claimed, **not checked by us** | claimed, **not checked by us** |
| Covers | all, if the claims hold | all; keeps `saf:` |

Least work, most trust. We would again ship a file whose exact source we take on someone's word, which is the open question we have today. Nothing was downloaded from either.

### Option 3: rebuild the old 6.0 from its public recipe

Changes no behaviour, and settles which source we ship. It does **not** solve the retirement: the FFmpeg inside stays old. Worth doing only if a known source is needed before the swap can happen.

### Option 4: Android's own tools and Media3, with no ffmpeg

| | |
|---|---|
| Who | Google. Media3 is already in the app (our patched 1.8.0; the newest is 1.11.2, 21 December 2026) |
| Licence | Apache 2.0 |
| Size | almost nothing added; removing ffmpeg would save about 12 MB packed |
| Covers | A and B. Reversing, with new code (tried in the proof). Loudness reading, with new code (tried in the proof) |
| Does not cover | the sound filters in C (noise, levelling, de-essing), the filters in D, MP3, FLAC 5.1, GIF |
| Risk | Reads fewer kinds of file than ffmpeg. Each phone's encoder differs. Dropping ffmpeg fully would mean writing about 20 sound and picture filters ourselves |

### Option 5: do nothing for now

Safe for launch. The cost grows slowly: no security fixes for a library that opens files from strangers.

### Recommendation

**Option 1, then the easy half of option 4.** It is the only route that covers every call, comes from the original author, and gives us a file whose source we know. Moving section A to Android's tools afterwards takes the most common jobs, opening a recording and finishing a long export, off ffmpeg.

### Order of steps

| Step | What | Done when |
|---|---|---|
| 0 | Copy the current recipe's source into our own fork. Name FFmpeg (and x264) in About | the links work |
| 1 | Record today's results on the Note 9: phone checks 1 to 4 in section 7 | the numbers are in this file |
| 2 | Build FFmpegKitNext 9.0.2 in a cloud workflow: ARM 64 to ship, x86 64 **for tests only**, API 24, the libraries of section 2, x264 as decided. Print sizes, page check, licence line and SHA-256 | the file passes checks 8, 9 and 15 |
| 3 | On a branch: change the Gradle line, the `saf:` check and the keep rules | the app builds; checks 1 to 9 and 14 pass on the emulator |
| 4 | Phone checks 5 to 9 in section 7 | a person has watched the files |
| 5 | Release to testers first | one test release with no new ffmpeg failures |
| 6 | Later, one at a time: move A, then B, to Android's tools, keeping ffmpeg as the fallback at first | each passes checks 1 to 3 |

**Before anything we built is shipped** (step 5 at the latest), both of these must be done. The trial build does not need them, because its library is handed to nobody:

1. **Compare six sources with their original projects:** lame, giflib, soxr, libiconv, gnulib and gnu-config. The build takes them from the FFmpegKitNext author's copies, by commit id. That proves that nobody changed them since we looked, not that they are what the original projects published. The other sources were compared and are the same (`tools/ffmpegkitnext/sources.txt` on the branch `surface/ffmpegkitnext-trial`, last column).
2. **Put `verification-metadata.xml` in place** beside the build script. It holds the checksums of the Android and Kotlin build tools that Gradle downloads. The first trial run writes it; it must be read, kept in the repository, and a build must have passed with it.

**Way back.** Up to step 5: put the old Gradle line and the `saf:` check back. The old file stays in `app/libs` until a release with the new one has been out without trouble. Files made by either toolkit are ordinary MP4s, so nothing people have made is affected.

An extra gain from step 2: an x86 build lets the emulator run ffmpeg for real, which it cannot do well today.

---

## 6. The proof

**What was tested.** Test code only, in `app/src/androidTest/java/cc/joycreator/ffmpegplan/`, never part of the released app. It uses Android's file reader and codecs, and Media3's MP4 writer, all already in the app. The films are 6 seconds long and show their own frame number as shades of grey, and the sound changes pitch and level at exactly 3 seconds, so a lost frame, a wrong order or a late sound shows up as a number.

**Runs.** Cloud emulator, Android 11, x86.

| Run | At | Result |
|---|---|---|
| [51753375640](https://github.com/JoyRaptor/JoyCreator/actions/runs/51753375640) | `fd3637a02` | Android route: 3 of 5 passed. Two films came out with no sound. Today's library: crashed in all four of its classes, twice each |
| [51756750690](https://github.com/JoyRaptor/JoyCreator/actions/runs/51756750690) | `81d8a33c1` | Android route: 5 of 5 passed |

The lost sound was a mistake in the test's copying code, and a real copier could make it too: Android 11 gives the first sound packets a time below zero, and the code took that for the end of the file.

**Results.** "PC ffmpeg" is version 9.1 with the app's own arguments. **It is not today's 6.0.** All files were measured by the same script on the PC. All have 180 of 180 frames in the right order, and the index first.

| Call | | Size | Sound length | Sound against picture |
|---|---|---|---|---|
| Fragmented recording to ordinary MP4 | PC ffmpeg | 404,932 B | 6.021 s | 0.4 ms early |
| | Android | 798,362 B | 6.037 s | 0.4 ms early |
| The same, film with B-frames | PC ffmpeg | 362,596 B | 6.000 s | 0.0 ms |
| | Android | 755,033 B | 6.016 s | 0.0 ms |
| Join two parts and a sound | PC ffmpeg | 403,345 B | 6.000 s | 21.4 ms early |
| | Android | 796,553 B | 6.016 s | 0.0 ms |
| Reverse, in pieces of 60 frames | PC ffmpeg (x264) | 548,088 B | 6.000 s | 21.0 ms early |
| | Android (emulator's encoder) | 2,578,528 B | 5.995 s | 16.0 ms late |
| Loudness of the film | PC ffmpeg | | | -11.0 LUFS |
| | Android | | | -11.0 LUFS |

What the numbers say:

- **Size.** Media3's writer keeps about 393,000 bytes free at the front of each file for its index. That is a fixed cost, not a share of the film. It can be turned off, but then the index goes last.
- **The reverse's size** says nothing about quality: the two encoders were given different targets.
- **The 21 ms in ffmpeg's join** is one sound packet. Whether 6.0 does the same in real exports is worth a look on the phone.
- **The check can fail:** the join test also joins the parts the wrong way round and requires that to be rejected.
- Six frames from each of three pairs of files (join, reverse, film with B-frames) were also looked at side by side, and match.

**Today's library on the emulator.** It loads, and says FFmpeg n6.0, kit 6.0. Its first command then kills the app inside the emulator's ARM translation (SIGILL in `libndk_translation.so`). No encoder list, no x264 run and no output files came out of it. The four `Toolkit...` classes now skip themselves there and are ready for a phone.

### FFmpeg 9.1 hangs on two of our sounds

Found while running our own suites against the PC's FFmpeg 9.1: `run-quickedit.sh ffmpeg` never finished, and neither did `run-cleanalign.sh`. Each was narrowed down to one sound going into `-c:a aac`. The sounds, so that they can be made again:

- **Sound 1**, from `run-quickedit.sh`: 44.1 kHz, one channel, 8 seconds. A 440 Hz tone with silences: the suite's own test film from 4 s to its end.
- **Sound 2**, from `run-cleanalign.sh`: 48 kHz, one channel, 14 seconds. The source is `writeSource(f, 48000, 16)` in `CleanAudioAlignTest.java`; the filters are the app's own noise removal on the clip from 8 to 14 s, so 8 seconds of silence and then 6 of sound. As one ffmpeg filter line: `atrim=start=8:duration=6,asetpts=PTS-STARTPTS,apad=whole_dur=6,aresample=48000,apad=pad_len=1200,afftdn=nf=-25,atrim=start_sample=1200,asetpts=PTS-STARTPTS,aresample=48000,adelay=delays=8000:all=1,asetpts=N/SR/TB`. Made again this way it was the same, sample for sample. The filters alone take under a second.

What each method did. "Hangs" means stopped by us after 9 seconds; the ones that finish take under 2.

| Sound and rate | Default method | `-aac_coder twoloop` | `-aac_coder fast` |
|---|---|---|---|
| Sound 1, 192k | **hangs** (also after 60 s) | finishes | finishes |
| Sound 2, 128k | finishes | **hangs** | finishes |
| Sound 2, 192k | **hangs** | **hangs** | finishes |
| Sound 2, 256k | finishes | finishes | finishes |

- One run of sound 2 at 192k with `twoloop` had used 277 seconds of processor time and written nothing.
- Turning off `-aac_pns` or `-aac_tns` with `twoloop` did not help on sound 2.
- FFmpeg's change list for 9.1 (20 November 2026) says "extensively improved AAC encoder", and its default method is a new one. But the older `twoloop` hangs as well, so the new method is not the whole story. **The cause inside FFmpeg is not known.**

**A smaller case, 29 and 30 December.** `VoiceEdgesTest` stopped on the same thing: every piece cut from the middle of a clip begins with silence. A plain tone is enough to show it. The file is one channel, 48 kHz, 1 second of silence and then a 300 Hz tone of 4 seconds:

`ffmpeg -nostdin -v error -y -f lavfi -i sine=frequency=300:sample_rate=48000:duration=4 -af adelay=delays=1000:all=1 -c:a aac -b:a 192k -f mp4 out.m4a`

On this PC's 9.1 (the "essentials" build from gyan.dev) it did not end within 20 seconds and was stopped. One change at a time, each of these ended within about a second: no silence, silence at the end instead, two channels, 128k, 160k or 256k, `-aac_coder twoloop`, `-aac_coder fast`, or 44.1 kHz. So this tone needs one channel, 192k, 48 kHz and silence first, all together; sound 1 hangs at 44.1 kHz too, so that is not a rule for every sound. The app carries FFmpeg 6.0, from long before 9.1; this command was not tried on it. `run-voicepreview.py` tries the command first and says NOT RUN for those pieces where it hangs.

Our app encodes AAC at 192k in most of its sound work, so FFmpeg 9.1 could freeze a clean-up or an edit. **Stay on 9.0.x, and test 9.0.2 on both sounds before trusting it** (check 14); we have not. `fast` finished every time we tried it, but on two sounds only, and we did not judge how it sounds: it is a help for test runs on a PC, not a choice for the app. We found no public report of the hang. It was not reported by us: that is a public post, for the owner to allow.
### Our command lines on a newer FFmpeg

Our existing suites send the app's real commands to the PC's ffmpeg. Run here one at a time against 9.1, with `-aac_coder twoloop` added, which gets past the hang on sound 1 (it does not on sound 2):

| Suite | Result |
|---|---|
| `run-loudness.sh` | 41 passed, 0 failed |
| `run-reversebake.sh` | 19 passed, 0 failed; on real films 9 passed, 0 failed |
| `run-quickedit.sh ffmpeg` | rules: 452 passed, 0 failed. Real runs: **68 passed, 2 failed** |

The two failures are both about colour in the player's edits, and passed on 22 December on a PC ffmpeg whose version was not written down (commit `2141b614f`):

- A music look over a dark part shifts the picture's colours: 123 62 28 became 116 57 29. In a separate try the shift came with the mp4's colour label getting lost when 9.1 wrote it as `mpeg4`, filter or not.
- A half see-through white title came out at 69 where the test wants 115 to 160. Cause not found.

So the commands still run on a newer FFmpeg, but **two edits would look different**, and must be compared on 9.0.2 before the swap (check 6).

### What an emulator cannot show about a real phone

- **The phone's encoders and decoders.** The emulator has Google's software ones. Speed, picture quality, odd sizes and refused settings are all different on a Note 9.
- **Speed, heat and memory.** The times here mean nothing for a phone.
- **The ARM library as it really runs.** The emulator translates it on a PC processor.
- **Files from the picker, and folders on a memory card.**
- **Whether a phone's own gallery plays the result.**
- **Large files.** The test films are 6 seconds long and 640 x 360.

---

## 7. What the second half would cost

**Files it touches:**

| File | Change |
|---|---|
| `app/build.gradle.kts:276-277` | one dependency line; Kotlin's library if it is not already there |
| `app/libs/` | the new file; the old one goes a release later |
| `app/proguard-rules.pro:56-68` | drop the dead rule; the rest still fits |
| `ui/faditor/audio/BakedAudioCache.java:748` | accept `ffkitsaf:` |
| a new workflow in `.github/workflows` | builds the toolkit |
| About, `assets/licenses` | the notices |
| `tools/jvm-harness/stubs-ffmpeg`, `stubs-fmp4` | only if a signature differs |
| `player/edit/FaceTracker.java`, `FramePipe.java` | later: streams in place of named pipes |
| step 6: the files in table A | one small new class for the copies, and one call changed in each |

**Work:** steps 2 and 3 are small in code. The unknown is the first cloud build of the toolkit: it compiles FFmpeg and about 15 libraries, it may take several tries, and we have no measured time for it. After that, expect one app build and one emulator run per try.

**A person's time:** the phone checks are the real cost. Someone has to reverse, merge, clean, caption, blur and export on two phones and watch the results.

### The phone checks, in order, for the Samsung

The first four record **today's** library and can be done now, before any decision. They need a debug build of this branch with its test build, on the Note 9.

| # | Do | Keep |
|---|---|---|
| 1 | Run `ToolkitStartsTest`: `adb shell am instrument -w -r -e class cc.joycreator.ffmpegplan.ToolkitStartsTest <the app's test runner>` | the version, licence, encoder and filter lists it writes to the app's `files/avatar-emu/ffmpeg-plan` |
| 2 | The same with `ToolkitX264Test`, `ToolkitCopiesTest`, `ToolkitReverseTest` | the files, `report.txt`, the times |
| 3 | The same with `AndroidRouteTest` | the same, to set beside 2 |
| 4 | In the app, once each: reverse a clip; clean a voice picked from the file picker; face blur; a title; a music look; a see-through title; "send just the sound" as MP3; a long export | the finished files and how long each took |
| 5 | After the swap: 1, 2 and 4 again with the new library | compare with the files kept |
| 6 | Watch the reversed clip and one player edit in the Samsung gallery, not only in our app, and jump about in them (issue 51) | what was seen |
| 7 | Stop a clean-up and an export half way | that only that job stopped |
| 8 | 4 to 7 on the Note 20 | the same |
| 9 | Start the app and open a recording on Android 7 or 8, if such a phone can be found | whether the library loads |

`python tools/ffmpeg-plan/calls.py measure <files>` on the PC reads frame order, sound and index of the files from 2 and 3.

**Needs a yes first:** the workflow and Gradle changes (shared files), and the licence choice.

---

## 8. Not verified

- Which exact source built the file we ship.
- Whether that file loads on Android 7 to 8.1.
- FFmpegKitNext built by us: its size, page check and behaviour. Nothing was built.
- The 16 KB claims of the ready-made files in option 2.
- FFmpeg 9.0.2 on the two hanging sounds.
- Today's 6.0 output for the calls in the proof. The comparison is with 9.1 on a PC.
- Anything new on a real phone. No phone was used for this half; the phone facts here are from older records.
- `run-bakedparse.sh` against 9.1.
