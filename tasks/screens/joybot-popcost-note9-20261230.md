# Joybot's Text pop-up on the Note 9: "as it is" (BOT-popcost)

One phone (Android 10, 60 Hz), build 92d6fccde (claude/portal-folders), USB charging at 100 %, 22.6 -> 23.5 degrees. No prop
set, nothing changed on the phone. JoyBrush > Text > TitleScreen look > Dark Steel, words "TEST words", Size 100 %.

| What | Result |
|---|---|
| Place to the words on the drawing, five times | 3.7, 2.9, 2.8, 2.8, 2.8 s (from screen recordings) |
| Pop-up closes after the press | 1.2 s the first time, then 0.5 s; the page then stands blank until the words come |
| Frames in 30 s, pop-up open, untouched | 1827 (61 a second), 31 janky (1.7 %) |
| Frame 50th / 90th / 99th | 12 / 14 / 17 ms |
| GPU percentiles | not read |
| RenderThread / app / surfaceflinger (top, five lists) | 49 % / 64 % / 24 % of one core |
| Changed part (SurfaceDamageRegion) | not told (empty region, count 0, three times) |
| EGL_KHR_partial_update / EGL_EXT_buffer_age | yes / no entry in the dump |

Plainly: the phone places a look in about 3 s, not the emulator's 20 to 24 s. While the pop-up is open it still draws every
refresh and keeps the app at about two thirds of a core. B rounds (Joybot hidden, card kept as a picture) not run.
Also seen: at Size 100 % "TEST words" lands wider than the page on screen (cut at both ends).
