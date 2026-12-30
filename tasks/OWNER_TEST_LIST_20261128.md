# What to try this week (build ececb1d81, 11-28)

Everything below is in this build. Tick what works, and note what feels wrong. Your notes next Friday steer the next round.

## Before you install on the Note 20
- **Save and close any drawing first** (press Home in JoyBrush): an install closes the app.
- **Never uninstall.** That wipes your projects. If the phone says "App not installed", stop and tell me; don't uninstall.
- **First start after the install:** the app moves your old FadCam folders into the Joy Creator folders. It copies them,
  checks every file, and only removes the old copy on the next start. Allow "all files" access if it asks. The log is in
  `.joycreator/` in your Joy Creator folder.

## Studio
- [ ] **Sprite transform box:** add a sprite, set a keyframe, then move and rotate it. The box stays on the sprite.
- [ ] **Sprite effects:** hold a sprite to open its drawer, tap the **Effects** tab, and add Invert. The preview and the export
  both show it. (The Effects tab's look has not been seen by anyone yet.)
- [ ] **Ping-pong:** clip → Loop → Ping-pong → Extend. It plays backward, and the total time includes the extension.
  Jump to time inside the extension lands on the right frame.
- [ ] **Picture-in-picture sound:** two overlapping PiPs with Include audio on play together, and nothing runs past the end.
- [ ] **Tablet and sideways layout:** turn the phone sideways (or use the tablet). Back, the pin and the name sit at the start of
  the play row, and Export and Joybot at its end. There's no top bar or black strip. Upright on a phone, it's unchanged.
  Rename a project to something really long: the name should end in "...".
- [ ] **Puppets:** pin a figure, tap the puppet badge, drag a pin. The figure keeps its shape; replay the take.
  (Known: a lone Dangle pin with no bone doesn't swing yet.)
- [ ] **Motion blur:** the card has an on/off icon, hold to peek, "Export only", and the exact frame shown when stopped.
  Characters blur with their own movement.

## JoyBrush
- [ ] **Proto Pencil 2** (Pencils shelf, beside Proto Pencil): a light press stays grey, and it only goes black with a firm press.
- [ ] **Whole lines eraser** (Erasers shelf): one stroke across lines removes them, and one Undo brings them back.
- [ ] **Erase through the middle of a line:** you get two lines.
- [ ] **Make editable lines:** lasso some paint → More → Make editable lines. The paint stays under the new lines for now
  (removing it in the same step is next week).
- [ ] **Brush editor:** the pen monitor, the A/B shapes and the live test area, with your pen.

## JoyBrush with your own pen (added 12-24; only you can do these)
Everything the app does with the pen's events is checked by script; these four need the real pen and your eyes.
- [ ] Hover the pen over the page with a palette knife in hand and click the pen's side button: does the knife switch between laying paint and scraping, and does it feel handy? (W1-P030)
- [ ] Draw a line, hold the pen away from the phone and click its button: does the line go away (Undo)? Swipes and circles in the air are not built: they need Samsung's own pen kit. (W1-P031)
- [ ] Joybot's menu, Fingers and pen, tick Quick sketch. On your Note 20: hold Joy Creator's icon and choose Quick sketch; does a small page open, and is it in JoyBrush afterwards? The pen tap on a locked screen needs Android 14, and the Note 20 stops at 13: on a pen device with Android 14, make Joy Creator the notes app, lock it and tap it with the pen; does the page open? (W1-P032)
- [ ] Draw and shade with the pencil brush and the pen, light and hard, upright and on its side: does it look and feel like a pencil? (L10a)

## Avatar Studio (still being built this week)
- [ ] **Perform** shows only the character; the chip rows are faded and the text is Studio-sized.
- [ ] **Scenes:** walk a character across a scene; Send to Studio arrives as separate layers.
- [ ] **A voice on a take.**

## Library and lobby (added 12-04; the first list had none of these)
Do these on the Note 9 and the Note 20, and again after a fresh install over the top (never uninstall). Each is built and
agent-checked or host-tested; none has been seen by you.
- [ ] **Cold start into the Library:** close the app from recents, open it, tap **Library** on the home page. It opens every time,
  including straight after coming back from Settings or About (this was a dead tap before). Count looks right against yesterday.
- [ ] **Lobby on a cold start:** the front door draws, Joybot greets you as guide with Create something, Help, Show me around,
  What can I do. Tap Show me around: the rooms come one at a time, each with Take me there.
- [ ] **Previews:** scroll with an audio file, a font, a palette, a paper and a brush on screen. Audio moves, the font shows its
  own name, the rest show a swatch. The scroll stays smooth.
- [ ] **Select several:** long-press a card, tick three more, then use the bar (Move to Trash). Trash shows one Undo, and Undo
  brings all of them back.
- [ ] **Save to gallery and Details:** on one picture, Save to gallery puts it in the phone gallery. Details names the file, size
  and where it lives.
- [ ] **Sources:** the chips (recordings, drawings, avatars...) filter the list and the count follows.
- [ ] **Paste a picture:** copy a picture in another app, then Library > Add > Paste. It arrives as a new item.
- [ ] **Joy packs:** Library options > Joy packs lists what you installed; Remove, then Put back from Recently deleted.
- [ ] **Recently deleted:** trash a file, open Recently deleted from Settings, put it back. It returns to its old place.
- [ ] **Wide and sideways:** turn the Note 20 sideways. The Library grid and the lobby still fit and nothing is cut off.
- [ ] **Never lose work:** after an install over the top, the Library still shows all your projects.
Tell me anything that looks stale (an old FadCam name, a "coming soon" row) as you go.

## Remote with two phones (added 12-24; only you can do these)
Both phones need the same new version and your home Wi-Fi (the one with a password). If a step goes differently, that is the
finding: tell me which one. REM-trust, REM-fleet and FLD-e close on these.

**A. One phone and a computer**
- [ ] On the phone: lobby > **Remote** > tap the ring. On the computer, type the address the card shows. It asks for a code;
  the code on the card lets you in.
- [ ] Record from the computer: picture and sound arrive, Stop works, and the recording is in the Library with its sound.
- [ ] On the phone, tick **Trust this Wi-Fi**, allow location (only used to read the Wi-Fi's name), then **Trust it**. In a new private
  window on the computer the address now opens without a code.
- [ ] Put the phone on another Wi-Fi (a phone hotspot will do) and open Remote: the tick is gone. Back at home it stays off until
  you tick it again.

**B. Two phones filming together**
- [ ] Second phone: **Remote** > **Join as a camera**, and leave that screen open. First phone: **Remote** > **Add a phone**; the
  second one appears by name; tap **Let it join**. Both show the same number, and both ask:
  tap **Yes** on the first and **Let it in** on the second, in either order. Its live picture appears.
- [ ] Do it once more with a phone that has not joined, and tap **No** on the first: the question on the second goes away and nothing joins.
- [ ] Tick both phones and tap the one record button. Film a minute and **clap once, loudly, near the start**, where both can see
  and hear it. Stop. The second phone's recording comes over by itself.

**C. The two angles in Studio**
- [ ] Tap **Cut the angles in Studio**. Both recordings are there whole, one under the other.
- [ ] Play from before the clap. It looks and sounds like **one** moment in both. If one is early or late, say which and by about how much.
- [ ] While it plays, tap the other angle: the film cuts to it. One **Undo** takes back only that cut.

## Decisions only you can make
- **Length-change picks** page (what happens to the layers above when a transition or trim changes the length).
- **Store basics:** app ID, privacy email, Play account.
