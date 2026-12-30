# Hands-on walk, Note 9, 2026-12-30 (Portal build 6dc6cac1e)

Step, what was done, what happened, OK / FAULT / UNCLEAR.

- 1. Lobby > New: 'Start new project' offers Browse device, Sound, a template, and my recordings. OK. ([s02-new-crop](s02-new-crop.jpg))
- 2. Made a film from 'every-film-0'. Clip toolbar (both ends) has no Volume, Mute or sound button and nothing says the clip is silent. UNCLEAR. ([s04-bar](s04-bar.jpg))
- 3. Add > Music or sound goes straight to Android's 'Complete action using: Files / Material Files' box: no app Library or built-in sounds offered. FAULT. I do not tap system boxes: closed with Back and used 'Tone or noise' instead. ([s07-music](s07-music.jpg))
- 4. Add > Tone or noise: a 5 s sound lands on its own row with a waveform and a speaker button. OK. The film is now 5 s while the picture is 2 s. ([s10-tone](s10-tone.jpg))
- 5. Volume: the slider takes it to 52%, the speaker button mutes, the row and the toolbar button say Muted, the waveform goes grey. OK. UNCLEAR: no Fade button anywhere in the sound's toolbar or the Volume panel. ([s15-mute](s15-mute.jpg))
- 6. Fade is only found by HOLDING the sound, then 'More', then 'Fade selected…' (under 'Delete selected'). FAULT (unclear): nothing in the sound's own toolbar or Volume panel says fade. ([s19-more](s19-more.jpg))
- 7. Fade in and out, 1 s: ramps are drawn on the sound and it now carries 4 volume points. OK. ([s23-done](s23-done.jpg))
- 8. Double-tap on the sound opens the sound editor: Level, pan, Both/Left/Right/Mono/Swap, fade In and Out sliders (so fade is here too, but only for someone who knows to double-tap), Group. OK. UNCLEAR: nothing on screen says double-tap; the title is cut off; the panel is see-through over the picture and the small text is hard to read; 'Level 0%' because the playhead sits at the start of the fade-in. ([s24-dbl](s24-dbl.jpg))
- 9. Tapped 'More' at the foot of the sound editor: the word disappears and nothing more appears; swiping up in the panel shows nothing new. FAULT. ([s27-scroll](s27-scroll.jpg))
- 10. Fade In slider dragged from 1 s to 1.99 s: the ramp on the sound follows. OK. ([s28-in](s28-in.jpg))
- 11. Play: the playhead runs to 00:05 and the mix meter shows. OK (phone volume is 0, so nothing was heard). The toolbar of a sound has no Replace / Swap sound button: changing the sound means delete and add again. UNCLEAR. ([s30-play](s30-play.jpg))
- 12. Export: 100%, saved. OK. Checked the file on the PC: 5 s picture and 5 s sound; quiet at the start (-40 dB), full in the middle (-19 dB), falling at the end (-31 dB), so the fades are in the film. OK. ([s32-go](s32-go.jpg))

## Faults, worst first

1. 'Music or sound' goes straight to Android's file box; no Library or built-in sounds (step 3).
2. Fade is hidden: hold the sound > More > 'Fade selected…', or double-tap to the sound editor; nothing on screen says either (5, 6, 8).
3. 'More' at the foot of the sound editor opens nothing (9).
4. No way to swap a sound for another; delete and add again (11).
5. Unclear: a silent clip shows no sound controls and no word that it is silent (2); the sound editor's title is cut off and its small text sits over the picture (8).

## What worked

Tone or noise adds a sound; volume; mute; fade in and out; the fade slider; play; export, with the fades really in the file.

## Not covered

The owner's clip-with-sound case: no test film with its own sound was at hand, so a generated tone on a new film stood in. A video's own sound (volume, extract, swap) and a sound brought in from the phone are not tested. Nothing was heard (volume 0).

## Left on the phone

Film 'Untitled 20' and its export.
