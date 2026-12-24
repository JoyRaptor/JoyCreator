# W1-P032 JoyBrush: Quick sketch from the lock screen

State 2026-12-24: built; checked over a real lock screen, cloud emulator (`jb_pen_buttons`, `jb_lock_sketch` 51565244236). Left: the owner's pen tap on a locked phone, which needs Android 14 (the notes role; the Note 20 stops at 13).

## What the person gets
A row in JoyBrush's More menu, Pen group: "Quick sketch from the lock screen" (off by default, tick when on).
When on, Joy Creator answers Android's "new note" request (the pen tap on a locked screen once Joy Creator is the
phone's Notes app) and offers a "Quick sketch" app shortcut. It opens a small fresh board straight away, over the
lock screen. The phone stays locked, and only the drawing is reachable. It is saved in the normal JoyBrush list as
"Quick sketch 2026-12-09 14-05" (date and time). Back or the screen turning off ends it, saving the drawing.

## How
- `joybrush-android/.../quicksketch/`: `QuickSketchPolicy` (decisions), `QuickSketchName` (names), `QuickSketchSwitch`
  (enables the alias and the shortcut through PackageManager), `QuickSketchActivity` (thin door).
  Tests: `QuickSketchPolicyTest`.
- `app/src/main/AndroidManifest.xml`: `QuickSketchActivity` (showWhenLocked, turnScreenOn, never dismisses the keyguard)
  and the `QuickSketchNote` activity-alias (CREATE_NOTE filter, `enabled=false` until the row is switched on).
- `JoyBrushActivity`: a locked flag on the existing launch path (`EXTRA_LOCKED`). While set: shows over the lock screen,
  every other screen is refused (`startActivity`/`startActivityForResult` overrides: Library, file pickers, export,
  share, Studio hand-off), the Files rows are hidden, the settings row is hidden, the screen is not kept on, and
  `onStop` finishes it.
- No new permission; `app/src/play/AndroidManifest.xml` untouched (it removes FadCam's static shortcuts file, so the
  shortcut is a dynamic one).

## What was left / not proven
- Android lets another app answer the lock screen's note request only from version 14 (`ROLE_NOTES` and `ACTION_CREATE_NOTE` are API 34).
  On older phones, the Note 20 and Note 9 among them, only the icon's Quick sketch shortcut starts it.
- Checked 12-24 (`tools/cloud/emulator/scripts/jb_lock_sketch.sh`): over a PIN lock the board opens, a stroke draws, Back and the screen turning off
  both keep the drawing, Home and the menus lead nowhere past the lock, and the phone is still locked after each. The menu has no Files tile and no way
  into Joybot's chat (it holds earlier talk).
- Note 9 (queue 1460, 12-24): opened over its real lock from a cold start, Back led to the lock. Its injected pen stroke selected instead of drawing
  (probably read as a finger, which selects once a pen has been used; not proven), so nothing was drawn there.
- Owed: Joybot's menu, Fingers and pen, tick Quick sketch. On your Note 20: hold Joy Creator's icon and choose Quick sketch; does a small page open, and is it in JoyBrush afterwards? The pen tap on a locked screen needs Android 14, and the Note 20 stops at 13: on a pen device with Android 14, make Joy Creator the notes app, lock it and tap it with the pen; does the page open?
- Samsung's own "Screen off memo" cannot be hooked; this works only through the Notes role and the shortcut.
- Buttons in the editor that start other screens are not greyed while locked; they show "Unlock your phone to do that".
- A first-time person who has not chosen the Joy Creator folder gets no sketch (the door closes quietly).
