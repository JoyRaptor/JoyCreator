# Adaptive key bar: build spec

## Instructions for the builder agent
Add this to the existing remote-desktop app (phone controls a Windows PC). **Implement the behaviour below exactly.** The UI designer may change colours, icons, spacing and animation, but not key order, mode order or behaviour. Touch targets at least 44 px high.

Files: this spec (authoritative for behaviour), `keybar-profiles.json` (shortcut data; load it as data, don't hard-code), `keybar-demo.html` (tappable reference; open it in a browser). If they disagree, this spec wins. First find out which framework the phone app and PC helper use, and tell the owner anything that can't be done as written.

**Verify shortcuts before release.** Only keys marked `"verified": true` were checked against vendor documentation. All others were written from memory, and the T3 Code profile is a guess. Check each against the vendor docs or the app.

## 1. Layout
From top: PC screen view, key bar, mode label, phone keyboard. **No extra row.** The text box and key bar share one slot. Right of it is one button: **Enter**, which reads **Esc** while anything is armed or a draft is parked.

- Text box empty: the slot shows keys.
- Typing (text box mode): the slot shows the draft plus a keycap button. That button parks the draft and shows keys; Esc returns to the draft.
- Header: toggle between **Touch** and **Trackpad**.

## 2. Modes (swipe left/right)
A ring, in this spatial order:

`Media · PC · Nav · [App in front] · KEYS (home) · Taskbar · Favorites` (then wraps)

- The bar behaves like home-screen pages: **finger swipes right = App in front**, finger swipes left = Taskbar. Offer a "reverse swipe" setting.
- **Taskbar is skipped when 1 or fewer windows are open**, so Favorites takes its place.
- Mode label: `‹ left neighbour · CURRENT · right neighbour ›`. Tap a side to move, tap the centre to go home. Swiping the label always changes mode.

| Mode | Keys, in order (6 visible, rest by dragging) |
|---|---|
| KEYS | Win, Ctrl, Alt, Shift, Tab, Fn, Esc, ←, ↑, ↓, →, Del |
| App | the profile's keys in file order, then "+ Add" |
| Taskbar | open windows with real icon and name, in the order opened (positions never reshuffle) |
| Favorites | user-pinned apps, then "+ Add"; tap launches or switches |
| Nav | Esc, ←, ↑, ↓, →, Del, Home, End, PgUp, PgDn, Ins, PrtSc |
| Media | Prev, Play, Next, Vol −, Vol +, Mute |
| PC | Task Manager (Ctrl+Shift+Esc), Lock, Move window to next monitor (Win+Shift+Right), Show desktop (Win+D), Snip (Win+Shift+S), Files (Win+E), Clipboard (Win+V) |

**Players** (owner, 2026-12-30: "premium controls", the same for YouTube, VLC and others). A key with an `act` in the data shows one of our own drawn signs (`PortalPlayerSign.java`) instead of its name, and stands in one order everywhere: videos back, play, forward, full, captions, mute, quieter, louder, prev, next, slower, faster, skip, theater, mini, frame, shot, search, restart; music prev, play, next, back, forward, quieter, louder, mute, like, shuffle, repeat, search. A program that lacks one leaves it out. Only the look and the order are shared; each program keeps its shortcuts. `jump`: the seconds shown in the round arrow, only where the maker says them.

After switching apps from Taskbar or Favorites, show the App mode. When the PC's foreground app changes, stay in the current mode, update its contents, and ignore taps on app keys for 300 ms.

## 3. Gestures
- **Flick** (under 250 ms, at least 40 px, mostly horizontal): change mode.
- **Slower drag**: scroll the row to reach overflow keys. Let part of the next key peek in.
- Row with no overflow: any horizontal swipe of 40 px or more changes mode.
- A swipe or drag never presses a key.
- Keys flagged `repeat`: hold 400 ms, then repeat every 70 ms.
- Keys flagged `confirm`: first tap shows "Sure?", second tap within 2 s runs it.
- Long-press other keys: show the shortcut it sends.
Tune the numbers on a real device.

## 4. Modifiers (Win, Ctrl, Alt, Shift). Lit = armed.
| Action | Result |
|---|---|
| Tap | Armed: used by the next key **or** click/drag, then released |
| Double-tap (within 300 ms) | Locked (lit with underline): stays through any number of keys and clicks |
| Tap a lit modifier | Off |
| Esc button | All off |

- Ctrl, Alt, Shift: send key-down to the PC **as soon as they light** (so Alt gives Photoshop's eyedropper).
- Win: send only together with the next key, so Start never opens by accident. When Win is armed, offer a "Start" key.
- Releasing an unused Alt or Win: tap mask key `vkE8` first so no menu opens.
- **Armed view** (no mode swiping): Win/Ctrl/Alt/Shift pinned on the left, never scrolling; suggestions scroll beside them; Fn at the end.
- Suggestion order: keys **not on a phone keyboard** first (Tab, arrows, F-keys, Esc, Del, brackets, Enter), then letters. Within each, the front app's keys before generic ones. Suggestions = profile keys whose modifiers match exactly, plus the table below. Show a short meaning under each.
- **Alt+Tab / Ctrl+Tab:** after the first Tab the modifier stays held. Tab again cycles, Shift reverses, arrows move. Tap the modifier again to choose, Esc to cancel. A screen click chooses and releases.
- Fn swaps the row to F1–F12 (keeps armed modifiers).
- Typed character while armed: send as a shortcut and **ignore letter case** (Shift only if lit).
- Multi-character input (voice, paste, glide typing) is always text: release modifiers first.
- App "hold" keys (ZBrush Smooth/Mask/Sub): lock that modifier and stay on the App mode.

Generic suggestions:
| Held | Keys |
|---|---|
| Ctrl | Tab, ←, →, Enter, Backspace, Del, Home, End, C Copy, V Paste, X Cut, Z Undo, A All, S Save |
| Alt | Tab, F4 Close, ← Back, → Forward, Enter Properties |
| Shift | Tab, ←, ↑, ↓, →, Home, End, Enter |
| Win | Start, Tab, ←, ↑, ↓, →, D Desktop, E Files, V Clipboard |
| Ctrl+Shift | Esc Task Manager, Tab, ←, →, T Reopen, Z Redo |
| Win+Shift | ←, → Move monitor, S Snip |
| Ctrl+Alt | Tab, Del (see section 8) |

## 5. Typing
Two modes with a visible toggle. The profile's `typing` sets the default; remember the user's override per app.
- `compose`: type in the box, edit, then Enter sends it as Unicode text.
- `direct`: each character goes at once **as a virtual-key press** (use `VkKeyScanEx`; Unicode only as fallback), so app shortcuts work.
Optionally use Windows UI Automation to detect a focused text field. It is unreliable in custom-drawn apps, so it may only suggest; the manual toggle always wins.

## 6. Screen
- Touch: tap = click there, long-press = right-click.
- Trackpad: drag moves the pointer, tap = click, two-finger tap = right-click, two-finger drag = scroll, double-tap-and-hold = drag.
- Pinch zooms the phone view only.
- `drag:X` keys (Orbit, Pan) are toggles: while lit, a one-finger drag sends that mouse button plus modifiers.

## 7. Picking the profile
1. Browser in front: match `match.title` against the window title (web apps).
2. Terminal in front: look for a `claude.exe` child process or title match (Claude Code).
3. Otherwise match `match.process` (`*` is a wildcard). `explorer.exe`: class `CabinetWClass` = File Explorer; `Progman`/`WorkerW` = Desktop.
4. No match: a "Common" row: Copy, Paste, Undo, Cut, Select all, Save, Find, + Add.
A profile with `extends` shows its own keys, then the parent's. Let the user pick a profile manually. ChatGPT's browser tab may show only the chat name, so it may need the URL or a manual pick.

**+ Add:** name, pick modifiers and a key, save for that app. User keys come first and survive data updates. Users can edit or hide defaults.

## 8. Phone → PC protocol and Windows notes
Messages: `down(key)`, `up(key)`, `tap(combo)`, `text(string)`, `click/drag(button)`, `switchWindow(id)`, `launch(app)`, `obs(request)`, `lock`, `releaseAll`, heartbeat.
JSON `send` notation: `Ctrl+Shift+Z` combo; `Ctrl+K Ctrl+C` two combos in order; `hold:Shift`; `drag:Alt+Middle`; `text:/clear` (flag `enter` presses Enter); `api:obs.X`. `Num1` = numpad 1.

These notes are from memory; confirm them in Microsoft and Android docs.
- Use `SendInput` with scan codes; set the extended flag for arrows, Home, End, Ins, Del, PgUp, PgDn.
- Win+L can't be injected: call `LockWorkStation`. Ctrl+Alt+Del needs `SendSAS` from a privileged service.
- Elevated windows ignore input from a normal process; UAC's secure desktop needs a service.
- `SetForegroundWindow` is restricted: test window switching early.
- Icons: `IShellItemImageFactory`; send once and cache. List windows with `EnumWindows`, skipping hidden, tool and cloaked ones.
- OBS: use the built-in obs-websocket. `PreviousScene`/`NextScene` are placeholders: use `GetSceneList` + `SetCurrentProgramScene`. Mic mute needs the input name.
- Android: use a custom `InputConnection` so backspace on an empty field is seen; turn off suggestions while armed or direct (test on Samsung Keyboard); exclude the bar from the system Back gesture (`setSystemGestureExclusionRects`).

## 9. Safety
`releaseAll` on disconnect, app backgrounded, screen off, or missed heartbeat (2 s). The **PC helper must do this itself**; don't rely on the phone.

## 10. Acceptance checks
1. Alt, Tab, Tab, Alt: switcher cycles, then picks a window. Alt never sticks.
2. Ctrl then typed "V" pastes (not Ctrl+Shift+V), and Ctrl turns off.
3. Double-tap Ctrl, click three files: all selected; tap Ctrl releases.
4. Alt then tap screen in Photoshop samples a colour, then Alt releases; no menu opens.
5. Arm Win, cancel: Start does not open.
6. Flick right = App, flick left = Taskbar; slow drag only scrolls; neither presses a key.
7. One open window: Taskbar is skipped.
8. Kill the connection while Ctrl is held: PC releases it.
9. Dictate a sentence while armed: it arrives as text, no shortcuts fire.

## Appendix: shortcut profiles
`*` = checked against vendor docs. Unmarked = not checked.

**Photoshop** (Photoshop.exe; direct): Smaller brush `` [ `` · Bigger brush `` ] `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Deselect `` Ctrl+D `` · Free transform `` Ctrl+T `` · Softer brush edge `` Shift+[ `` · Harder brush edge `` Shift+] `` · New layer `` Ctrl+Shift+N `` · Duplicate layer `` Ctrl+J `` · Merge down `` Ctrl+E `` · Invert selection `` Ctrl+Shift+I `` · Fill with foreground colour `` Alt+Backspace `` · Fill with background colour `` Ctrl+Backspace `` · Fit on screen `` Ctrl+0 `` · Export As `` Ctrl+Alt+Shift+W `` · Brush `` B `` · Eraser `` E `` · Move `` V `` · Lasso `` L `` · Eyedropper `` I `` · Swap colours `` X ``

**Illustrator** (Illustrator.exe; direct): Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Group `` Ctrl+G `` · Ungroup `` Ctrl+Shift+G `` · Bring forward `` Ctrl+] `` · Send backward `` Ctrl+[ `` · Transform again `` Ctrl+D `` · Create outlines `` Ctrl+Shift+O `` · Outline view `` Ctrl+Y `` · Fit artboard `` Ctrl+0 `` · Selection `` V `` · Direct selection `` A `` · Pen `` P `` · Type `` T `` · Eyedropper `` I ``

**Clip Studio** (CLIPStudioPaint.exe; direct): Smaller brush `` [ `` · Bigger brush `` ] `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Deselect `` Ctrl+D `` · Scale and rotate `` Ctrl+T `` · Pen `` P `` · Brush `` B `` · Eraser `` E `` · Fill `` G `` · Swap colours `` X `` · Transparent colour `` C ``

**Figma** (Figma.exe, title " – Figma"; direct): Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Add auto layout `` Shift+A `` · Group `` Ctrl+G `` · Ungroup `` Ctrl+Shift+G `` · Frame selection `` Ctrl+Alt+G `` · Duplicate `` Ctrl+D `` · Create component `` Ctrl+Alt+K `` · Zoom to fit `` Shift+1 `` · Zoom to selection `` Shift+2 `` · Show or hide UI `` Ctrl+\ `` · Move `` V `` · Frame `` F `` · Rectangle `` R `` · Text `` T `` · Scale `` K ``

**Lightroom** (Lightroom.exe; direct): Previous photo `` Left `` · Next photo `` Right `` · Before and after `` \ `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Copy develop settings `` Ctrl+Shift+C `` · Paste develop settings `` Ctrl+Shift+V `` · Export `` Ctrl+Shift+E `` · Flag as pick `` P `` · Flag as rejected `` X `` · Remove flag `` U `` · Five stars `` 5 `` · Three stars `` 3 `` · Develop module `` D `` · Library grid `` G `` · Crop `` R ``

**After Effects** (AfterFX.exe; direct): Back one frame `` PageUp `` · Forward one frame `` PageDown `` · Split layer `` Ctrl+Shift+D `` · Trim layer in point `` Alt+[ `` · Trim layer out point `` Alt+] `` · Easy ease `` F9 `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Pre-compose `` Ctrl+Shift+C `` · Duplicate `` Ctrl+D `` · Add to render queue `` Ctrl+M `` · Play or stop `` Space `` · Show keyframed properties `` U `` · Position `` P `` · Scale `` S `` · Rotation `` R `` · Opacity `` T `` · Previous keyframe `` J `` · Next keyframe `` K `` · Work area start `` B `` · Work area end `` N ``

**Premiere Pro** (Adobe Premiere Pro.exe; direct): Add edit at playhead `` Ctrl+K `` · Ripple delete `` Shift+Delete `` · Previous edit point `` Up `` · Next edit point `` Down `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Default video transition `` Ctrl+D `` · Export media `` Ctrl+M `` · Zoom out timeline `` - `` · Zoom in timeline `` = `` · Fit sequence in timeline `` \ `` · Play or stop `` Space `` · Ripple trim previous edit to playhead `` Q `` · Ripple trim next edit to playhead `` W `` · Mark in `` I `` · Mark out `` O `` · Razor tool `` C `` · Selection tool `` V ``

**DaVinci Resolve** (Resolve.exe; direct): Split clip at playhead `` Ctrl+B `` · Ripple delete `` Shift+Backspace `` · Previous edit point `` Up `` · Next edit point `` Down `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Play or stop `` Space `` · Play reverse `` J `` · Stop `` K `` · Play forward `` L `` · Mark in `` I `` · Mark out `` O `` · Add marker `` M ``

**CapCut** (CapCut.exe; direct): Split at playhead `` Ctrl+B `` · Delete clip `` Delete `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Export `` Ctrl+E `` · Zoom out timeline `` Ctrl+- `` · Zoom in timeline `` Ctrl+= `` · Play or pause `` Space `` · Delete left of playhead `` Q `` · Delete right of playhead `` W ``

**Audition** (Adobe Audition.exe; direct): Play or stop `` Space `` · Record `` Shift+Space `` · Split clip `` Ctrl+K `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Save `` Ctrl+S `` · Loop playback `` Ctrl+L `` · Zoom out `` - `` · Zoom in `` = `` · Add marker `` M `` · Time selection tool `` T `` · Razor tool `` R `` · Move tool `` V ``

**FL Studio** (FL64.exe; direct): Play or stop `` Space `` · Playlist `` F5 `` · Channel rack `` F6 `` · Piano roll `` F7 `` · Mixer `` F9 `` · Undo or redo last step `` Ctrl+Z `` · Step back in undo history `` Ctrl+Alt+Z `` · Save `` Ctrl+S `` · Export wave file `` Ctrl+R `` · Metronome `` Ctrl+M `` · Switch pattern or song mode `` L `` · Toggle recording `` R ``

**Ableton Live** (Ableton Live*.exe; direct): Play or stop `` Space `` · Arrangement record `` F9 `` · Session or Arrangement view `` Tab `` · Clip or device view `` Shift+Tab `` · Duplicate `` Ctrl+D `` · Split clip `` Ctrl+E `` · Loop selection `` Ctrl+L `` · Quantize `` Ctrl+U `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · New audio track `` Ctrl+T `` · New MIDI track `` Ctrl+Shift+T `` · Draw mode `` B ``

**OBS Studio** (obs64.exe; compose): Start or stop recording `` api:obs.ToggleRecord `` · Start or stop streaming `` api:obs.ToggleStream `` · Pause or resume recording `` api:obs.ToggleRecordPause `` · Mute or unmute the mic `` api:obs.ToggleInputMute `` · Previous scene `` api:obs.PreviousScene `` · Next scene `` api:obs.NextScene `` · Save replay buffer `` api:obs.SaveReplayBuffer `` · Virtual camera on or off `` api:obs.ToggleVirtualCam ``

**VLC** (vlc.exe; direct): Back 10 seconds `` Alt+Left `` · Play or pause `` Space `` · Forward 10 seconds `` Alt+Right `` · Full screen `` F `` · Cycle subtitle tracks `` V `` · Mute `` M `` · Volume down `` Ctrl+Down `` · Volume up `` Ctrl+Up `` · Slower `` [ `` · Faster `` ] `` · Next frame `` E `` · Take snapshot `` Shift+S ``

**mpv** (mpv.exe; direct): Back 5 seconds `` Left `` · Play or pause `` Space `` · Forward 5 seconds `` Right `` · Full screen `` F `` · Subtitles `` J `` · Mute `` M `` · Volume down `` 9 `` · Volume up `` 0 `` · Previous in the list `` Shift+, `` · Next in the list `` Shift+. `` · Slower `` [ `` · Faster `` ] `` · Take snapshot `` S ``

**MPC-HC** (mpc-hc64.exe, mpc-hc.exe; direct): Back `` Left `` · Play or pause `` Space `` · Forward `` Right `` · Full screen `` Alt+Enter `` · Subtitles `` W `` · Mute `` Ctrl+M `` · Volume down `` Down `` · Volume up `` Up `` · Previous in the list `` Ctrl+PageUp `` · Next in the list `` Ctrl+PageDown `` · Slower `` Ctrl+Down `` · Faster `` Ctrl+Up `` · Next frame `` Ctrl+Right `` · Take snapshot `` F5 ``

**Kodi** (kodi.exe; direct): Back 10 seconds `` Left `` · Play or pause `` Space `` · Forward 10 seconds `` Right `` · Full screen `` \ `` · Subtitles `` T `` · Mute `` F8 ``

**ZBrush** (ZBrush.exe; direct): Smaller brush `` [ `` · Bigger brush `` ] `` · Smooth brush while held `` hold:Shift `` · Mask while held `` hold:Ctrl `` · Subtract while held `` hold:Alt `` · Rotate the view `` drag:Right `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Subdivide `` Ctrl+D `` · Lower subdivision level `` Shift+D `` · Show polyframe `` Shift+F `` · Higher subdivision level `` D `` · Draw `` Q `` · Move gizmo `` W `` · Scale gizmo `` E `` · Rotate gizmo `` R `` · Symmetry `` X `` · Frame model `` F ``

**Blender** (blender.exe; direct): Rotate the view `` drag:Middle `` · Pan the view `` drag:Shift+Middle `` · Front view `` Num1 `` · Right view `` Num3 `` · Top view `` Num7 `` · Camera view `` Num0 `` · Frame selected `` NumDecimal `` · Toggle edit mode `` Tab `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Shift+Z `` · Add menu `` Shift+A `` · Duplicate `` Shift+D `` · Loop cut `` Ctrl+R `` · Bevel `` Ctrl+B `` · Menu search `` F3 `` · Render image `` F12 `` · Grab `` G `` · Rotate `` R `` · Scale `` S `` · Extrude `` E `` · Fill `` F `` · Delete `` X ``

**3ds Max** (3dsmax.exe; direct): Rotate the view `` drag:Alt+Middle `` · Pan the view `` drag:Middle `` · Maximize viewport `` Alt+W `` · Isolate selection `` Alt+Q `` · Wireframe `` F3 `` · Edged faces `` F4 `` · See-through `` Alt+X `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Clone `` Ctrl+V `` · Render `` Shift+Q `` · Move `` W `` · Rotate `` E `` · Scale `` R `` · Zoom extents `` Z `` · Perspective view `` P `` · Top view `` T `` · Front view `` F ``

**Maya** (maya.exe; direct): Tumble the view `` drag:Alt+Left `` · Track the view `` drag:Alt+Middle `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Duplicate `` Ctrl+D `` · Object or component mode `` F8 `` · Wireframe `` 4 `` · Smooth shaded `` 5 `` · Set keyframe `` S `` · Repeat last command `` G `` · Move `` W `` · Rotate `` E `` · Scale `` R `` · Frame selected `` F `` · Frame all `` A `` · Select `` Q ``

**Cinema 4D** (Cinema 4D.exe; direct): Orbit the view `` drag:Alt+Left `` · Pan the view `` drag:Alt+Middle `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Render view `` Ctrl+R `` · Render to Picture Viewer `` Shift+R `` · Commander `` Shift+C `` · Play forwards `` F8 `` · Record keyframe `` F9 `` · Make editable `` C `` · Move `` E `` · Rotate `` R `` · Scale `` T `` · Frame selected objects `` O ``

**Houdini** (houdini.exe, houdinifx.exe, houdinicore.exe; direct): Tumble the view `` drag:Alt+Left `` · Pan the view `` drag:Alt+Middle `` · Add node menu `` Tab `` · Play forwards `` Up `` · Previous frame `` Left `` · Next frame `` Right `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Save `` Ctrl+S `` · Translate `` T `` · Rotate `` R `` · Scale `` E `` · Select `` S ``

**Unreal Editor** (UnrealEditor.exe; direct): Orbit the view `` drag:Alt+Left `` · Play in editor `` Alt+P `` · Stop playing `` Esc `` · Content drawer `` Ctrl+Space `` · Snap to floor `` End `` · Save current `` Ctrl+S `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Duplicate `` Ctrl+D `` · Move `` W `` · Rotate `` E `` · Scale `` R `` · Focus selected `` F `` · Game view `` G ``

**Unity** (Unity.exe; direct): Orbit the Scene view `` drag:Alt+Left `` · Enter or exit Play mode `` Ctrl+P `` · Pause `` Ctrl+Shift+P `` · Step one frame `` Ctrl+Alt+P `` · Save `` Ctrl+S `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Duplicate `` Ctrl+D `` · Align with view `` Ctrl+Shift+F `` · Hand tool `` Q `` · Move `` W `` · Rotate `` E `` · Scale `` R `` · Frame selected `` F ``

**Substance Painter** (Adobe Substance 3D Painter.exe; direct): Rotate the view `` drag:Alt+Left `` · Smaller brush `` [ ``* · Bigger brush `` ] ``* · Undo `` Ctrl+Z ``* · Redo `` Ctrl+Y ``* · Center the mesh `` F ``* · Paint tool `` 1 ``* · Eraser `` 2 ``* · Projection `` 3 ``* · Polygon fill `` 4 ``* · Material view `` M ``* · Invert mask value `` X ``*

**Browser** (chrome.exe, msedge.exe, firefox.exe, brave.exe, zen.exe, librewolf.exe; compose): Back `` Alt+Left `` · Close tab `` Ctrl+W `` · New tab `` Ctrl+T `` · Reopen closed tab `` Ctrl+Shift+T `` · Previous tab `` Ctrl+Shift+Tab `` · Next tab `` Ctrl+Tab `` · Reload `` F5 `` · Address bar `` Ctrl+L `` · Forward `` Alt+Right `` · Full screen `` F11 `` · Find on page `` Ctrl+F `` · Zoom out `` Ctrl+- `` · Zoom in `` Ctrl+= `` · Reset zoom `` Ctrl+0 `` · Bookmark `` Ctrl+D `` · History `` Ctrl+H `` · Downloads `` Ctrl+J ``

**YouTube** (title " - YouTube"; direct; extends browser): Back 10 seconds `` J `` · Play or pause `` K `` · Forward 10 seconds `` L `` · Full screen `` F `` · Captions on or off `` C `` · Mute `` M `` · Volume down `` Down `` · Volume up `` Up `` · Previous video in a playlist `` Shift+P `` · Next video `` Shift+N `` · Slower `` Shift+, `` · Faster `` Shift+. `` · Theater mode `` T `` · Miniplayer `` I `` · Search box `` / `` · Jump to start `` 0 ``

**Netflix** (title " - Netflix"; direct; extends browser): Back 10 seconds `` Left `` · Play or pause `` Space `` · Forward 10 seconds `` Right `` · Full screen `` F `` · Mute `` M `` · Volume down `` Down `` · Volume up `` Up `` · Skip intro `` S ``

**Gmail** (title " - Gmail"; compose; extends browser): Send `` Ctrl+Enter `` · Compose `` C `` · Archive `` E `` · Reply `` R `` · Reply all `` A `` · Forward `` F `` · Delete `` Shift+3 `` · Mark unread `` Shift+U `` · Back to list `` U `` · Older conversation `` J `` · Newer conversation `` K `` · Undo last action `` Z `` · Search mail `` / ``

**Google Docs** (title " - Google Docs"; compose; extends browser): Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Voice typing `` Ctrl+Shift+S `` · Add comment `` Ctrl+Alt+M `` · Insert link `` Ctrl+K `` · Paste without formatting `` Ctrl+Shift+V `` · Find and replace `` Ctrl+H `` · Word count `` Ctrl+Shift+C `` · Heading 1 `` Ctrl+Alt+1 `` · Heading 2 `` Ctrl+Alt+2 `` · Bulleted list `` Ctrl+Shift+8 `` · Numbered list `` Ctrl+Shift+7 `` · Page break `` Ctrl+Enter ``

**Google Sheets** (title " - Google Sheets"; compose; extends browser): Edit cell `` F2 `` · Sum `` Alt+= `` · Absolute reference `` F4 `` · Previous sheet `` Alt+Up `` · Next sheet `` Alt+Down `` · Jump to edge of data `` Ctrl+Down `` · Jump to edge of data `` Ctrl+Right `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Insert date `` Ctrl+; `` · Find and replace `` Ctrl+H `` · Insert link `` Ctrl+K `` · Add comment `` Ctrl+Alt+M ``

**Desktop** (explorer.exe; compose): File Explorer `` Win+E `` · Search `` Win+S `` · Screen snip `` Win+Shift+S `` · Clipboard history `` Win+V `` · Settings `` Win+I `` · Run dialog `` Win+R `` · Task view `` Win+Tab `` · Show desktop `` Win+D ``

**File Explorer** (explorer.exe; compose): Up one folder `` Alt+Up `` · Back `` Alt+Left `` · Rename `` F2 `` · New folder `` Ctrl+Shift+N `` · Properties `` Alt+Enter `` · Copy as path `` Ctrl+Shift+C `` · New tab `` Ctrl+T `` · Address bar `` Ctrl+L `` · Search `` Ctrl+F `` · Refresh `` F5 ``

**Notepad** (notepad.exe; compose): Undo `` Ctrl+Z `` · Save `` Ctrl+S `` · Find `` Ctrl+F `` · Replace `` Ctrl+H `` · Select all `` Ctrl+A `` · New tab `` Ctrl+T ``

**PowerPoint** (POWERPNT.EXE; compose): Previous slide `` Left `` · Next slide `` Right `` · Start show from beginning `` F5 `` · Start show from current slide `` Shift+F5 `` · End show `` Esc `` · Laser pointer during show `` Ctrl+L `` · Pen during show `` Ctrl+P `` · New slide `` Ctrl+M `` · Duplicate `` Ctrl+D `` · Undo `` Ctrl+Z `` · Black screen `` B `` · White screen `` W ``

**Word** (WINWORD.EXE; compose): Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Save `` Ctrl+S `` · Find `` Ctrl+F `` · Replace `` Ctrl+H `` · Insert link `` Ctrl+K `` · Page break `` Ctrl+Enter `` · Spelling and grammar `` F7 `` · Print `` Ctrl+P `` · Bold `` Ctrl+B `` · Italic `` Ctrl+I `` · Underline `` Ctrl+U ``

**Excel** (EXCEL.EXE; compose): Edit cell `` F2 `` · AutoSum `` Alt+= `` · Absolute reference `` F4 `` · Previous sheet `` Ctrl+PageUp `` · Next sheet `` Ctrl+PageDown `` · Toggle filter `` Ctrl+Shift+L `` · Jump to edge of data `` Ctrl+Down `` · Jump to edge of data `` Ctrl+Right `` · New line inside a cell `` Alt+Enter `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y `` · Insert date `` Ctrl+; `` · Fill down `` Ctrl+D `` · Find `` Ctrl+F `` · Save `` Ctrl+S ``

**Outlook (classic)** (OUTLOOK.EXE; compose): Send `` Ctrl+Enter `` · Reply `` Ctrl+R `` · Reply all `` Ctrl+Shift+R `` · Forward `` Ctrl+F `` · New item `` Ctrl+N `` · Delete `` Delete `` · Mark unread `` Ctrl+U `` · Mark read `` Ctrl+Q `` · Mail `` Ctrl+1 `` · Calendar `` Ctrl+2 `` · Search `` Ctrl+E ``

**OneNote** (ONENOTE.EXE; compose): New page `` Ctrl+N `` · To-do tag `` Ctrl+1 `` · Search all notebooks `` Ctrl+E `` · Find on this page `` Ctrl+F `` · Insert date `` Alt+Shift+D `` · Highlight `` Ctrl+Shift+H `` · Insert link `` Ctrl+K `` · Undo `` Ctrl+Z `` · Redo `` Ctrl+Y ``

**Acrobat Reader** (Acrobat.exe, AcroRd32.exe; compose): Previous page `` Left `` · Next page `` Right `` · Zoom out `` Ctrl+- `` · Zoom in `` Ctrl+= `` · Fit page `` Ctrl+0 `` · Go to page `` Ctrl+Shift+N `` · Find `` Ctrl+F `` · Full screen `` Ctrl+L `` · Read mode `` Ctrl+H `` · Rotate view clockwise `` Ctrl+Shift+= `` · Print `` Ctrl+P `` · Save `` Ctrl+S ``

**Teams** (ms-teams.exe; compose): Mute or unmute `` Ctrl+Shift+M ``* · Camera on or off `` Ctrl+Shift+O ``* · Share tray `` Ctrl+Shift+E ``* · Raise or lower hand `` Ctrl+Shift+K ``* · Accept audio call `` Ctrl+Shift+S `` · Decline call `` Ctrl+Shift+D `` · Search `` Ctrl+E ``* · Leave call `` Ctrl+Shift+H ``*

**Zoom** (Zoom.exe; compose): Mute or unmute `` Alt+A ``* · Camera on or off `` Alt+V ``* · Start or stop screen share `` Alt+S `` · Raise or lower hand `` Alt+Y ``* · Chat panel `` Alt+H ``* · Participants panel `` Alt+U `` · Full screen `` Alt+F `` · Start or stop recording `` Alt+R `` · Leave or end meeting `` Alt+Q ``

**Discord** (Discord.exe; compose): Mute or unmute `` Ctrl+Shift+M `` · Deafen `` Ctrl+Shift+D `` · Quick switcher `` Ctrl+K `` · Previous channel `` Alt+Up `` · Next channel `` Alt+Down `` · Previous unread channel `` Alt+Shift+Up `` · Next unread channel `` Alt+Shift+Down `` · Mark channel as read `` Esc ``

**Slack** (slack.exe; compose): Jump to conversation `` Ctrl+K `` · All unreads `` Ctrl+Shift+A `` · New message `` Ctrl+N `` · Mute in huddle `` Ctrl+Shift+Space `` · Start or leave huddle `` Ctrl+Shift+H `` · Threads `` Ctrl+Shift+T `` · Previous conversation `` Alt+Up `` · Next conversation `` Alt+Down ``

**Spotify** (Spotify.exe; compose): Previous track `` MediaPrev `` · Play or pause `` MediaPlayPause `` · Next track `` MediaNext `` · Seek backward `` Shift+Left `` · Seek forward `` Shift+Right `` · Spotify volume down `` Ctrl+Down `` · Spotify volume up `` Ctrl+Up `` · Save to Liked Songs `` Alt+Shift+B `` · Shuffle `` Ctrl+S `` · Repeat `` Ctrl+R `` · Search `` Ctrl+K ``

**VS Code** (Code.exe; compose): Command palette `` Ctrl+Shift+P `` · Quick open `` Ctrl+P `` · Show or hide terminal `` Ctrl+` `` · Toggle line comment `` Ctrl+/ `` · Start debugging `` F5 `` · Stop debugging `` Shift+F5 `` · Search all files `` Ctrl+Shift+F `` · Move line up `` Alt+Up `` · Move line down `` Alt+Down `` · Format document `` Shift+Alt+F `` · Go to definition `` F12 `` · Rename symbol `` F2 `` · Show or hide sidebar `` Ctrl+B `` · Save `` Ctrl+S ``

**Visual Studio** (devenv.exe; compose): Start or continue debugging `` F5 `` · Start without debugging `` Ctrl+F5 `` · Stop debugging `` Shift+F5 `` · Build solution `` Ctrl+Shift+B `` · Toggle breakpoint `` F9 `` · Step over `` F10 `` · Step into `` F11 `` · Step out `` Shift+F11 `` · Feature search `` Ctrl+Q `` · Comment selection `` Ctrl+K Ctrl+C `` · Uncomment selection `` Ctrl+K Ctrl+U `` · Format document `` Ctrl+K Ctrl+D `` · Go to definition `` F12 `` · Rename `` Ctrl+R Ctrl+R ``

**Terminal** (WindowsTerminal.exe; compose): Interrupt `` Ctrl+C `` · Previous command `` Up `` · Autocomplete `` Tab `` · Search command history `` Ctrl+R `` · Clear screen `` Ctrl+L `` · New tab `` Ctrl+Shift+T `` · Copy `` Ctrl+Shift+C `` · Paste `` Ctrl+Shift+V `` · Find `` Ctrl+Shift+F `` · Split pane `` Alt+Shift+D `` · Close pane `` Ctrl+Shift+W ``

**Claude Code** (claude.exe, title "Claude Code"; compose; extends terminal): Interrupt Claude `` Esc `` · Cycle permission modes `` Shift+Tab `` · Rewind or clear input `` Esc Esc `` · Switch model `` Alt+P `` · Toggle extended thinking `` Alt+T `` · Transcript viewer `` Ctrl+O `` · Run in background `` Ctrl+B `` · Show task list `` Ctrl+T `` · Search prompt history `` Ctrl+R `` · Paste image from clipboard `` Alt+V `` · New line without sending `` Ctrl+J `` · Start a new conversation `` text:/clear `` · Summarise the conversation `` text:/compact `` · Resume a past conversation `` text:/resume ``

**T3 Code** (T3 Code.exe; compose): New thread `` Ctrl+Shift+O `` · Show or hide terminal `` Ctrl+J `` · Show or hide diff `` Ctrl+D `` · Command palette `` Ctrl+K `` · Open in editor `` Ctrl+O ``

**ChatGPT** (ChatGPT.exe, title "ChatGPT"; compose): New chat `` Ctrl+Shift+O `` · Copy last response `` Ctrl+Shift+C `` · Copy last code block `` Ctrl+Shift+; `` · Search chats `` Ctrl+K `` · Show or hide sidebar `` Ctrl+Shift+S `` · Focus the message box `` Shift+Esc `` · New line without sending `` Shift+Enter `` · Show all shortcuts `` Ctrl+/ ``
