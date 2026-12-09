# SHRUG-1: shoulder shrugs from the camera

**Milestone:** Avatar Studio (with FACE-1)  ·  **State:** ✅ (pilot); phone half landed 11-27 evening (`a5a1337fc`), not yet on a phone  ·  **Owner:** "face capture scout" (side session of the 11-22 Avatar lead)  ·  **Checked:** 2026-11-22 against `9991eae1c`

## Why it matters (for the user)
The owner asked while testing face capture on his Note 9 (11-22): "Is there a way for us to get the shoulders animated
for shoulder shrugs?" Shrug, and the character shrugs with you, one shoulder or both, with no setting up.

## Done when
- [ ] Shrugging on the Note 9 (the web pilot in Chrome) shrugs the character: one side or both, like a reflection with
      Mirror on, the other way with it off; a head tilt, a nod, leaning or coming closer is no shrug.
- [ ] Out of the picture, the shoulders ease to rest and a plain hint says so; nothing jerks.
- [ ] Recorded in a take (its own lane), played back with the camera off.
- [ ] A shrug drives any part through Links, and Set up has a Shrug section (how far the arms lift, how far the head sinks).
- [ ] The face's smoothness on the Note 9 measured with and without the body tracker.
- [ ] STATE.md row; FACE-1 card and roadmap row updated.

## Where it stands
Nothing reads the body today: the face tracker sees only the face, and a shrug barely moves the head. MediaPipe's body
tracker (PoseLandmarker, 33 points with both shoulders and ears) runs from the same Tasks Vision bundle the pilot already
loads for the face.

## Plan (11-22)
1. **Signals:** how far each shoulder sits below the middle of the ears, in shoulder widths, against the person's own
   rest (taken at the first still half-second with shoulders in view; Re-centre takes it again). A shrug shortens it.
   The ears' middle barely moves with a head tilt or nod; widths cancel coming closer; leaning moves both. Out come
   `shrugL`, `shrugR` (the character's sides: Mirror on, the person's right shoulder is the character's left) and `shrug`.
   Lost shoulders hold a moment, then ease to rest, as the face does. Pure maths, phone (`avatar/face/ShoulderStage.java`)
   and pilot (`tools/avatarlab/al-pose.js`) line for line, checks written first, planted faults, phone/pilot parity.
2. **The tracker (pilot):** `al-pose.js` runs the lite body model beside the face model on the same video, about ten
   times a second, only while the face camera is on and the **Shoulders** tick box in Perform is on.
3. **The character:** no new rig machinery. A shrug is three Links the pilot already draws: each arm folder moves up
   with its side's shrug, the head moves down a little with `shrug`. Added for you the first time the shoulders are
   seen (amounts from the arm's length and the head's size), shown in Set up as a Shrug section with two sliders, and
   listed in every part's Links, so a shrug can drive anything.
4. **Takes:** a `shoulders` owner, so a pass records shrugs without touching the head, the face or the walk.
5. **Phone half later:** the phone room runs PoseLandmarker in `MediaPipeTrackingSource` and calls the same stage.

## Built (11-22, the web pilot)
| | What | Checked |
|---|---|---|
| ✅ | `ShoulderStage.java` (phone) and `al-pose.js` (pilot), line for line: shoulders below the ears' middle in shoulder widths, against your own rest; Mirror; lost and found; Re-centre | 15 checks in `FaceEngineTest` (a full and a half shrug, one side, Mirror, a head tilt, a nod, closer or aside, still a shrug up close, the rest, a moving body, jitter, lost, back, Re-centre); 13 of 13 planted faults caught (`run-face.sh --proof`); phone and pilot agree on every value (672 shoulder values in the 12,504) |
| ✅ | The body model on a thread of its own (a worker), on the processor | Note 9: screen 60 frames a second and the face 17 readings a second, as with it off; the shoulders 4 to 6 readings a second. On the graphics chip it read 7 a second but dropped the screen to 23 frames and the face to 13.5; on the page's own thread the screen fell to 24 |
| ✅ | Shown with a critically damped glide every frame between readings | browser, frame by frame: a full shrug rises over about a quarter of a second, never more than 0.07 of a shrug in one frame |
| ✅ | On the character: three Links (each arm up with its side, the head down a little with both), added the first time your shoulders are seen; Set up, Body, **Shrug** (on/off, Arms lift, Head sinks, Try); any part's Links can use shrug, shrugL, shrugR | browser: a right-shoulder shrug lifts the character's left arm (a reflection), both lift both, the head sinks |
| ✅ | Perform: a **Shoulders** tick box beside Mirror (kept on the device); a hint when the shoulders are out of the picture | browser |
| ✅ | Takes: shrugs are their own owner (`shoulders`), shown in the Body lane | the pilot's suites with the hooks in: body 184/0, head turn, stage, walk, draw order, scene (simulated time), walk across the stage, walk with your face, face pins 12/0 |

## The owner's first try (11-22, the Note 9, a guided test with a beep per step)
His words: "the shrugs looked a bit too small, and it also did not seem to be terribly smooth. Seemed a little bit jerky."
The numbers: his shrugs reached the full signal on the right side each time (one shoulder 0.19 shoulder widths, both
0.13 to 0.15), so the signal was not small; the arms' default lift was (a fifth of the arm, 11 px on Topps). The
readings came 4 a second and each one was shown as it came, in steps. After a one-sided shrug the other side drifted
up to 0.07 for the rest of the test, and a head tilt gave up to half a shrug.

| | Change | Checked |
|---|---|---|
| ✅ | A glide every frame between readings (above) | browser |
| ✅ | Arms lift about a third of their length (head a bit under half of that): 1.75 times; a character set up before is made bigger once | browser (Topps: arms 19 and 14.5 px, head 8.5 px) |
| ✅ | A full shrug is 0.16 shoulder widths and less than 0.04 is none (was 0.14 and 0.02), from his numbers | PC checks |

**Second try (11-22):** "Still too small." His shrugs peaked at half to nine tenths of full (short, 0.2 to 1 s, and
smoothed twice); the glide was smooth (99% of frames under 0.03 of a shrug). Now the arms lift six tenths of their length
and the head sinks half of that (Topps: about 33 and 16 px), a full shrug is 0.13 shoulder widths, the reading's own
smoothing is lighter (the glide already smooths); characters set up earlier are set up again at that size, once.
**Third try: "That looks good."** He asked for **shoulder sensitivity on a slider**: done, a setting of the device (2 =
half the movement for a full shrug, 0.5 = twice), in Perform under the controls and in Set up, Body, Shrug; the dead zone
stays, so turning it up never turns jitter into shrugs (2 checks written first, 3 plants caught, phone and pilot agree).
He also found the face camera did nothing until Hold to talk: the Face chip now starts in "always" (a second tap is
"only while talking").

## What is left
- [x] His look: "That looks good" (11-22, third try), with sensitivity on a slider.
- [ ] The drift after a one-sided shrug and the half shrug from a head tilt: find the cause (an ear out of view is the
      first suspect: one ear then stands for both) before widening the dead zone again.
      **12-09: the first suspect fixed, the drift not yet confirmed gone.** With one ear seen, the ears' middle is now
      read on the line through that ear with the eyes' slope, at the eyes' middle (`ShoulderStage.oneEar`, `al-pose.js`
      the same); upright it is that ear's height, as before. Checks: a 30° tilt either way with either ear hidden is no
      shrug (failed on the old code: the plant "one seen ear stands for both" is caught), a one-sided shrug with one ear
      hidden still lifts only its side; the phone/pilot parity frames now include a hidden ear. No recording of his test
      survives, so whether the drift had this cause needs a real one-sided shrug on the Note 9 (SHR-a with it).
- [x] Phone half (step 5), 11-27 evening (`a5a1337fc`), the owner: "Yes, add it" (Google's 5.8 MB body model in the app).
      Below.
- [ ] The body model's cost on the Note 9 (the face's readings a second with Shoulders on and off), and a real shrug.

## The phone half (11-27 evening, the face scout, to the pilot)
| | What | Checked |
|---|---|---|
| ✅ | `MediaPipeTrackingSource`: the body model (`mediapipe/pose_landmarker_lite.task`, the one the pilot loads) on the same pictures as the face, on the processor, ten readings a second at most, only while Shoulders is ticked; let go with the camera | cloud build (studio 98/0 (run 46104696095, on a tree containing these commits)) |
| ✅ | `face/ShoulderFeed` (new, pure): each reading through `ShoulderStage` with Mirror and the sensitivity; the glide every frame; Shoulders off or the camera gone eases the shrug away; how long the shoulders are out of the picture. `FaceCapture` holds it, adds `shrugL`/`shrugR`/`shrug` to the face, keeps Shoulders and the sensitivity on the phone; Re-centre takes the shoulders' rest too | `AvatarFaceTest`: glide with no step and no overshoot, full shrug, Mirror both ways, easing away, the unseen timer, Re-centre, sensitivity; Try. 13 new plants, 61 of 61 caught |
| ✅ | The room: the first time your shoulders are seen the character is set up to shrug (`face/Shrugs.rig`, one undo step, a toast); a hint after 2.5 s out of the picture; Perform's face row: **Shoulders** and **Shoulder sensitivity**; Motion, **Shrug** (`ui/ShrugSections`): Shrugs with your shoulders, Arms lift, Head sinks, sensitivity, **Try** (a shrug without the camera while the finger is on it). Shown only where a shrug moves something | emulator `AvatarShoulderTest` in the real room (run 46104628933): set up as one step, both arms up and the head down, one side per Mirror, Shoulders off eases away, the hint, Try, Arms lift as one step, No shrugs and Undo; `-e fault flip` swaps sides. The face test still passes with it in (run 46104664221) |

## 12-05 Note 9 ("Phone sweep" session, cloud build of `c5048bb75`): Try works in the app
Avatar room, a new copy of Topps. Screens `52_`, `53_` in `tasks/screens/phone-sweep-20261205/`.
- ✅ Motion > Shrug: ticking "Shrugs with your shoulders" gives Arms lift (32.5 px), Head sinks (16 px), sensitivity, Try.
- ✅ Dragging **Try** to about full: the arms lift and the head sinks, and it returns to rest on letting go. One Undo unticks it.
- Not tried: a real shrug (needs a person in front of the camera), Perform's Shoulders row (shown with the face
  camera, which was left off), the body model's speed.

## Specs, handoffs and evidence
- [FACE-1](FACE-1_face_capture.md): the face engine this sits beside (neutral, Mirror, lost and found, passes).

## Files and traps
- New: `tools/avatarlab/al-pose.js`, `app/src/main/java/com/fadcam/ui/faditor/avatar/face/ShoulderStage.java`.
- Small hooks: `al-inputs.js` (owner, feed, take), `al-solve.js` (the mirrored signal set), `al-cards.js` (Links list,
  Shrug section), `al-perform.js` (tick box, lane), `index.html` (script tag).
- The pose model needs the shoulders in the picture: at selfie arm's length they are often cut off at the bottom.
