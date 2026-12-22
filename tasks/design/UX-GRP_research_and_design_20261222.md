# UX-GRP: picking, moving, grouping and linking in Studio

Design lane, 2026-12-22. Research and design only: no app code was changed. Read against `joy-creator` 66205070e.
The page the owner tries: [UI-Select-group-move-options.html](UI-Select-group-move-options.html).
Nothing here is built until the owner picks.

**How taps are counted, everywhere below.** A tap, a hold or a drag is one action; "hold and drag" in one touch is
one. Scrolling and zooming to find things are not counted. Leaving a mode is counted, because the user has to do it.
Counts for today come from reading the code. Counts for other apps come from their own help pages, not from hands-on use.

## 1. Earlier work, and what it left

| When | What it did | What it left |
|---|---|---|
| 07-06 gesture contract 5.5 and 5.6, `PLAN_G9_LINK_ENGINE.md` | Select mode with a box; "Link objects" (timing, opacity) | Select mode is a three-state switch; linking sits behind hold, menu, dialog |
| 09-24 `SPEC_20260924_LINKING.md` | One-way "this follows that", a link button, proxies, hand-offs. Fixed "drag one of several, only one moves" | Picking several things was not touched. No picking of several in the picture. The invisible anchoring of titles to footage stayed invisible |
| 12-13 | A drag carries everything time-linked, on screen or not; the box catches folded sound rows and adjustment layers | Film clips still cannot be part of a moved set |
| 12-18 STU-8v | The Move tab; "line up with each other" for several objects | It sits in the same hold-only menu |

Nobody had looked at the whole set of jobs together. The result is **five separate ways to tie things together**, with
different names, doors and ways out: Link objects (timing), Link clips (screen and webcam pair), Follow (link button),
Proxy, and the silent anchor that ties each title to the footage under it. Sound groups are a sixth, but they are about
volume and effects, not movement, and should stay separate.

## 2. Today, job by job

Files: `FaditorEditorActivity.java` (FEA), `timeline/EditorTimelineView.java` (ETV), `layers/LayerGestureController.java`.

**Doors that exist.** Tap selects one. Double-tap opens its drawer; hold and let go opens the same drawer. Hold and drag
moves one object (plus time-linked ones). The Select button (30 dp, grey, left of play) cycles off, "crosses", "fully
inside", off (FEA `cycleMarqueeMode`). In Select mode a tap adds or removes, a drag on empty space draws a box, a drag on
a picked object moves all of them, and a hold on a picked object opens the menu (FEA `showMarqueeBatchMenu`: delete, fade,
trim, link objects, three line-ups, link clips).

| Job | Today | Count |
|---|---|---|
| a. Move three things together | Select, tap, tap, tap, drag, then Select twice to leave | 7 (5 with one box) |
| b. Keep a sound with its video, then detach | Not possible for a film clip: a sound can only be time-linked to other layers. "Extract audio" is one way | cannot be done |
| c. Group a title and its background, move, edit one | Tap title, link button, tap background, Link, drag background, tap title, double-tap | 7, and only the background can lead |
| d. Everything after the playhead | Select, box to the end with edge scrolling, drag, Select twice; film clips are left behind | 5, incomplete |
| e. Move an object hidden behind another | Find its bar on the timeline, tap, drag in the picture | 2 if you know which bar; otherwise 6 or more through pass-through |
| f. Undo a wrong grouping | Undo. Later: tap, double-tap link button, Unlink | 1, later 3 |

**Dead ends found in the code**

1. **Film clips never move as a set.** `Timeline.movableKindOfId` returns null for them, so they drop out silently.
2. **The picture does not know about several picked things.** Every multi-pick lives in the timeline only. You cannot
   pick two things in the picture, or drag two at once.
3. **A linked sound cannot be unlinked from itself.** `maybeAddLinkActions` is called for text, pictures, sprites and
   visualizers (FEA 34311, 34775, 38712) and not for sounds or picture-in-picture. You must go through a partner.
4. **The menu for several objects is hold-only** and nothing on screen says so.
5. **Leaving Select mode** goes through the amber "fully inside" state, so it always costs an extra tap.
6. **A link badge does not say who is linked**, and is not drawn on narrow bars.
7. **The two old link prompts** (`showLinkOptions`, FEA 24774) only show a message. Dead code.
8. **Possible bug, read in the code and not run:** `extractAudioFromCurrentClip` puts the new sound at 0:00 with the full
   length of the source file. For any clip that is trimmed or is not first, it would not line up with its picture.
   Worth a ticket of its own.

## 3. Do effect cards and adjustment layers remove the need?

Partly, and it makes grouping simpler.

- "Give these five things the same look" is an **adjustment layer** job. "Mix these sounds together" is a **sound group**
  job. Neither needs a group.
- What is left is carrying: move, resize, turn, copy, delete, hide and lock as one. So a group should have **no settings
  and no drawer of its own**. That removes most of what makes grouping heavy in other apps.
- One gap stays: an adjustment layer reaches everything beneath it, so it cannot colour just three objects in the middle.
  A later rule covers it without a new idea: *an adjustment layer kept together with some objects affects only them.*
  Not in this proposal's cost.

## 4. What the others do

Checked on 2026-12-22. **V** = read on the maker's own page. **T** = third-party page. **?** = could not verify.

| App | Pick several | Move them | Group, ungroup | Sound and picture | Everything after | Hidden behind |
|---|---|---|---|---|---|---|
| Final Cut Pro, iPad | Clip, Select, tap each, Done; or hold empty timeline and drag across neighbours **V** [1] | Drag the selection **V** [2] | No group page in its contents list **V** [3] | Hold, Detach Audio; the sound stays connected beneath; no way back given **V** [4]. Connected clips travel with the main clip **V** [5] | not on the page | ? |
| Procreate Dreams, iPad | Multi-select button, draw round things with Pencil; finger use is off until a setting is changed **V** [6] | Hold and drag **V** [6] | Hold, Group; arrow opens it, tap an item to edit it; hold, Ungroup **V** [7] | ? | ? | ? |
| LumaFusion | A timeline lasso is reported for iOS 2.3 **T** [8]; Android steps ? | Hold, drag **V** [9] | ? | Layers link to the main track by themselves, shown by a small line; Link/Unlink button; triple-tap detaches sound **V** [9] | ? | ? |
| CapCut, phone | Guides disagree; one from July 2026 says it depends on the version **T** [10]; one from 2023 says there is no select-all **T** [11] | ? | The July 2026 guide says no permanent groups **T** [10] | ? | Desktop only: select left or right **T** [12] | ? |
| Premiere, phone | Not possible as of August 2026; users call it "a basic necessity" **V** (Adobe forum) [13] | One at a time [13] | none | ? | none | ? |
| KineMaster | ? | ? | ? | Layers ride the main clips; Pin holds one still **T** [14] | ? | Order menu **V** [15] |
| VN, Alight Motion, DaVinci Resolve iPad | ? | ? | ? (an earlier spec recorded Alight Motion parenting from a list) | ? | ? | ? |
| DaVinci Resolve, desktop | Usual mouse picks | Drag | Link Clips; no general group on the Edit page; compound clips hide what is inside **T** [16] | Linked Selection switch **T** [16] | Alt+Y, then drag **T** [17] | ? |
| After Effects | ? | ? | Pre-compose: contents move to another timeline; double-click opens it **V** [18]. Parent to a null **T** [19] | not its job | ? | ? |
| Figma | Shift-click, or box **V** [20] | Drag | Click picks the group, double-click goes one level in **V** [20] | n/a | n/a | Right-click, Select layer, pick from a list of what is under the pointer **V** [20]. On iPad a staff reply says there is no way in FigJam **V** (forum) [21] |
| Concepts | Hold, then lasso or crosshair; a second finger adds **V** [22] | Drag | Group button above the selection; the same button ungroups **V** [22] | n/a | n/a | the picked object comes to the front **V** [22] |

**Praised or worth keeping:** links by default with a visible line (LumaFusion), hold an empty spot and sweep (Final Cut),
tap an item inside an open group to edit it (Dreams), one button that groups and ungroups (Concepts), "what is under my
finger" as a list (Figma).

**Complained about:** moving a scene clip by clip on a phone [13]; compound clips hiding their contents [16]; not being
able to touch one of several stacked objects without a box grabbing the background [21]; a second finger being needed to
add things, which rules out one hand.

**The gap nobody fills on a phone:** a one-handed way to push everything after a point, and a way to reach a buried
object by touch. Those two are where we can be clearly ahead.

Sources: [1] support.apple.com/guide/final-cut-pro-ipad/devcdf7f0dfc/ipados · [2] same guide, dev5ba3d4f0b · [3] same
guide, toc · [4] same guide, devc83dc40e6 · [5] same guide, deve869fd97f · [6] help.procreate.com/dreams/handbook/2.0/interface-and-gestures/multi-select ·
[7] help.procreate.com/articles/dbqagz-group-content · [8] newsshooter.com/2020/07/14/luma-fusion-v2-3 (search excerpt
only) · [9] LumaFusion Reference Guide 2.2 (2020), pp. 43-47 and the clip tools pages, luma-touch.com · [10]
videowizardtools.com/how-to-select-multiple-clips-in-capcut · [11] alphr.com/select-all-capcut · [12]
filmora.wondershare.com/advanced-video-editing/capcut-timeline.html (search excerpt only) · [13]
community.adobe.com/questions-489/can-we-please-select-multiple-clips-already-1634725 · [14]
clare-wiki.herokuapp.com/pages/organising/tools/Kinemaster (search excerpt only) · [15]
kinemaster.com/features/multi-layer (search excerpt only) · [16]
tryuncle.com/learn/davinci-resolve/how-to-group-clips-in-davinci-resolve · [17] forum.blackmagicdesign.com and
obsbot.com shortcut lists (search excerpts only) · [18] helpx.adobe.com precomposing page (search excerpt only) · [19]
storyblocks.com parenting tutorial (search excerpt only) · [20] help.figma.com/hc/en-us/articles/360040449873 · [21]
forum.figma.com/t/multi-select-on-ipad/55766 · [22] concepts.app/en/android/manual/selection

**Not verified:** VN, Alight Motion and DaVinci Resolve on iPad (no usable page found); KineMaster's help site (refused);
Premiere desktop's own page (refused); how CapCut's current phone app picks several things. The LumaFusion manual read
here is from 2020, so newer versions may do more.

## 5. The design

One picked set, shared by the timeline and the picture, and one word, **Together**. Page (private):
https://claude.ai/artifact/Dmn5A4J4Wz93fwW1hFygdX. All six jobs were run by script on the page in all four setups; each finished in
the number of touches shown below. That proves the sketch, not the app.

### Three directions, step by step

| Job | 1. Hold and tap | 2. Drop together | 3. Cards |
|---|---|---|---|
| Idea | The photo gallery habit, with a row of buttons by the thumb | Hands on: drop things on each other, fold them into one block, push the rest | A row of cards shows what is on screen now; picking happens there |
| a. Move three | Hold the first and let go, slide across the others (or tap each), drag: **3** (4 by tapping) | Pick, slide over them, drag: **3** | Cards, tap, tap, tap, drag: **5** |
| b. Sound: tie, free | Tap the stitch, tap it again: **2** | The same: **2** | Tap the sound, tick With video, untick: **3** |
| c. Group, move, edit one | Hold, tap, Together, drag, tap the title again: **5** | Drop one on the other, drag, open the block, tap: **4** | Cards, tap, tap, Together, drag, tap: **6** |
| d. All after the playhead | Tap one, After, drag: **3** | Drag the push tab: **1** | Tap one, After, drag: **3** |
| e. Hidden object | Tap, tap again, drag: **3** | Hold, slide to its name, let go; drag: **2** | Cards, tap, drag: **3** |
| f. Undo a wrong group, later | Tap, Together off: **2** | The same: **2** | Tap the mark, Together off: **2** |

Undo straight after a mistake is one press in every case, before and after.

### Touches compared

| Job | Today | Best rival | 1 | 2 | 3 | **Mix** |
|---|---|---|---|---|---|---|
| a | 7 | 3 (Dreams, Pencil; Final Cut 2 for neighbours) | 3 | 3 | 5 | **3** (2 for neighbours) |
| b | cannot | 3 (LumaFusion) | 2 | 2 | 3 | **2** |
| c | 7 | 7 (Dreams; Figma 5 with a mouse) | 5 | 4 | 6 | **3** |
| d | 5, film clips left behind | 3 (Dreams; Resolve 2 with a keyboard) | 3 | 1 | 3 | **1** |
| e | 2 if you know the bar | 4 (Figma, mouse) | 3 | 2 | 3 | **2** |
| f | 3 later | 2 (Dreams, Concepts) | 2 | 2 | 2 | **2** |

Honest reading: we tie on a and f, and clearly win on c and d. LumaFusion's triple-tap to detach a clip's own sound is one
touch, which nothing here beats.

### Recommended: the mix, `A1 B1 C3 D1 E1 F3 G2 H1`

- **A1** Hold picks; then tap or sweep adds. Hold an empty spot and sweep for a box. No mode to leave.
- **B1** Buttons by the thumb: Add, After, Together, Delete, Done. Line up, fade and trim go to Joybot with the other overflow actions.
- **C3** Together button, or drop one thing on another. **Joining never moves anything**: the dropped object returns to its place.
- **D1** A coloured tie between lanes. The tie's dot picks the whole group.
- **E1** Tap picks the group; tap again picks one; tap an empty spot to step out.
- **F3** The push tab beside the playhead time, plus After in the buttons. Pushing opens a gap in the film; pulling back stops at the
  clip before. Sounds keep their time against the picture, so length changes never desync layers.
- **G2** Hold on the picture to see the pile. It only opens when two or more things are under the finger.
- **H1** The stitch between a sound and its film clip, tied by default when a sound is added under a clip.

Rules that carry over: linked things slide and are never shortened; a blocked lane makes the object hop to a free one; every action
here is one Undo. Follow and Proxy stay as they are, for animation. Existing time links open as Together. "Link objects" and "Link
clips" leave the menus.

### Where it fails

| Case | Trouble | Answer |
|---|---|---|
| Owner's ruling 2026-09-23 | Hold opens the drawer today, the same as a double-tap. A1 takes hold away | His call. A2 keeps hold. Ship A1 with a setting to put hold back |
| One hand | The picture is out of thumb reach | B1; everything picked on the timeline is picked on the picture too |
| Canvas ruling | Actions belong above a selection; B1 puts them at the bottom | His call. The turn handle stays below either way |
| S Pen | Pen drift turns a hold into a scroll | Looser hold for the pen; side button draws the box |
| Forty objects | Ties tangle; dots and stitches shrink under a finger | Show ties only for what is picked when lanes are crowded; no dot or stitch on bars under 60 dp; D2 is better here |
| Drop to join | A pause while moving could join by accident | Half a second, yellow glow, words before letting go; one Undo |
| Push tab | Sits in the ruler, where a drag scrubs and a hold sets a bookmark | It is its own 44 dp target; needs a thumb check on the Note 9 |

### Cost, in points, in build order

1. Hold to pick, the button row, After, nothing to leave: **5**
2. Push tab, film clips and sounds included: **3**
3. The pile on the picture: **2**
4. Together, in time and on the picture: **8**. The link groups exist for time only; `LinkedProperty` names position, scale and rotation but nothing moves them.
5. Drop to join: **3**
6. Stitches between sounds and film clips: **5**. Titles already have `hostClipId`; sounds need the same.
7. Film clips in a moved set: **5**
8. Later, if wanted: folded groups **3**, cards **5**

The mix is 31. Steps 1 to 3 are 10 and already fix the worst of it. If he picks, UX-GRP becomes these rows.

### Not settled

- No hands-on test of any rival app. No emulator or phone run of ours: today's counts are from code.
- The sketch leaves out titles following the film clip beneath, pinch zoom, and the S Pen's side button.
