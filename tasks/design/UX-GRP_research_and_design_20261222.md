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
