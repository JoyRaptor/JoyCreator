# Detect's motion: the old watching and ours, compared (FR1-d3)

2026-12-29, Surface helper "detect". Ours is **built beside the old one and is off**: nothing a person sees or records changes
until the recorder is joined to it ([the hook](DETECT_MOTION_HOOK.md)) and the choice is turned on. It does not become the usual
one before the phone check at the end of this page.

## The two

| | Old (FadCam's, `com/fadcam/motion`, about 1,100 lines, plus 300 inside `RecordingService`) | Ours (`cc/joycreator/watch`, about 600 lines) |
|---|---|---|
| What moves | Two detectors. On a phone: OpenCV's background model on a 160 by 90 picture. If OpenCV does not load, or until it has: a plain difference to the picture before and to a slowly learned background | `Movement`: the picture in 80 by 45 patches. Each patch knows how bright it usually is and how much it usually wavers; movement is a group of three or more patches beyond that, some of them changing now |
| Who is seen | `EfficientDetLite1Detector` (the model in `assets/models`, through MediaPipe) | `Names`: the same model through the same library, written anew; and `Thing` |
| When a take begins and ends | `MotionPolicy`, `MotionStateMachine`, and five extra ways to begin inside `RecordingService` when a person is seen | `StartStop` (the same rule), `Watcher` (one way for a seen person) |
| Needs | OpenCV, a library the app carries for this alone | Nothing but the person finder's library, which the app has anyway |

Where ours came from: an earlier session wrote it on `claude/detect-motion` (3919ae69fe, 12-25) and replaced the old one in the same
change. It never landed. The six classes are taken from there unchanged; what is new here is that the old one stays, the
comparison is a kept test instead of a throwaway, `TakeWatch` (one door for a recorder) and the two notes.

## How they were compared

`bash tools/jvm-harness/run-watcholdnew.sh` (on a PC, a few seconds). It compiles the app's real old classes and ours and gives both
the same pictures:

- **16 drawn scenes**, three drawings each (`WatchScenes`: a room drawn point by point with a sensor's noise; the same number
  always gives the same pictures). What is really in each is known, so both are measured against the right answer, not against
  each other. A thing appears at second 10 and is gone at second 20. "In time" is a take begun by second 11.5.
- **Alone, and with a person finder that is right** (sure of a person, 0.75, exactly while somebody is in the picture). The real
  finders need a phone; this shows what each *rule* does with what a finder says.
- At three settings of "how easily": 80 (as it comes), 50 and 95.
- The start and stop rule by itself, on 4,000 rows of random levels.

Every difference is written in the test (`KNOWN`, `PEOPLE`, `SUMS`) with its reason. A difference that is not written down, or a
written one that is gone, fails the test. Before the reasons were written it failed 16 checks; with them it passes.

**What the PC cannot run:** the old OpenCV detector and both real person finders (ARM code). So "old" below is the old *fallback*
detector, the one a phone uses while OpenCV loads or when it does not load. The phone check covers the rest.

## What came out (easily 80; of 3 drawings; "3/10" = three takes in time, going on 10 s after the thing left)

| Scene | Right | Old alone | Old + finder | Ours alone | Ours + finder |
|---|---|---|---|---|---|
| quiet room, day | leave | – | – | – | – |
| quiet room, night | leave | – | – | – | – |
| somebody walks by | film | **none** | 3/10 | 3/11 | 3/11 |
| somebody far away | film | **none** | **none** | 3/10 | 3/10 |
| somebody at night | film | **none** | 3/13 | 3/10 | 3/10 |
| a hand at the edge | film | **none** | **none** | 3/6 | 3/6 |
| somebody in dark clothes | film | **none** | 3/10 | 3/11 | 3/11 |
| a cat runs through | film | **none** | **none** | 3/2 | 3/2 |
| somebody comes and stays, still | film | **none** | 3/10 | 3/3 | 3/10 |
| the light grows and fades | leave | – | – | – | – |
| a lamp is switched on | leave | – | – | – | – |
| the camera is knocked | leave | – | – | – | – |
| a curtain sways, always | leave | – | – | – | – |
| rain on the window | leave | – | – | – | – |
| somebody walks by a swaying curtain | film | 1, 7.5 s late | 3/10 | 3/11 | 3/11 |
| somebody sits and talks | film | **none** | 3/10 | 3/10 | 3/10 |

Scenes decided rightly, of 16:

| Easily | Old alone | Old + finder | Ours alone | Ours + finder |
|---|---|---|---|---|
| 80 | 7 | 13 | 16 | 16 |
| 50 | 7 | 13 | 13 | 14 |
| 95 | 9 | 12 | 15 | 15 |

## Every difference, and why

1. **The old fallback detector alone films nobody at the usual setting.** It multiplies what it sees by the share of the picture
   that changed. A person who fills a twentieth of the picture reaches 0.21 at most; a take begins at 0.22. It films people only
   because the finder lowers the bar when it sees one. Ours measures how far a patch stands out from its own usual, whatever its
   share of the picture, and needs no finder for a person walking by.
2. **Small things: a far figure, a hand at the edge, a cat.** Too little of the picture for the old one, with or without its
   finder (the finder rule lowers the bar for one second; the movement still has to reach the lower bar, and the cat and the hand
   are no person). Ours films all three.
3. **A hand that keeps waving** is filmed by ours for about six seconds less: after that it has learned that this patch always
   sways. That is exactly what keeps the curtain and the rain from filming; it is the price of it.
4. **Somebody comes in and then stands still: decided by the owner, 29 December.** A seen person keeps a running take going,
   and never begins one. The old one, once a person is seen, films for as long as they stand there: it never learns a thing that
   came and stayed. Ours alone films the coming, goes on for the set time after the last movement (10 s) and stops. Ours with the
   finder now films on while the person is there, as the old one does, with two limits the old one has not: it must be a person
   near whom something moved in this take, and it lets go two minutes after they last stirred (`Watcher.PERSON_STILL_MS`, until
   the owner picks another time). So a picture of a person on the wall begins nothing and holds nothing, and a figure carried in
   does not film for ever. It is a setting, "Keep filming while a person is in view", on as it comes
   (`detect_watch_person_keeps`, `TakeWatch.personKeeps`); off, ours does what ours alone does.
5. **At night the old one films about three seconds longer** after the person has gone: the sensor's noise alone keeps its number
   near the bar. Ours takes each patch's own noise off.
6. **A swaying curtain** adds to the old one's changed share and once in three lifts it over the bar, seven and a half seconds
   late. Ours has learned the curtain.
7. **Ours goes on a third of a second longer** after a person walking by has left (two looks): its level is higher and takes that
   long to fall under the bar.
8. **The camera is knocked: alike since 29 December.** Both know that the whole picture moving is not a thing in it. Ours used
   to take the very first moment of the jolt for a thing in one drawing of three, and film ten seconds of nothing. A helper who
   has not read the old code mended it: what was seen just before the whole picture moved, and had not begun a take yet, counts
   as that jolt. Now no take in three of three. With a person surely seen during the knock the old one films 3 of 3 (its rule
   lets a seen person outweigh a moved camera), ours 0: while the whole picture moves nothing counts, whoever is seen.
9. **A person surely seen where hardly anything moves** (a far figure, takes set to begin hard): ours films (3 of 3), the old one
   does not (0 of 3). Ours: a person the finder is sure of (0.6 and more) needs only the least movement. Half sure (0.4) is not
   enough for either; a person where *nothing* moves films with neither.
10. **The start and stop rule itself is the same**: 3,766 rows of random levels, the same start and stop at every look (movement
    has to last, a gap under a second is forgiven, no take shorter than 2.5 s, a rest of 1.5 s after one). One mended fault: with
    "how easily" above 94 the old rule went on from a *higher* level than it began at, so it could notice movement and then not
    count it. Ours goes on from where it began, and since 31 December the old rule does too, so the mark on Capture, the
    start and the going on are one number there: 4,000 rows, no difference. The price, at 95 to 100 only: a picture that is still but
    noisy can score that little and keep a take running.
11. **The first three seconds.** Ours looks at a new place for three seconds before anything counts (to learn what always sways),
    and one second after the whole picture moved. The old one counts from its second picture. Somebody who walks through in the
    first three seconds after arming is not filmed by ours.
12. **Not compared here, different by design:** the old finder passes on a person from 0.24 sure and counts hits over two looks;
    ours takes 0.6 in one look. Ours gives the finder the whole camera picture (up to 1920 points wide); halved first, a person was
    surely seen less often on the Note 9 (12-25).

## Real films

None is in the repository and none may be put there. `python -B tools/watch/film_to_looks.py <films> <folder outside the repository>`
turns films from a phone that stood still into small grey pictures; `bash tools/jvm-harness/run-watcholdnew.sh <that folder>` then
prints, for each film, when each would have begun and ended a take and in how many looks they agree. Only those numbers may be
kept. The script refuses a folder inside the repository. Tried on four films the repository holds (store demo films, not from a
standing camera), only to see that it runs.

## The phone check, before ours may be the usual one

Run by the Samsung on the Note 9 (not the owner's phone), with a build of this branch joined to the recorder by the hook.

**A. The test on the phone** (no camera needed, 5 to 10 minutes):
`cc.joycreator.watch.OldNewPhoneTest` (how to start it is at the top of the file). Keep every line that begins `OLDNEW`.
- `drawnScenes`: the 16 scenes through the old one **with OpenCV**, which the PC cannot run. Wanted: which scenes OpenCV decides
  rightly. If it is as good as ours on the small things, that changes the verdict above.
- `realFilms`: up to eight of the phone's own camera films (or `-e films <folder>`), a minute of each, through old detector + old
  finder and through ours + our finder. Wanted per film: the takes each begins and ends; how often they agree; how often each
  finder is sure of a person; whether the surest thing is the same; **what a look costs in milliseconds** (the old one is two
  native libraries, ours is Java plus one: on the Note 9 a look has to stay well under the 166 ms between looks).

**B. With the camera, old chosen and then ours chosen, the phone standing still** (Capture, "when something moves"; 10 minutes each):
1. An empty room for three minutes: no take. Then at night or with the light off.
2. Walk through, 3 m away: a take begins within about a second, and ends 10 s after leaving.
3. Walk through at the far end of the longest room or a corridor (small in the picture).
4. Reach a hand into the edge of the picture.
5. Switch the room's light on, then off. No take. Open and close a curtain or a door that lets daylight in.
6. Tap the phone or the table it stands on. No take wanted, ten times of ten (the drawn knocks no longer begin one; a real knock is still unproven).
7. Come in, sit down, sit still for a minute, then move: one take, right through (difference 4). Sit still for more than two
   minutes: the take ends, and begins again at the next movement. The same with "Keep filming while a person is in view" off:
   the take ends 10 s after sitting still. A photo of a person in view of the camera, nothing moving: no take.
8. Walk through within three seconds of arming (difference 11).
9. A fan or a curtain moving the whole time: no take after the first seconds; then walk past it.
10. A take that splits into a next file (long recording): the moments still land in the right file (`detect_hard` covers the
    writer; this is the watcher feeding it).
11. Each taken film has its moments in Detect, with pictures, kinds (person, pet, vehicle, object) and times, as with the old one.
12. Heat and battery over 30 minutes armed, old against ours; the phone stays usable and the app does not end.
13. Front camera, and landscape.
14. The Motion page's live view (score, bars, state word) while ours is chosen.
15. Turn the choice off again: everything is as before, in the same session and after a restart.

**C. What is still unproven without it:** everything about OpenCV and the real finders; speed and heat; the hook itself (not
written into the recorder by this helper); the live view with ours.
