# FACE-1: Face capture (your face drives the character, premium)

**Milestone:** launch (part of Avatar Studio, [AVA-1](AVA-1_avatar_studio_redesign.md))  ·  **State:** 🟢 engine built, PC-tested (every planted fault caught), and tried by the owner on the Note 9 with his face, 11-22 ("Done, all fine"); his find, the outline a quarter turn off, fixed in `b25adf9ce` and confirmed by him on the Note 9 ("Yes, it lines up")  ·  **Owner:** "face capture scout" session (Claude Opus 5.5, side session of the 11-22 Avatar lead)  ·  **Checked:** 2026-11-22 against `b25adf9ce`

## Why it matters (for the user)
Hold the phone up, make a face, and the character makes it too: a wink is a wink, a half smile is a half
smile, a raised eyebrow is one eyebrow. The owner's bar is an industry leader, not a tech demo. He believes
some of this was built and has never seen it run on his phone; this card says exactly what exists, what was
proven, and what is being built.

## Done when
- [x] Inventory of every piece of face capture in the repo, with where each is reached from (11-22, below).
- [x] What exists run on the Note 9 and recorded (11-22, below; the parts that need a face are owed).
- [x] A premium face engine with a clean seam for the phone room: continuous, two-sided expression; one-tap
      neutral; smoothing without jitter or lag; the face lost and found gracefully; a small private preview;
      recorded into a take in passes and editable afterwards. Tests shown failing on each fault first.
- [x] Proven on the Note 9 through a bench screen, with a real face (the owner, 11-22: "Done, all fine").
- [ ] The web pilot reads faces the same way (`al-face.js` built and checked equal to the phone, 11-22; the hook is the
      AVA-1 lead's).
- [x] STATE.md rows updated (11-22).

## Where it stands (11-22, inventory against `078fb8f43`)

**On the phone (Android).** All of it was built on 2026-07-11 and has not changed since (last face commit
`76d7e9385`). The test build on the Note 9 (11-20) carries it.

| Piece | What it does | State |
|---|---|---|
| MediaPipe Tasks Vision 0.10.26.1 (`app/build.gradle.kts`) | Google's face tracker library | ✅ built, in the app |
| `assets/mediapipe/face_landmarker.task`, 3.6 MB (3,758,596 bytes) | The face model (float16 v1): 478 face points, 52 expression values, head angles | ✅ ships in the app |
| `MediaPipeTrackingSource` (429 lines) | Front camera at 320x240 into the model on the processor (no graphics chip), capped at 15 frames a second (10 when the phone is very hot). Gives head turn, nod and tilt (full at 45°, 30°, 45°) and the 52 expression values raw (two renamed: blinkL, blinkR). Face lost: sends nothing, so the character freezes as it was. Face back after a second: smoothing snaps | ✅ built and reachable |
| `TrackingDriverBus`, `TrackingSource`, `TrackingFrame` | One tracker at a time; the screen pulls the newest values each frame | ✅ built, harness-tested (`TrackingCoreTest`) |
| `TrackingParamPipeline`, `DriverParamSmoother`, `OneEuroFilter` | Smooths every value with the same setting (1 Hz, 0.3); mouth from the mic level when there is no face | ✅ built; one setting for head, blinks and mouth alike, so blinks are softened |
| `LifeSignals` | Breathing, eye darts, uneven blinks when idle | ⚠️ built but **nothing reads its output**; and an automated colour sweep on 09-18 (`29a1f8b78`) replaced its random-number mask with a colour value (`Studio.alpha(Studio.INK, 0x7F)`), so its randomness is skewed (same fault in `SyntheticTrackingSource`) |
| `SpectralVisemeAnalyzer`, `MicVisemeSource`, `AudioLevelViseme` | Mouth shapes from the microphone | ✅ built (not face capture, but feeds the same mouth) |
| Calibration (a neutral face) | | ❌ missing on the phone |
| **What the camera actually moves** | `PuppetPoseResolver` reads only the drivers a rig names: the built-in rigs name `yaw` and `pitch` (a 3x3 head grid) and `angle` (limbs, which no tracker sends) | ⚠️ **only head turn and nod move a character.** Mouth, blinks, brows, eyes, tilt and smile are computed and reach nothing |
| Old Avatar Studio (`AvatarStudioActivity`), the 🎯 Track button | Track = face camera if allowed, else a fake moving source; the 3x3 grid dot follows head turn | ✅ reachable: lobby, Avatar room, Open (also Library, Studio, Joybot) |
| Studio: "Record" chip on an avatar item (`FaditorEditorActivity.togglePerformanceRecording`) | Records the face into the item's take while the video plays; one Undo swaps whole takes | ✅ reachable from Studio's sprite drawer; **one take replaces the last, no passes, no editing afterwards** |
| Studio: "From video" chip (`VideoFaceSweeper`) | Reads a face out of a clip already in the project into the take | ✅ reachable; device-smoked 07-11 on a clip with no face only |
| Screen recorder's webcam bubble (`FloatingWebcamService`) | The bubble's avatar button swaps your camera picture for a saved avatar that follows your face | ✅ reachable from the screen recorder; needs a saved avatar (the Note 9's list is empty) |
| Messages shown | "Face model failed to load — avatar won't track", "Camera unavailable for face tracking" | ⚠️ technical words shown to the user (house rule: never) |
| A preview of what the camera sees | | ❌ none (the bubble hides the picture on purpose) |

**In the web pilot** (`tools/avatarlab/al-inputs.js`, `camStart` and `watch`, last changed 11-21):

| Piece | State |
|---|---|
| Camera at 320x240, MediaPipe tasks-vision 0.10.14 from a public CDN, model from Google, graphics chip, about 20 reads a second | ✅ works on the PC's local page only; the Face chip is hidden in the published artifact (`hosted`) |
| Head turn, nod, tilt; the first face seen is "straight ahead" (head only) | ✅ |
| Mouth = jaw × 1.8; a smile only picks the "Ee" mouth | ✅ |
| Blinks: **on or off** at half closed (no half blink, no slow lid) | ⚠️ |
| Brows: **one value for both** (no single raised brow) | ⚠️ |
| Eyes: from the left eye only | ⚠️ |
| Lids: relaxed, cheery and lid tilt from blink, squint and brow | ✅ |
| Face lost: holds the last values | ⚠️ freezes |
| Two modes: only while Talk is held, or always | ✅ |
| Takes: recorded in passes by lane (Head, Mouth, Mood, Blink) with a quarter-second hand-over | ✅ the model the phone should follow |

## Proven on the Note 9 (11-22, the 11-20 test build, no install)
Evidence: [tasks/screens/FACE-1_20261122/](../screens/FACE-1_20261122/) (`old_*.jpg`, `old_track_run_note9.csv`).

| Check | Result |
|---|---|
| Reach it | ✅ Lobby, Avatar room, Open: the old studio opens on the test character "Avatar" (project "Restore video test", no parts) |
| Camera opens | ✅ Track: the phone reports the app holding camera 1 (front); hint "Tracking (face): move your head — the rig follows" |
| Model loads | ✅ Three models load on the processor (XNNPACK) in about 50 ms |
| Cost, no face in view, 3¾ minutes | App about 55% of one processor core (3% idle). Battery 33.7 → 33.8 °C, skin 33.3 → 33.6 °C, thermal status 0 (no throttling). Plugged into USB, so battery drain could not be read |
| Camera let go | ✅ Home: no camera client, app back to 3% |
| A face drives a character | ❓ **not checked**: no face was in front of the phone, and the test character has no art |
| Frame rate, face-to-puppet delay, low light, glasses, turned face, lost and found | ❓ not checked: each needs a face. The code has no frame-rate or delay readout, so even with a face nothing would show them |

## Built (11-22): the premium face engine
All in `app/src/main/java/com/fadcam/ui/faditor/avatar/face/`, small single-purpose files; the old pieces are reused, not
replaced (the same tracker, bus, pipeline, One-Euro filter, life signals and take format).

| Piece | What the user gets |
|---|---|
| `FaceSignals` | One vocabulary with the web pilot. Head: turnX, turnY, roll (and the old yaw, pitch, now calibrated). Eyes: lookX, lookY from both eyes; blinkL, blinkR; squintL/R; wideL/R. Brows: browL, browR, browInner. **Jaw apart from lips** (the owner's 11-22 question): jaw, jawX (sideways), jawFwd; mouth = the lips' opening (jaw less lips held shut); lipUpL/R (upper lip lifted on one side), lipDownL/R; smileL/R, frownL/R; pucker, funnel, mouthWide, press, mouthX (the mouth slid sideways), cheekPuff, sneer; the pilot's lidUp, lidLow, lidTilt. **Lean** (a bust): leanX, leanY, near. A sheet mouth's shape (vis) and how much the live face drives (face). Lanes: head, mouth, mood, blink, lean |
| `FaceMapper` | Two sides stay two sides; continuous blinks with a firm end; the false half-blink of looking down at a phone taken out; eyes that the tracker reads a little unevenly blink together while a real wink stays a wink; moves like your reflection, Mirror turns it round |
| `FaceCalibration` | **One-tap neutral** (a still half-second; a resting frown, squint or a low-held phone become zero, a full expression still reaches its end); the first one is automatic. A **direction check** (turn right, look down, tilt right, lean right, close your right eye) settles which way is which on each phone: nobody had ever checked the old code or the pilot against a real face |
| `FaceStage` | **Lost and found**: the last face holds a third of a second (a flicker is not a loss), then eases to a relaxed rest over 0.8 s while the idle life keeps blinking; a returning face crosses over in 0.3 s instead of jumping; eyes keep their gaze through a blink; a sheet mouth changes shape only when the new shape holds two frames; before the first neutral the character waits at rest |
| Smoothing (`DriverParamSmoother` with a per-name tuner) | Each signal at its own speed: blinks barely smoothed (a blink lands in one tracker frame; the old single setting softened it to half), the head smoothed most while still (7% of the raw jitter left) and opened up as it moves |
| `FaceFollower` | **No stair steps, no lag**: the tracker gives about 15 faces a second, the screen draws 60; this follows each signal along its own motion (critically damped, predicts one frame ahead), off by at most 0.02 of a full head turn on a moving head; a head that stops runs past by about 0.06 and settles |
| `FacePass` | **Recorded in passes** like every other channel: a pass writes only its lanes, hands back over a quarter second, everything else identical sample for sample; **editable afterwards** by lane: clear, stronger or softer, smoother, earlier or later |
| `FaceCapture` | The one object a room uses (below) |
| `FacePreviewView` | A small preview of what the camera sees, mirrored like a mirror, never stored or recorded; tap for the outline only (eyes, brows, lips, the face's edge, no picture); cyan while a face is found; a dot while the camera is on |
| `FaceBenchActivity` + `FaceBenchFace` | The bench: a test face showing every signal (the owner's mouth idea built in: lower teeth on the jaw, upper teeth on the head, both seen only through the lips' opening, which slides with the mouth), the preview, Neutral, Directions, Mirror, Graphics chip, Picture, Record by lane, Play, Undo, hold a lane to edit it, and a status line: faces a second, delay from the camera to the character, the model's time, the phone's temperature (also logged once a second under `FaceBench`). Reached from the old Avatar Studio's new **🙂 Face test** button, beside Track |

Also changed: `MediaPipeTrackingSource` sends the raw face (all 52 values by their own names, head degrees, the face's
place in the picture), a frame for "no face" (it used to send nothing, so characters froze), the camera's capture time,
the preview, an optional graphics-chip model with the processor as fallback, and plain-words messages. The bus keeps
one face stage across mounts and measures faces a second and delay. `LifeSignals` and `SyntheticTrackingSource`: the
random mask the 09-18 colour sweep broke is restored to `0x7FFFFFFF`. Every host of the bus (the old studio's Track,
Studio's Record, the webcam bubble) gets the neutral, the smoothing and lost-and-found without a change of its own.

**Tests** (`bash tools/jvm-harness/run-face.sh`): 50 checks, each named for what the owner would see, plus the
phone/pilot parity (6,336 values over 54 faces and a 90-frame lost-and-found run agree within 0.0001).
`run-face.sh --proof` plants 31 faults (28 in the phone engine and the take, 3 in the pilot's file) and all 31
are caught (11-22). The older suites still pass: TrackingCore 18, OneEuro 6, ParamTrack 25, ReplayMapping 19,
LifeMath 16. The tests found one real fault in this work before it shipped: the fill-in trailed a moving head by 0.10 of
a full turn (it measured against the wrong moment); now 0.02.

## Proven on the Note 9: the bench (11-22, cloud builds `6f3aa52e0` and `48c739e06`, installed over the test build, no uninstall)
Evidence: `tasks/screens/FACE-1_20261122/new_*.jpg` (the preview corner is blacked out in any shot where the picture
was on) and `new_bench_run_note9.csv`. No face was in front of the phone for any of this.

| Check | Result |
|---|---|
| Reach it | ✅ Lobby, the library card "Avatar", the old studio; 🙂 Face test sits beside 🎯 Track and opens the bench |
| Camera | ✅ opens on entering (the phone reports the app holding the front camera); let go on Home (0 clients, app back to 3% of a core) |
| Status line | ✅ "Looking for your face · 12 a second · 104 ms behind you · model 22 ms · phone 31.4 °C · processor" |
| Faces a second | ✅ 12 to 14 (the tracker's cap is 15) |
| Camera to character | ✅ about 100 ms (99 to 111) on the processor, 97 to 100 on the graphics chip: most of it is the camera itself, before the model sees the picture. With a face the model does more work, so expect a little more |
| Graphics chip | ✅ starts on the Note 9 (about 2 s to load), the model's time per frame 22 → 16 ms (no face: only the "find a face" step) |
| Picture / outline only | ✅ one tap; outline only shows no picture at all, just the frame and the pink camera dot |
| Record, Play, Undo, edit a lane | ✅ "Take: 4.7 s. Play it, or record another pass"; holding a lane opens Clear / stronger / softer / earlier / later; Undo takes it back |
| Directions with no face | ✅ "1 of 5: Turn your head to your right", then honestly "No face seen, so nothing changed" (it would have said "set") |
| Old Track still works | ✅ the old studio's Track on the new pipeline: camera on, "Tracking (face)", no crash |
| Heat, 4 minutes | Battery 31.4 → 32.5 °C, skin 32.0 → 33.4 °C, thermal status 0 (no throttling). Plugged into USB, so battery drain could not be read |
| Cost | About 80 to 85% of one core, on the bench and on the old Track alike (final build `48c739e06`, `new_bench_run2_final_build.csv`, `new_old_track_run_final_build.csv`). Split by thread: the camera and the model about the same as before (the old build measured 55% in all), and drawing the screen about a third of a core, because a face that is not there now eases to rest and keeps blinking, so the character animates continuously instead of standing frozen. Cutting the bench's status text to four times a second changed nothing measurable |
| Crashes | ✅ none logged |
| **A face drives the test face** | ❓ **not checked: needs a person in front of the Note 9** (every expression, lost and found, low light, glasses, a turned face, the directions, and whether the outline lines up with the picture) |

## The owner's own test (11-22, the Note 9, guided)
- **His verdict:** "Done, all fine" after the guided test (expressions, head, lean, covering the camera, Directions).
- **Low light** (his own check, 11-22): "I tried it in low light and it still worked on my Note 9 front camera, which is
  pretty old." Glasses: not tried.
- **His find:** "the wireframe face in the preview is rotated 90 degrees clockwise, so it's not actually matching up
  with my face" (the picture itself was right). Cause: the face model reads the face upright but returns its 478 points
  in the camera's sideways frame; the picture was turned and the points were not. The same fault made lean (where
  the face sits in the picture) sideways. **Fixed in `b25adf9ce`** (`FaceFrame` turns every point as the picture turns;
  a neutral saved before it is re-taken by itself, directions kept; a check and a planted fault for each). **He checked it on the Note 9: "Yes, it lines up."** On the way, the
  phone stopped answering over USB after he re-plugged it: PdaNet (a tethering program on the PC, idle, internet on
  Wi-Fi) had taken the phone's debugging link; closing it, with his OK, freed it at once. After the install the old
  neutral was set aside and a new one taken by itself within a second; with his face in view the bench read about 14
  faces a second, 85 to 120 ms from camera to character, the model 26 to 45 ms per face on the graphics chip.
- **His question, how many points:** 478 (468 on the face, 10 for the irises), plus 52 expression values and the head's
  angle. The preview's outline draws about 130 of them (edge, eyes, brows, lips).

## The owner's ideas (11-22), for the Avatar room
1. **Face pins**: tap a point on a face map, then tap the place on the character where that pin should live (a mouth
   corner on the face drives the mouth corner of the drawing); the face map shows how many pins are live. Quick and
   painless. Engine side owed: the chosen points' movement from neutral, measured in the head's own frame (so turning
   the head does not drag every pin), as signals the take records in their own lane. A short named list first (each
   mouth corner, the lips' middles and sides, each lid, each brow's inner, middle and outer, the nostrils, the cheeks,
   the chin), all 478 on request.
2. **A strength slider on each pin** (a multiplier on its range).
3. **Any face signal drives any property**, e.g. eyes wide makes a fire emitter throw more fire. The pilot already has
   links (a signal drives a property by an amount; `al-model.js`, the "links" on the cards); adding the camera's new
   signals to that list makes this work without a new system. **The fire is TextLab's** (the owner, 11-22: "Text Lab
   already made super realistic fire that catches letters on fire"): the looks `blaze`, `spirit-flame` and `toon-fire`
   on the fire simulation `app/src/main/assets/textlab/shaders/fire_step.frag` and `fire_draw.frag` (web: `tools/textlab-web`).
   The face signal drives its strength; no new emitter is built.

## Face pins (11-22, built in the web pilot; the owner: "build it here")
Ideas 1 and 2 above, built where Avatar Studio is designed (the web pilot), with the matching engine on the phone.

| | What | State |
|---|---|---|
| ✅ | **Face points** (`FacePoints.java`, the same in `al-face.js`): any of the 478 points as a signal, its movement from your neutral face in the head's own frame. The head's frame is fitted each frame to 23 points that do not move with expression (Horn's method), so turning, nodding, tilting, moving and coming closer move no pin; a smile moves the mouth-corner pin. The neutral keeps where every point rests | built; PC checks + planted faults; phone and pilot agree (8,312 values) |
| ✅ | **The setup** (`tools/avatarlab/al-facepins.js`): Perform, **Face pins** (shown while Face is on, or once there are face pins). Your face map is made from **your own neutral face**, drawn like a mirror; tap a named point (mouth corners, lips, lids, brows, nostrils, nose tip, cheeks, chin, jaw corners) or turn on "All 478 points", then tap the character where it should pull. It pins to the nearest pin of that part, or makes one there. A banner says what to do, with Cancel | built, checked in the browser on Topps |
| ✅ | **Strength slider on each pin** (0 to 4×; 1 = as it moved) and a live count ("2 face pins live"); remove a pin; one Undo step each | built |
| ✅ | **How it moves the drawing**: a face pin is two of the part's own *shapes* (across, up and down), each driven by the point's signal, so it adds on top of whatever else moves the pin (the head's own turn, other shapes); the part's card says "N face pins move this part" and keeps their shapes out of its list | built |
| ✅ | **Recorded**: the point signals ride the take's channels, so a pass records them and a replay plays them with the camera off ("Buttons, wind, pins" on the strip) | built |
| ✅ | **The pilot's face camera now reads faces the phone's way** (`al-face.js` hooked into `al-inputs.js`: neutral, continuous two-sided blinks and brows, lost and found); "Re-centre" takes a new neutral | built |
| ✅ | **Break test** `al-breaktest-facepins.js`: 12 checks pass on Topps; all 7 planted faults caught (`AL.breakTest.facepins.proof()`) | browser, not phone |
| ✅ | **Phone half compiles** (cloud build of `6d724a8c2`) and the pilot's own suites still pass with face pins in: the body test 184 cases, fit and reshape, stages, scenes | 11-22 |
| ❓ | **On the Note 9 with the owner's face** (the pilot open there in Chrome, 11-22) | his try owed |

Pilot files touched (announced to the lead, claimed on the BOARD): new `al-face.js` and `al-facepins.js`; one line each in
`al-inputs.js` (`P.watch`, `P.step`, the take channels and owners), `al-solve.js` (face points ride a mirrored or
flipped character, as `S.pin` does), `al-perform.js` (the chip; Re-centre takes a neutral), `al-cards.js` (a face pin's
shapes are not listed as plain shapes) and `index.html` (two script tags).

**Phone half:** `FaceCapture.watchPoints(int[])` puts the chosen points out as `pt.<i>.x` / `pt.<i>.y` in `sample()`
(the tracker now carries all 478 points upright; the neutral keeps their rest). The phone room binds them the same way:
two shapes on the part, or its own pin offsets.

## The owner's first try of face pins (11-22, the pilot in Chrome on the Note 9) and what changed
His words, in short: turning right made Topps turn to *his* right ("technically correct", but people expect a mirror:
mirror by default, with a way back); looking up made Topps look down and the other way round; he "couldn't really see
how face pins worked"; face pins belong in setting up too, not only Perform; he "couldn't figure out how to remove a pin".
His design for the picker: a Live mode showing the camera with the pins on his face, and Pick freezing that moment with
his face underneath, with a way back to the plain map.

| | Change (landed as `93c166292`) | Checked |
|---|---|---|
| ✅ | Turning mirrors you by default; up and down the right way round (the pilot's head angles in the engine's directions). A **Mirror** tick box, on by default and kept on the device, replaces "Swap sides" | his look owed |
| ✅ | **Check directions** in Perform: five short moves (turn right, look down, tilt right, lean right, close your right eye), each read by itself, the answers kept | in code; his look owed |
| ✅ | Face pins: **Pick \| Live** switch. Live shows the camera picture (mirrored like a mirror) with the points riding on your face; back to Pick **freezes that moment**, your face under its points, to tap one; **Plain map** drops the picture. The picture lives only on this screen, in memory | stand-in picture in the browser, no errors |
| ✅ | The face camera can be turned on from the Face pins screen | browser |
| ✅ | Tap a pinned (cyan) point: its pins, each with Strength and a labelled **Remove**; pins start at 2x (at 1x the pull was hard to see) | browser, phone size |
| ✅ | Face pins in **Set up**: the head's card has "Your face", a drawing's card has it beside Shapes | browser |
| ✅ | Phone: his Directions answers on the Note 9 (roll the other way; the model names sides the person's own way) are now the defaults, so a phone needs no check; a neutral saved before is re-taken (calibration version 3) | PC checks; cloud build |
| ✅ | **Found and fixed before it reached him:** the face's points were stored under the tracker's own name and would have stopped the camera after one frame. The face-pins break test now feeds its made-up face through the pilot's real camera code, and plants that fault (8 of 8 caught) | browser |

## Round 2 on the Note 9 (11-22, the pilot in Chrome): the owner's tests and what changed
Two guided tests on his own face, read from the page over USB (numbers only; no picture kept): 13 held moves (turn, look
up and down, tilt, one eye, one brow, half smile, mouth wide, lean, cover the camera), then an eye test with a beep per
step (eyes shut, blinks, a wink each side, "ahh", a smile, a half smile), every camera frame (about 15 a second) with the
tracker's own values beside the lids' gap measured on the face's points.

| | What he saw or the numbers showed | What changed | Checked |
|---|---|---|---|
| ✅ | **Tilt ran against turning:** Mirror on, turning right was right but tilting was reversed; Mirror off, the other way round | The pilot's tilt now reads the same way round as the phone's (whose direction check he did on the bench) | **Owner: "Tilt is correct. Head turn is correct."** |
| ✅ | **Blinks barely registered** ("the default Google face mask ... would move correctly with my face", the character's did not). Eyes held shut: the lids' gap closed about 90%, the character's eyes a third to half. A quick blink: the gap about 70%, the eyes about 30%. The tracker's own blink value stops near 0.66 with his eyes shut and its "looking down" rises with them, which the old curve took off again | The eyes now read **the lids' gap on the face's points** against his neutral, on the phone and in the pilot alike; the tracker's blink value only when there are no points. A neutral saved before is taken again by itself at the next still half-second (direction answers kept) | PC: his own frames give shut 1.0, a quick blink and a wink above 0.85, a smile and looking down 0. **Owner: "blinks look good now. winks work too now."** |
| ✅ | Winks land on the right side (the gap and the tracker agree on which eye) | the same change: a wink now closes all the way | PC |
| 🟡 | **A half smile** reads on both corners almost alike: the tracker's own limit | none yet. A face pin on one mouth corner gives a one-sided smile now; reading the corners on the points (as the lids now are) would fix it in the engine | numbers |
| ✅ | "Ahh" opens the mouth with no smile; a closed smile reads clearly | none needed (the first test's smile with the mouth wide was most likely a grin) | numbers |
| ✅ | Covering the camera: the face eased away and came back | none needed | numbers |

Tests: 10 new lid checks in `FaceEngineTest` on his own frames, written first: 7 failed before the change; the other
three guard that a smile or looking down is no blink and that a wink lands on its own eye (each caught by its plant);
the phone/pilot comparison now runs his eye-test frames too (11,832 values agree), 8 new planted faults (44 of 44 caught
in all); the pilot's face-pins break test still 12 checks, 8 of 8 plants caught.

Ideas he gave while testing: **shoulder shrugs** (Google's separate body tracker: now its own job, [SHRUG-1](SHRUG-1_shoulder_shrugs.md)) and
**walking by your face** like Adobe Character Animator: face left or right of the camera walks the character, closer
walks it toward the camera and further steps it back, scaling as it goes, and a plain closer/further switch, all as tick
boxes in a Perform drawer, nice both on the plain stage and in a scene. Sent to the walk-stage session (the pilot's
`leanX`, `leanY`, `near` already exist; walking toward and away from the camera does not yet).

## Face pins where you build, tried as you place them (11-22, round 3)
The owner, after round 2 worked: face pins are "better, more useful in motion. Or somewhere where it's zoomed in on the
parts"; "It needs to be something where I can quickly test it"; "I might want to put a pin on my face in any part of the
character ... puffing out my cheek to puff out an animal's stomach."

| | Change | Checked |
|---|---|---|
| ✅ | **Your face** section, with Face pins, on the head's card, the body's card and any drawing's card (not an arm or a leg), in Set up and in Motion; Perform keeps its chip | break test 9 |
| ✅ | Opening Face pins turns the camera on (Set up, Arrange and Motion turn it off) | browser |
| ✅ | Placing: the first tap on the character zooms in on that spot, the second places the pin exactly | break test 10 |
| ✅ | Tried at once: still zoomed in, the spot follows your face, even in Set up (the face drives the pins while trying; a part held in its reshape is let go meanwhile), with Strength, Remove and Done; Done goes back to the view you had | break test 11 |
| ✅ | Your expressions for any part, in Links and Shapes: cheeks puffed out, smile, jaw dropping, mouth stretched wide, lips puckered, eyes wide, eyes squinting, brows raised, frown, sneer (`face.*`, recorded in takes with the face pins) | break test 12 (a link moves the head 24 px with a cheek puff) |

Checks 9 to 12 written first and seen failing on the old code (5 of 18 failed); now 18 of 18, 12 of 12 planted faults
caught; the pilot's other suites pass with it (body 184, fit and reshape, head turn, stage, walk, draw order, scene,
walk across the stage, walk with your face). His look owed.

## The Face pins screen, from his own mockup (11-22, round 4)
He found round 3 "terribly thought out": "I can't see what I'm doing. It says 2 face pins. I don't see where the pins
are. I can't drag and move the pins. I should be able to toggle whether the camera is affecting it." His design: your
face and the character side by side, each zoomable, "tap to select the pin, tap on the other region to place. Tap, tap,
tap, tap, back and forth", "I might be fixing dozens of pinpoints". A clickable mockup on his Note 9 (scratchpad, not in
the repo); his verdict: **"Build it like this."**

| | Built | Checked |
|---|---|---|
| ✅ | Face pins is one screen you stay in: the character on the real stage (only face pins shown there, Set up's own pins hidden), your face filling the panel (the panel's tabs hidden until Done) | browser at phone size; on his Note 9 |
| ✅ | Tap a point of your face, tap the character: a pin, numbered and coloured the same on both; again and again (no tap-to-zoom: pinch, as he asked) | break test 10 |
| ✅ | Tap a pin on the character to pick it; drag it to move where it pulls (on whatever part is under it), keeping its number and strength, one undo step | break test 10 |
| ✅ | Follow my face: on, your face drives the character and its pins, even in Set up; off, everything holds still while you place and drag | break test 11 |
| ✅ | A row per pin: where it comes from, what it pulls, Strength, Remove; Done goes back to the card you came from | break test 11 |
| ✅ | Each half pinches and pans on its own; the face has Pick / Live, Plain map, All points, Fit | browser |

Checks 10 and 11 rewritten first (they failed on round 3's code); 19 of 19 now, 14 of 14 planted faults caught (new:
noplace, nomarkers, nodrag, nofollow); every other pilot suite passes with it. His look owed. Next (his idea, phase 2):
a face template laid over the character's face, its key points dragged onto the features, every pin made at once.

## Round 5: his first use of the real screen (11-22) and what was wrong
He tapped a point, then Topps: the pin showed "about 5 millimeters north" of his finger; dragging it did nothing; zooming
made the pins drift against Topps; Live showed "a weird picture", "not like the camera was on". He wants "place, test,
place, test": put a pin down, press a button, move his face, adjust on the fly or stop.

Measured on his Note 9 over the debugging link (numbers only, no picture kept):

| | Fault | Cause | Fix | Check |
|---|---|---|---|---|
| ✅ | Pins drawn 46 points above the finger (his "5 mm north"), drifting on zoom | the pins' layer was placed against the page, not the stage, and the top bar is 46 points tall (my PC checks compared numbers, not what is drawn) | the layer lives inside the stage | 10 (now measures the drawn pins) |
| ✅ | Dragging a pin did nothing | the finger went down on the pin as drawn, 46 points from where it was | as above; the finger grabs the pin as drawn, a fingertip's reach | 10 (drags from the drawn pin) |
| ✅ | On a reshaped part (Topps's body) the pin was off again | the pin was drawn where the part rests, before its reshape | drawn where the solver draws it, every shape the part wears (`al-solve.js` hands out where each pin is drawn) | 13 (new) |
| ✅ | Live showed a frozen, stale picture; nothing followed | Chrome paused the camera's picture while the page was in the background and nothing started it again (camera on, picture paused); the camera was also left on talk-only | the pilot starts a paused camera again (`al-inputs.js`); Test makes the camera follow always | 14 (new) |
| ✅ | No quick way to try a pin | Follow my face was a small tick box | a **Test** button beside Pick/Live; it shows your face live and the character follows; **Stop** holds still to place; dragging still works while testing; the hint says what to do next | 11 |

The new checks were run on round 4's code first: 7 failed, each for the reason he saw (46 points off; the drag missed;
no Test; 67 points off on a reshaped part; the camera never started again). 23 of 23 now, 18 of 18 planted faults caught
(new: nolayer, noreshape, noresume, notest). Limit: dragging a pin while testing places it against your face as it is at
that moment (a held neutral face is exact).

## Round 6: the head bends as one piece (11-22, his idea), and the All pins dial
On Topps (a head of 7 painted angles, 15 to 19 slices each) his 45 quick pins sat on 8 different slices; each slice bent by
its own pins, so with Test "all the pieces are free-floating and warped, sliding in unpredictable ways"; a slice with one pin
slid as a block. His idea: "treating the whole head as one piece, and having that pass be after all the other passes". He also
asked for "a global multiplier dial for all the points" (every pin then started at 2x).

| | Built | Check |
|---|---|---|
| ✅ | A face pin tapped on any slice of a head goes on that head's whole drawing (the angle of a turning head; else the head), and bends it LAST, as one sheet, after every slice's own moves and shapes (`al-solve.js`: `mesh.last`, the post pass) | 15 |
| ✅ | The sheet is held still at its edges (a close ring of still points just outside its outline), so the face bends and the frill and outline stay | 15 |
| ✅ | **All pins** dial above your face: every pin at once (0 to 3x); each pin keeps its own strength on top. New pins start at 1x | 16 |
| ✅ | **Make one piece**: pins still on single slices (his 45) move onto the whole head where they show, one undo step | 17 |
| ✅ | **Head bends as one piece** tick box (on); off keeps the old way (a pin bends its slice only), for single parts | 17 |

Checks 15 to 17 failed first on round 5's code (a pin on the Face slice moved that one slice only; no dial; no Make one
piece). 27 of 27 now, 22 planted faults caught (new: nosheet, nohold, nogain, noconvert). Cost on the Note 9 (a copy of
Topps, 45 pins bending): the bend is worked out once a frame on a lattice over the head that every slice reads (it cannot
tear between slices), with a close falloff and no power function: 26 ms a frame done per point, now 5.4 ms (1.3 at rest);
his own 45 pins on single slices cost 4 ms. Open: pins live on one angle (his
Frontal); the other angles and the in-betweens are the face mask's job (mockup next), and expression poses after it.

## The Face chip starts in "always" (11-22)
The owner: "I turned the camera on, but it's not responsive until I actually do a hold to talk." The chip's first tap
started "while talking". Now the first tap drives the character at once ("Face is on: the character moves with you"),
the second is "only while Talk is held", the third off. Checked in the browser.

## For walking with your face (11-22, from his numbers)
The walk-stage session's "Walk with your face" reads `leanX` and `near`. His first test showed both reacting to head pose:
`near` (the outline's width) moved -0.37 to +0.54 with a nod or a tilt, as much as coming closer; `leanX` moved +0.38
with a tilt against +0.27 for his lean. Now `near` is the face's 3D size (the steady points' spread, `FacePoints.spread`):
a 25° turn with a 15° nod and a 20° tilt reads under 0.05, 20% closer +0.5. The tilt's sideways swing about the neck
(0.95 face widths times the sine of the tilt, from his tilt) is taken out of `leanX`: his 15° tilt reads under 0.05, the
same move with the head upright +0.37. A saved neutral without the 3D size is taken again by itself. Checks written
first, planted faults caught, phone and pilot agree. Not yet seen on his face.

## The seam: what the phone room must call
```
onCreate      FaceCapture face = new FaceCapture(this);
              face.setPreview(previewView, /*picture*/ true);       // FacePreviewView; false = outline only
onResume      if (face.hasCameraPermission()) face.start();          // else ask for CAMERA, then start()
              previewView.setCameraOn(face.isRunning());
every frame   Map<String, Float> s = face.sample(System.nanoTime()); // FaceSignals names; drives the solver
onPause       face.stop();                                           // the camera is let go with the room
Neutral       face.setNeutral();                                     // status().capturingNeutral, neutralProgress
Directions    face.checkDirection(FaceCalibration.DirectionCheck.YAW / PITCH / ROLL / LEAN / EYE);
              face.lastDirectionCheck()                              // answer() != 0 when settled; saved for next time
Settings      FaceTuning t = face.tuning(); t.mirror, t.head, t.eyes, t.brows, t.mouth (0..2), t.blinkSync;
              face.setTuning(t);                                     // saved as small JSON
Graphics chip face.setUseGpu(true) (next start); status().onGraphicsChip says where it really ran
Status        face.status(): state OFF / NEEDS_PERMISSION / STARTING / LOOKING / TRACKING, presence, rate,
              delayMs, modelMs                                       // the room says these in its own words
Recording     FacePass pass = new FacePass(take, lanes);            // lanes from FaceSignals.LANES
              pass.add(ms, s) each frame; take = pass.finish();      // one Undo = put the old take back
Editing       FacePass.clearLane / scaleLane / smoothLane / shiftLane(take, lane, ...)
```
The take is the existing `AvatarParamTrack`, so a take recorded in the room plays in Studio through `AvatarItemPuppet`
like any other. The room's solver (the port of the pilot's `al-solve.js`) reads the same names the pilot reads.

**The web pilot:** `tools/avatarlab/al-face.js` (new; `al-inputs.js` untouched). The hook for the AVA-1 lead, written
at the top of that file: add `<script src="al-face.js"></script>` before `al-inputs.js` in `index.html`, and in
`al-inputs.js` `P.watch` replace everything after `catch (e) { return; }` with
`c.face = AL.face.pilotFace(r, c, now / 1000);` (optional second line for two-sided brows in `P.step`).
`AL.face.neutral(cam)` is the one-tap neutral there.

## His face take (11-27): every move through the pilot and the phone

He recorded a 45.6 s take on the Note 9 for testing (the video stays on the PC, git-ignored, never sent anywhere). It ran
through the pilot's own tracker frame by frame (15 a second, off-screen Edge, numbers only) and on into Topps, Mirror on (the
default). The numbers are kept as [`tasks/avatar/golden/face-take-20261127.track.json`](../avatar/golden/face-take-20261127.track.json)
(the raw face and 58 face points a frame, no picture) and are now the fixture for the phone room's tests. The recording is not
mirrored: his right turn, right eye and left lean come first in the numbers, as in his words.

| | His move (his words) | What Topps did before | After |
|---|---|---|---|
| ✅ | Look to the right (2.0-3.1 s, 55 degrees) | turned to the screen's right like his reflection, **and walked 95 to the right** (the turn swings the face sideways about the neck, read as a lean) | turns, no walk (0) |
| ✅ | Look to the left (9.6-10.6 s, 53 degrees) | turned to the screen's left, walked 11 | turns, no walk (0) |
| ✅ | Head to the right, later tilt to the left | tilts with him (0.59, -0.38) | the same |
| ✅ | Right eye, then left eye | each on its own, on the reflection's side; winking his left he half-shut his right too, and Topps shows that | the same |
| ✅ | Lean to the left, then the right | walks to the screen's left (93), then its right (141) | the same |
| ✅ | Forward and back | comes toward the camera and grows to 1.44 (29.2-30 s); no clear lean back in the take | the same |
| ✅ | Nods (not in his list, in the take) | looks down at 16 degrees down (0.84), up at 13 up (-0.35) | the same |
| ✅ | Brows up, mouth open, pucker, smile | brows 0.88-1.0, mouth 1.0 (Aa), pucker lane 1.0, smile lane 0.91 | the same |
| ✅ | **Puff face** | **nothing**: the tracker's own puff value never passed 0.003 in the whole take, and the mesh does not show it either (the cheek outline stays within 1% of his neutral, where a smile moves it 7-16%); it lost his face twice (35.5-38 s, 40-41.5 s) | a **Puff** button in Perform (hold, like Blink; a take records it under its own owner, one undo per pass), shown where a part follows the cheek puff |
| ✅ | Nodding down (the lead's call: the tracker's view from below) | every nod down lowered his brows (to -0.6 at 25 degrees); a pucker held level did not | the part of browDown a nod explains comes out (0.033 a degree past 8.5 down, fitted on his nods): -0.15 at that nod; brows raised while looking down still rise (0.8) |

**The fix** (`FaceWalk.TURN` 0.5, the pilot's `fw.TURN`): walking with your face holds the sideways walk while the head is turned
well to a side, as it already did for a tilt. A swing taken out of the lean (as for the tilt) was tried first and dropped: his
left turn swung the face a third as far as his right, so a fixed swing walked him on the other turns. His leans turned his head
0.3 to 0.41, his turns 1.0.

**The puff (11-27, the lead's call).** Puff button built (phone and pilot). "Lips pressed in = puff" was dropped after
looking closer: his lips read rolled in AT REST (0.89 upper, 0.90 lower) and a little less while puffing (0.75, 0.78), so no
setting on them could ever fire for him (a dead control); I had first compared the puff with a lean, not with his rest. No tracker
value tells his puff from his resting face (the biggest difference is that lip value, the wrong way).

**Also found:** the phone room's **Mirror** chip showed the engine's flag the wrong way round (the engine's `mirror` means "like
someone facing you"): it read OFF while the character moved like a reflection, and ON switched it to facing. Now
`MirrorChip.on` / `set` (ON = reflection, the default, as the pilot's tick).

**Proof:** `run-avatar-face.sh` runs `AvatarFaceTakeTest` (15 checks on his take through the phone's face engine, the room's
hands and walking with your face; the turn check failed first on the old code), plants 33 of 33 caught; `run-face.sh`: the pilot
reads every frame of his take as the phone does (683 frames within 0.0001); the pilot's face-walk suite with a new turn check, its
two new plants caught. Possibly worth a look: nodding down also lowered the brows (-0.7 to -0.9) in all three of his nods, which
may be the tracker's view from below rather than a frown; changed afterwards (the lead's call): see the table.

## What is left
- [x] Engine (`app/src/main/java/com/fadcam/ui/faditor/avatar/face/`), pure Java where it can be, each piece
      harness-tested with its planted faults caught first.
- [x] Wired into the tracker, the bus and the pipeline; the old studio, Studio's Record and the webcam bubble still
      read `yaw` and `pitch` as before, now calibrated (type-checked; the cloud build compiles, 11-22).
- [x] The bench screen, reached from the old studio's 🙂 Face test; cloud-built and put on the Note 9 (below).
- [x] The web pilot's face file (`al-face.js`) and the hook, written for the AVA-1 lead.
- [x] **The owner's two minutes in front of the Note 9** (11-22): "Done, all fine"; he found the outline a quarter
      turn off, fixed in `b25adf9ce`.
- [x] `b25adf9ce` on the Note 9; the owner sees the outline sit on his face ("Yes, it lines up", 11-22).
- [x] Face pins (ideas 1 and 2): built in the web pilot with the phone engine half (11-22, above).
- [x] Tilt the same way round as turning in the pilot: the owner confirmed both on the Note 9 (11-22).
- [x] Blinks from the lids: the owner on the Note 9 (pilot in Chrome), 11-22: "blinks look good now. winks work too now."
- [x] The phone build with the lids (`54e968522`, cloud-built) installed on the Note 9 over the old app (11-22, 16:53, no uninstall); on the bench (Avatar Studio, 🙂 Face test) the owner: "Blinks look great". The later near and lean changes are not in that build yet.
- [x] Face pins round 2 with his face on the Note 9 (11-22): Live, Pick with the frozen face, a mouth-corner pin pulling on a smile with the head turned, Strength, Remove, Plain map, Face pins in Set up. The owner: "All worked".
- [x] A one-sided smile from the mouth corners on the points, as the lids now are (the tracker reads both corners alike).
      Built 12-09 (below); a real half smile on the Note 9 is owed.
- [x] Walking by your face (owner's idea, 11-22): built by the walk-stage session, landed `31b23d449` (Perform, Walking: "Walk with your face", three tick boxes; reads `leanX`, `near`, `face`). Not yet tried with a real face.
- [ ] The camera's new signals in the pilot's links list (idea 3), and a fire emitter part if he wants one.
- [ ] The AVA-1 lead adds the pilot hook, and the owner tries the pilot's face on the PC page.
- [x] The phone room (AVA-1 "path to the phone") plugs in `FaceCapture` (11-27, the face scout, to pilot parity by
      04fa621b6): the Face chip and face row, Walk with your face, Puff, Check directions, face pins in Set up, the
      mask; his take played into the real room on the cloud emulator (`AvatarFaceReplayTest`, run 46098593937). Not on a
      phone yet. The masked mouth and teeth layers (his 11-22 idea) are still not a rig part.
- [x] `VideoFaceSweeper` ("From video" in Studio) still writes the old raw values; move it onto the face stage so
      a take from a clip and a live take speak the same names. Built 12-09 (below).
- [ ] Full-body tracking (owner's question 11-22): not built. MediaPipe Pose (33 points) and Hands as a separate
      mode with the phone on a stand; the bus already carries `pinTarget.<part>` for the limb solver. Its own job.
- [x] Studio's Record still replaces the whole take: give it passes through `FacePass` (one file, `FaditorEditorActivity`,
      held by Studio sessions). Built 12-09 (below).

## 12-09 ("Tween finish + face capture", 24h push): three engine items built, PC-proven, phone owed
| | What | Checked |
|---|---|---|
| 🟡 | **One-sided smile.** `FacePoints.cornerLifts` reads how far each mouth corner (61, 291) rose against the neutral on the points (head turn taken out, as the lids); `FaceStage` passes them on; `FaceMapper.oneSided` moves the tracker's smile toward the risen corner. A dead zone keeps a full smile even; no points, the tracker's smile as before. `al-face.js` line for line | `FaceEngineTest` 6 checks (right corner up smiles the character's left 1.00 / 0.00, still with the head turned, left corner, full smile even, a head turn alone changes nothing, no points). 4 new plants caught. Phone and pilot agree on every value |
| 🟡 | **From video on the face stage.** `VideoFaceSweeper` reads every frame through `resultToRaw` + its own `FaceStage` with the face's points, as a live take does (its own neutral: the face in the clip). Old rigs get the same names a live Record gives them | compiles in the cloud build; a clip with a face on the Note 9 owed |
| 🟡 | **Studio's Record in passes.** A take is a `FacePass` over the old one: only the stretch recorded is replaced (it used to replace the whole take), one Undo takes the pass back. **Hold Record** to tick which parts it records (Head and eyes, Mouth, Brows and mood, Blinks, Leaning); all ticked also writes the breathing and the rig's own drivers, so a full pass is the old take | `FaceEngineTest` 3 checks (`FacePass` with others on/off); the live UI on the Note 9 owed |

## Specs, handoffs and evidence
- Earlier plan: [PLAN_AVATAR_STUDIO.md](../PLAN_AVATAR_STUDIO.md) (A2 tracking, D4 MediaPipe, A4 recorder).
- Evidence: [tasks/screens/FACE-1_20261122/](../screens/FACE-1_20261122/).

## Files and traps
- New files go under `app/src/main/java/com/fadcam/ui/faditor/avatar/face/`. Existing ones touched only where
  the seam needs it.
- `tools/avatarlab/al-inputs.js` belongs to the AVA-1 sessions (walking, voice): never edit it here.
- The camera has one owner at a time (the bus): the bench, the old studio and the bubble never run together.
- The Note 9's screen is set to 1080 x 2220 (its panel is 1440 x 2960): scale taps from screenshots by that.
