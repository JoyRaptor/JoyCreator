# Joy Creator roadmap: the source of truth

> **Launch month (owner, 2026-11-14):** on the Play Store, with a website and a sizzle video, by mid-December.
> Until launch, [LAUNCH_MONTH_20261114.md](LAUNCH_MONTH_20261114.md) outranks the milestone order below: finish and
> fix only, no new big features, at most four or five lanes at once. The closed-test build must be on Play by 11-21.

> **Owner, 2026-12-06 (moved to a new Claude account): full speed on all of Joy Creator, built and polished.**
> - The "Avatar only until 12-11" budget the old lead wrote on some job cards and side-branch resume notes is **lifted**.
>   Ignore any "after 11 Dec" / "after 12-11" in a card or resume note: that work can go ahead now.
> - **No coarser, blockier watercolour grid.** The owner turned it down again ("edges are the place people see the most"):
>   [MEDIA-SPEED](jobs/MEDIA-SPEED_large_brushes.md) must find speed some other way.
> - **His hands-on pass:** when a whole section is done (for example all of Avatar), put it on his **Note 20** so he can
>   play with it and find what is left. The Note 20 is off-limits for anything else. The **Note 9** is plugged in for agents
>   (shared, lock rules on the [BOARD](BOARD.md)).
> - Agent-made test videos may be erased; never a video the owner recorded himself.
> - What the account move cut off, and where each piece is parked: [MOVE_TRIAGE_20261206.md](audits/MOVE_TRIAGE_20261206.md).
> - Every BOARD claim from the old account was released 12-06; new sessions claim afresh.

**Point any agent at this one file.** It is enough to start work.

Reading order (progressive disclosure, stop as soon as you have what you need):

1. **This page**: the goal, the milestones, every job in one line, and what is waiting on the owner.
2. **Your job card** in [`tasks/jobs/`](jobs/): what "done" means, what is left, the specs and handoffs behind it.
3. **The specs and handoffs** the card links to: the detail.
4. **Every future plan, owner ruling and idea** lives in [`FUTURE_PLANS.md`](FUTURE_PLANS.md) (nothing is ever deleted;
   a plan that becomes a job points at its card). Check it before you propose to cut or skip anything.

Before you edit anything, read [`tasks/AGENT_START.md`](AGENT_START.md) (how to work here without
breaking other sessions) and check [`tasks/BOARD.md`](BOARD.md) (who is working on what right now).

| Wing | Its own source of truth | This roadmap holds |
|---|---|---|
| JoyBrush (paint and animate) | [`tasks/joybrush/ROADMAP.md`](joybrush/ROADMAP.md), run by the JoyBrush lead | one summary row, plus the jobs that cross into other wings |
| VisLab (music visualiser) | [`tasks/VISLAB_ROADMAP.md`](VISLAB_ROADMAP.md) | one summary row, plus the cross-wing jobs |
| Everything else: Studio, Joybot, Library and files, SpriteLab, puppets, Capture, the lobby, launch | **this page** | every job |

What exists, and how well proven, lives in [`tasks/STATE.md`](STATE.md). Joybot's in-app help and every
advertised feature are built from STATE, so **a feature missing from STATE is a feature users never find.**

**Rows checked 12-05:** every job row below was re-checked against `origin/joy-creator`, the job cards, STATE.md and
the BOARD by the roadmap-reconcile session (Claude Sonnet 5.5, docs only: no builds, no phone). Proof levels repeat
what the cards record; nothing was re-tested. Rows say when they were last checked. **A row checked more than 7 days
ago is suspect:** re-verify it against the code before you rely on it.

---

## The goal

Joy Creator is a complete creative studio on a phone, not a screen recorder: draw and paint
(JoyBrush), edit video (Studio), make music visuals (VisLab), build and puppet characters (SpriteLab,
Avatar), record (Capture), with Joybot as the helper who knows all of it.

- **Easy enough that iPhone fans like it.** One-handed, phone-first, every feature findable.
- **Free forever.** No ads, no subscription, no watermark, no export paywall. AI is bring-your-own-key at zero margin.
- **Free of FadCam.** Every FadCam-derived part is rebuilt or replaced, so Joy Creator stands on its own,
  legally and in how it feels.

## The milestones: how we chew this

The owner's order: finish and polish every wing, wire them together, then rebuild the front door,
then show it off. M3 runs alongside everything.

| | Milestone | Done when | State |
|---|---|---|---|
| **M0** | **Safe ground** | No unsaved work anywhere; one main line (`joy-creator`) holds everything; the clutter is archived; STATE.md is true | 🟡 one main line (HYG-2) and the folder renamed (HYG-4); open: last rescue pieces, worktree and branch clutter, a whole-product STATE pass |
| **M1** | **Every wing finished and polished** | Each wing's open list is empty or explicitly parked; every feature is phone-proven and has its STATE row | 🔨 every wing still has an open list; much is built and waiting for phone proof or the owner's look |
| **M2** | **One front door** | A first-time user knows at a glance what they can make, reaches every feature from the lobby, and nothing feels like FadCam | 🟡 audit done, pieces landed; the redesign question is S18 |
| **M3** | **Free of FadCam** | Every FadCam-derived screen and class is rebuilt, replaced or cut; licence position confirmed | 🟡 inventory done, cloud parts cut, features partly folded in |
| **M4** | **Show it** | Play build, store listing, website, demo recordings, launch | 🟡 Play candidate and website draft exist; accounts and owner items block the rest |

## Status key

| | Means |
|---|---|
| ✅ | Done and proven on a phone (the row says whether the owner or an agent proved it); a job with no phone part, such as a report or a PC chore, says so |
| 🟡 | Built: compiles and its tests pass; phone test owed |
| 🔨 | In progress: claimed on [BOARD.md](BOARD.md) by a named session |
| ⬜ | Not started: ready to pick up |
| ⛔ | Blocked: the row names the blocker |
| ❓ | Unverified: a doc claims it, nobody has checked the current code |

---

## Waiting on the owner

Each of these needs the owner and nobody else. The lead's recommendation comes first where there is one.

| # | Decision or action | Recommendation | Unblocks |
|---|---|---|---|
| S1 | **Confirm the permanent app ID before the first upload** (changing it later loses every user). The Play build is already set to `cc.joycreator.app` | `cc.joycreator.app`: it matches JoyBrush's code name `cc.joycreator.joybrush` | [SHOW-1](jobs/SHOW-1_play_build.md), [FREE-2](jobs/FREE-2_names_and_ids.md) |
| S3 | **Rotate the old AI key and move `tasks/api.txt` out of the project folder.** Git now ignores the file and a hook refuses keys, but the old key still needs replacing | Keep the new one in a password manager | safety |
| S4 | Confirm the contact email, read the README and privacy drafts, switch on GitHub Pages; a support-page link if you want one ([your clicks](store/OWNER_CLICKS.md)) | `studio@joycreator.cc` is a stand-in: confirm it receives mail | [SHOW-2](jobs/SHOW-2_store_and_legal.md) |
| S5 | Paste the intro text approved on 9-09 (it was never saved to the repo), or ask a session to draft one for you to edit | | [DOOR-3](jobs/DOOR-3_first_run.md) |
| S6 | Google Play developer account, a public developer email, 12 closed testers, and a backup of the upload key. The 11-21 closed-test date has passed | Start now: these cost only calendar time | [SHOW-2](jobs/SHOW-2_store_and_legal.md), [SHOW-1](jobs/SHOW-1_play_build.md) |
| S8 | JoyBrush: try Proto Pencil 2 against your pencil references and say what still differs (the older Pencil Tuner comparison was never done) | Low priority | JoyBrush pencil |
| S9 | Two app wording and colour calls: the Camera label, and the Smart Detection chip colours (Remote ring colours **decided 11-15: rings B**) | | [UI-1](jobs/UI-1_app_ui_leftovers.md), [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) |
| S10 | OK to remove 11 FadCam classes nothing calls and 4 unused drawables, once their replacements are proven | Yes, in one pass | [FREE-1](jobs/FREE-1_fadcam_inventory.md) |
| S11 | Puppets: a screenshot of the overlapping corner widget; and do you miss an "Everything" chip? | | [ANI-1](jobs/ANI-1_puppets_and_sprites.md) |
| S12 | Try the Studio transitions and VisLab's 16 effects in Studio; say "signed off" or name the bad ones | | [STU-1](jobs/STU-1_studio_phone_backlog.md), [VisLab roadmap](VISLAB_ROADMAP.md) |
| S14 | Joybot: an OpenRouter key on the PC for the live free-model test (or about $10 credit for four models) | Key in an environment variable, never in a file | [BOT-3](jobs/BOT-3_joybot_trust.md), [BOT-1](jobs/BOT-1_joybot_owed.md) |
| S15 | Joybot paid pictures: confirm the defaults (built: FLUX.2 Klein with the price on the button), ask before every paid picture, read replies aloud | Klein; always ask (a "don't ask under 5¢" switch); read-aloud off | [BOT-4](jobs/BOT-4_joybot_reach.md) |
| S16 | Joybot: try him with your own voice (hands-free loop) and, when you have API credit, with OpenAI | | [BOT-1](jobs/BOT-1_joybot_owed.md) |
| S17 | Joybot: ask Anthropic (in writing) whether Joy Creator may start a person's own Claude Code on their own computer, so they can talk to it from Joybot. Their terms forbid apps routing requests through Pro/Max plans "on behalf of their users"; this case isn't addressed | Ask before building that half; everything else in BOT-6 doesn't need it | [BOT-6](jobs/BOT-6_bring_your_own_ai.md) |
| S18 | Front door: since your 11-14 call (no full makeover; connect everything; room reels), either pick parts from `tasks/design/UI-Front-door-picks_20261028.html` or say "no pick, build the reels" | Direction 1 ("Marquee, made clear") is the smallest step | [DOOR-2](jobs/DOOR-2_lobby_landing.md) |
| S21 | JoyBrush papers: paint with the 40 full-size papers and flag each one (Keep / Maybe a pack / Don't like) | The app carries about 184 MB of paper until you pick | [JB-PAPER-RES](jobs/JB-PAPER-RES_resolution_evaluation.md), [SHOW-1](jobs/SHOW-1_play_build.md) |
| S22 | Studio transitions that overlap: do the outgoing clip's captions end where the clip ends, or where the blend starts? | | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |
| S23 | Studio paths: picks A to E on [the page](design/UI-Path-options.html); paths stay switched off until picked | No rush | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |
| S24 | The TextLab wing's real name (needed before store text) | | [TEXT-1](jobs/TEXT-1_textlab.md) |
| S25 | VisLab looks: should a look's sprite pictures live in your Joy Creator folder? Today a reinstall or new phone can lose them | Yes, the folder | [SAFE-1](jobs/SAFE-1_work_loss.md) |

Answered and taken off this list (rulings live on the cards): Avatar-only week lifted, coarser water grid declined, agent test videos may be erased (all 12-06); S2 folder name (10-27), S13 Joybot sprite sheet (arrived 11-13),
S19 cut FadCam's cloud and promo parts (10-28), S20 fold FadCam's extras in and rebrand them (10-28,
[FREE-1](jobs/FREE-1_fadcam_inventory.md), [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md)). S7 (paper sourcing) was overtaken by S21.
Phone looks and hands-on tries owed on single features are in each job's "Next step" cell, not here.

---

## Jobs

One line per job. The card holds the detail. "Owner" is the session or harness that holds the job;
"open" means anyone may claim it on the BOARD.

### M0 Safe ground

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| [HYG-1](jobs/HYG-1_main_folder_rescue.md) | Land the unsaved work from the main folder and bring the folder back in step with GitHub | 🟡 folder brought back in step 10-28; timeline marks, 10-18 audit and design records landed. Brush tuft-tuning files and some staged tween review files are still only on the rescue branch | open | JoyBrush lane: land or record as obsolete the tuft-tuning files and the staged TWEEN review files | 12-05 |
| [HYG-2](jobs/HYG-2_one_main_line.md) | One main line: JoyBrush integrated onto `joy-creator` | ✅ landed 10-30 (device receipt on the card; agent) | Engine Lead | Done; `joy-creator` is the base. Paper evaluation pack remains isolated. | 12-05 |
| [HYG-3](jobs/HYG-3_cleanup.md) | Clean up: archive stale docs, remove tracked junk, audit worktrees and local branches, OpenCode leftovers | 🟡 partly done: old docs and specs archived (10-28, 11-24), 45 worktrees and 203 landed branches removed (11-23), local-only work pushed to backup branches (11-23, 11-27). Today: 60 worktrees, 502 local branches | open | Rule on the unlanded backup branches; remove landed branches and idle worktrees; tracked logs and root pictures; temp folders | 12-05 |
| [HYG-4](jobs/HYG-4_rename_folder.md) | Rename the project folder away from "Screenrecorder/FadCam" | ✅ done 10-27 (a PC job, no phone proof applies); the commit guard the rename silently switched off was repointed and tested 11-13 | lead | Done | 12-05 |
| [BUILD-SPEED](jobs/BUILD-SPEED_cloud_builds.md) | Cloud builds and downloads stop being the wait for work sessions (a tool, nothing in the app) | ✅ landed 12-08: debug downloads a few MB instead of 295, same commit never built twice, builds faster | done | Watch it in daily use | 12-08 |
| [HYG-5](jobs/HYG-5_state_sync.md) | Make STATE.md true: every shipped feature has a row, a proof level and a help mapping | 🟡 five passes (10-27, 11-04, 11-23, 11-28, 12-05 reconcile) plus lanes' own rows. 12-05 help sweep: all 72 help-pending rows mapped. 12-06: Avatar checklist row and four stale wordings fixed against the code. No whole-product pass since 09-09 | open | Whole-product pass against the code; re-prove inherited "~" rows; fix stale rows | 12-06 |

### M1 Every wing finished and polished

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| **JB** | **JoyBrush**: see [its roadmap](joybrush/ROADMAP.md) | Recently landed (12-05: oil heap), owner proof mostly owed: paint selections, every paper with flags, on-brand surfaces, brush button drag, ordinary brushes, symmetry, Unibrush (on since 10-31), PSD and SVG export | JoyBrush lanes (Codex gone since 11-28; its work is with Claude lanes) | Owner looks; live capture source, tween live, Slice/Smudge, lines over realistic paint, Unibrush recovery and Note 20; reconcile the wing roadmap's old owners | 12-05 |
| **VIS** | **VisLab**: see [its roadmap](VISLAB_ROADMAP.md). R1-R16 built and agent-tested on the Note 9 (10-27/28). Since: review fixes V1-V5 (11-13; export re-tried on the Fold 11-15), packs, GPU export of looks matching the preview, a look's own key knobs and performing avatars in a look (12-04) | 🟡 | open (the 10-28 VisLab claim is stale) | Owner tries and signs off; Note 9 before/after for the GPU export; phone checks of the 12-04 builds; sprite particles not wired; owed audits R1/R2 and heat test | 12-05 |
| [ATLAS-SOLID](jobs/ATLAS-SOLID_never_refuse.md) | JoyBrush: realistic paint never stops an artist for a technical reason (full paint room, far marks, taps, error text, lost tiles) | 🟡 landed and agent phone-checked: old paint sets instead of refusing, wet sheet (also on editable-line layers), lost-square cause found and fixed (11-15), lighter saves and opens, load split (Note 9, 11-28). Owner's long session never recorded | open (11-13 and 11-28 claims stale) | Owner's long paint on Note 9 and Note 20; raise the paint room; atlas memory admission; wash wider than screen; water speed; rest on the card | 12-05 |
| [OIL-KNIFE](jobs/OIL-KNIFE_real_knife_and_glop.md) | JoyBrush: a palette knife that handles like a real one (lay, break, cut, carve by how it is held) and oil that pulls where strokes cross | 🔨 soft passage, Knife 3 first build, varied hairs and colour pull on `joy-creator` (agent Note 9). Thick paint heaped ahead and squeezed at the flanks LANDED 12-05 (on by default, Picked up flat selectable; about 4-17 % more work over heaped paint, first build 20-55 %; Impasto flat misses the heaped-ahead bar). Knife parked by the owner | open | owner look at the heap; owner looks at crossings and varied hairs; Knife 3 by his rulings; hover outline never seen | 12-05 |
| [SEL-PAINT](jobs/SEL-PAINT_move_copy_paint.md) | JoyBrush Select picks up PAINT, not only editable lines: move, flip, scale, turn, duplicate, copy/cut/paste, fill, delete, each one undo step; box select beside the lasso (owner report 12-04: "could not move or copy the selection") | 🟡 landed 12-05 (`7a0bd4cb9`): cloud tests, emulator benches, and Note 9 benches agent-passed 12-05 (paint 11/11, lines 26/26; synthetic pen; box select host-tested only) | open (Select parity session, finished) | Owner's try on the Note 20; paint crossing editable lines, paint clip, dim the rest, Bend on the ring, copy to other apps | 12-05 |
| [TWEEN-LIVE](jobs/TWEEN-LIVE_play_and_export_tweens.md) | JoyBrush tweens you can see: a frame's "Tween to next frame" toggle, in-betweens drawn live when the clip plays and in GIF / PNG frames / sprite sheet export (JoyBrush L8) | 🟡 12-08 Note 9 probe PASSED on the landed fix: playing shows each in-between, the loop reuses kept ones, a second is kept, Stop frees all, GIF / PNG frames / sprite sheet each carry the 3 in-betweens, exact match to a real edit, 1335 saved files untouched ([evidence](joybrush/evidence/tween-live-20261208/)). Fixed: drawing an in-between used to stop playback and wipe the kept ones. Owner look owed; tick box, Play-all export still to build | "Tween live fix 2" (12-08) | Rest of the card an agent can prove: controls and strip colour, export cases, lifetime | 12-08 |
| [MEDIA-SPEED](jobs/MEDIA-SPEED_large_brushes.md) | JoyBrush: large oil and water brushes much faster (owner 10-31: wants 10 to 20 times) | 🟡 landed 10-31: big oil about 4 to 8 times faster, 380 and 512 px no longer refused, sharp turns fold (agent Note 9; owner approved turns). Target not reached; water at 256 px still 53 to 66 ms a frame (12-05). 12-05 evening: two exact byte savings in the water bought no speed (not landed); with all the water sums removed it would only be 1.3-1.4x faster, so 10-20x needs fewer cells or lighter numbers, which change the look (card) | open | Media speed 3 paint-only copy: no gain on the Note 9, not landed (12-06); watercolour wash seam at y=1536 px FIXED and landed 12-07 (water cull ring too narrow; Note 9 bench: seam gone, frame times unchanged; card); find speed without changing the look; big knives; 512 px oil; cold first stroke; Note 20 | 12-06 |
| [JB-PAPER-RES](jobs/JB-PAPER-RES_resolution_evaluation.md) | JoyBrush papers: which ship, at what texture size, which become packs | 🟡 12-05 landed: all 40 kept papers full size in the app (about 184 MB of paper, on purpose) with a one-tap flag per paper; host tests and cloud emulator; 12-05 Note 9 agent: flags, badge, Only flagged, picks file and Share pass (not painted on) | open (owner's turn) | Owner paints and flags; remove, pack or shrink by his picks; phone decode of grey JPEG heights; final ids; brush and save/export checks | 12-05 |
| [BRUSH-DRAG](jobs/BRUSH-DRAG_brush_button_drag_and_vector_defaults.md) | JoyBrush: drag the brush button up/down for its size, sideways onto the drawing to pick a colour (back = size again); every Unibrush brush makes editable lines by default (owner 12-04) | 🟡 landed 12-05: cloud tests, emulator, Note 9 agent check (all 22 Unibrush modes stay lines and redraw pixel-identical; drag by synthetic finger). Fill pen still makes pixels | open | Owner try with finger and S Pen; time editing a very large soft line; Fill pen as lines (engine job); smudge split | 12-05 |
| [BRUSH-UI](jobs/BRUSH-UI_one_brush_editor.md) | JoyBrush: one brush editor for every brush, a standard live test stroke, a true hover outline, oil taper, readable Unibrush settings (owner hands-on 11-14) | 🟡 one shared editor and live stage built (11-14 picks, 11-27 mockup), test stroke, oil taper, underpaint (owner picked 11-28), Note 9 shots 11-28 (agent); hover outline from the real footprint built 11-27 | open | Owner try with the S Pen; hover and picture-tip stroke check with a real pen; "pattern has to be set" refusal not found; wet oil spread on stage; rest on the card | 12-05 |
| [BRUSH-IMPORT](jobs/BRUSH-IMPORT_bring_in_brushes.md) | Bring Photoshop, Procreate, Krita and MyPaint brushes into JoyBrush (JBX-18) | 🟡 Import button, own-folder brush files and Imported shelf on joy-creator; Photoshop, MyPaint and Krita agent-proven on Note 9/tablet (11-13/14); "not a brush file" message passes on the Note 9 (12-05); pack brushes built 12-04, the PACK-1 open crash that blocked their phone check is fixed (12-05), check still owed **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** a pack brush is on the shelf and can be chosen. | open | Krita fast strokes vanishing; a real Procreate file; two more Krita sets (owner download); pack brushes on the phone; owner try | 12-08 |
| [UI-JBRAND](jobs/UI-JBRAND_joybrush_on_brand.md) | JoyBrush on brand: every drawer, sheet, menu and picker in graffiti glass with a soft shadow, house type, a brush-swash "chosen" (gradient fallback), an icon brush shelf, the brush button as its category icon on your colour, Joybot top right with the menu in his panel, one rule for ✕ / ✓ / Cancel / Done, and a Look sheet for the calls the owner makes on the phone | 🟡 built on joy-creator with ART-1's art wired and messages through the dialog kit (12-05); cloud emulator; agent Note 9 check 12-04 (shelf, panel, tilt pad, water gauge). Owner look on the phone owed | open | Owner look and Look-sheet trims; real S Pen water stroke and real tilt; layer options ✕/✓ check; chat inside Joybot's panel; help mapping | 12-05 |
| [ART-1](jobs/ART-1_fable_joybrush_art.md) | JoyBrush's art by a Fable 5.2 specialist, "stunning and award winning": brush-category icons (tip over its mark, invert when chosen), the chosen swash in variants, palette, watercolour drop, wedge | 🟡 owner picked 12-05; art, seven icon redraws and the rope-lasso Select icon exported, wired and on joy-creator; seen in the app on the cloud emulator, no phone proof recorded **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** some Unibrush shelf previews blank there; check on the Note 9. | "JoyBrush art" (delivered) | Owner look on the phone; selection row's brush icon (Select lane); further icons or palette hole only if he asks | 12-08 |
| [STU-1](jobs/STU-1_studio_phone_backlog.md) | Studio: phone-test backlog (undo after reopening, adjustment layers really applying, bend and corner pin, single-frame export) | 🟡 agent-proven on the Note 9 (10-27 to 11-28): undo after reopening, adjustment layers, single-frame export, text bend preview, ducking in the editor, Fit to width, picture-in-picture sound, ping-pong. Rest unproven | open | 12-08: paused text effect fixed and Note 9 proven (it was still broken on the phone); 12-04 envelope Clear, fade undo, caption eye, motion label pass on the Note 9. 12-09: corner pin passes on the Note 9 (text, picture, flipped sprite; export matches preview); ducked export measured to follow the envelope (owner listen owed). Left: transition types, rest of STU-C6, Neon flicker entrance preview vs export (STU-1g) | 12-09 |
| [STU-2](jobs/STU-2_slide_preview_after_undo.md) | Studio orphan: after an undo the preview keeps showing a removed slide | 🟡 landed 10-28 (77d27970c, 1a7a8637e), agent-checked on the Note 9; text-layer undo re-checked 11-04. The owner's exact case (a Joybot title slide) is not tried | open | Owner (or an agent with an AI key): Joybot title slide, Undo, Redo; also undo a volume or colour change without the playhead moving | 12-05 |
| [STU-3](jobs/STU-3_timeline_marks.md) | Studio: timeline bookmarks and regions (named marks, In/Out regions, loop, region export) | 🟡 landed 10-28 (b3c2b23b0), agent-passed on the Note 9; Joybot add_marker switched on 11-10; more marks tools since (12-03/04, cloud emulator or host tests only) **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** rename, undo/redo, region, loop and reopen work; region export cannot run there. | open | Owner tries it; phone re-check of loop, region export, rename, reopen, undo after the 12-04 changes; add_marker plus Undo through the bridge | 12-08 |
| [STU-4](jobs/STU-4_studio_sweep_leftovers.md) | Studio sweep leftovers (caption motion, caption eye and outline, Invert on images, Puppet RECORDING tab, sprite Lanes pills, audio envelope) | 🟡 items fixed and built (11-10 to 12-04), many agent-checked on phone or tablet; 11-15 struck words and cut silences jump in playback and export (Note 9). Some phone checks and two tablet faults open. 12-05 Note 9: 🔴 **a sound-only project draws no timeline**; 🔴 a busy project's one-frame export had black sides (cause not isolated); F1 (tap on a cut handle) still there; puppet tab column and Invert on a picture pass | open | 12-07 landed and Note 9 proven: sound clip drawn (sound-only too) and its ruler lined up, F1 cut-handle tap, single frame past the first item full size, busy frame no black sides, share-in progress line, no-film 9:16 preview. 12-08: sound-only scrub fixed and Note 9 proven (bac3a862b); envelope Clear, caption eye, motion label pass on the Note 9. 12-08: transcript drawer sideways landed (Note 9 agent pass: full height, search works). Left: sideways Lanes pills (owner, rotation); Joybot mark undo; popover/rows pick; wide shape with many tracks pushes the tool row off | 12-08 |
| [STU-5](jobs/STU-5_studio_structure_and_primitives.md) | Studio structure (one time authority, one snapping authority, export speed) and new primitives (paths, text on a path) | 🟡 one time authority for export (Note 9 agent A/B 11-12) and preview (11-24); one snapping authority (11-24); ripple line on (12-05) and picture-only length fix (emulator). Paths built hidden. Transitions overlap (choice A): switched on and landed 12-08 (cloud, emulator, Note 9 agent pass; older clock stays a per-project tick box) | open | Phone checks (preview timing, snapping, ripple, picture-only); owner look at the overlap and the outgoing-caption pick (S22); markers in the migration; D9/D11, E5; owner ripple and path picks; export speed | 12-08 |
| [UI-TOPBAR](jobs/UI-TOPBAR_studio_top_bar_in_play_row.md) | Studio: on a tablet and on a phone held sideways, Back, pin and title sit at the start of the play row and Export and Joybot at its end (the owner's direction 4); the upright phone is unchanged | 🟡 built 11-28; emulator-checked on phone and tablet, upright and sideways; long names and the emptied bar tidied the same day. Note 9 look owed **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** sideways play row correct. | open | Note 9 sideways look; side drawers at the screen top checked on a tablet | 12-08 |
| [STU-6](jobs/STU-6_effect_swatches_and_textlab_generators.md) | Studio effects: a picture for every effect (the picker is a grid, each stack card shows a live swatch) and TextLab's pieces as new effects (Tiles, Cells, Halftone, Brushed metal, Chipped wear, Caustics, Glitter; over video: Burn away, Stained glass, LED board, Flag wave, Steamed glass) | 🟡 all three steps built 11-23; on the Note 9 all twelve new picker tiles draw, and 12-05 all twelve draw on an adjustment layer with a matching exported frame (agent). Frame times unmeasured | open | Playback frame times (Steamed Glass first); owner look | 12-05 |
| [STU-7](jobs/STU-7_motion_blur.md) | Studio motion blur: keyframed items, puppets, avatars, effect layers and optical flow for filmed video; Note 9 floor. Also advances the shared GPU compositor. | 🟡 visible since 11-28: item blur with keyframes and long trails, character blur, effect-layer card (12-05, emulator), **filmed video with long trails (12-08: preview matches the export; Note 9 plain 0.07%, crop 0.38%, loop 0.07% off the trail export; transitions stay sharp across the blend)**. **12-09: characters blur the same on the Note 9 as on the emulator (0.00%).** Parts proven on the Note 9; effect-layer card not all | open ([channel](motionblur/CHANNEL.md)) | Note 9 re-time; A/B, help, owner look | 12-09 |
| [STU-7 step 2](jobs/STU-7_motion_blur.md) | **Everything in one GL compositor ("True layer order")**: every layer (video, pictures, titles, sprites, PiP, effect layers) drawn in lane order in one GL pass, with preview and export agreeing. Owner 11-28: never done before, now owned by the Motion blur session. Needed by effect-layer Motion Blur. | 🟡 S1-S9 done: shared route rule, ordered export and preview, new projects start in true order. 12-05 agent check on the Note 9: paused preview matches the export (0.53% off; old order 9.5%) and a lobby project saves true order. **12-08: a sped clip (e.g. 2x) draws in true order too** (Note 9: preview 0.53% off the true-order export, right frame). **12-09: transitions per piece: only the blend keeps the old order** (Note 9: past the blend the preview is 0.12% off the true-order export (old order 9.12%), inside it the pictures match (0.0%); on the old app build the same test fails (true = old export).) | open | Owner look; then two PiPs, loops, sped PiP, waveforms, animated titles and sprites live | 12-09 |
| [STU-VOICE](jobs/STU-VOICE_note9_cleanup.md) | Studio Voice: one-tap cached dialogue cleanup (audio drawer, Clean) | ✅ landed 11-23 (fcfd4a86e); **phone fix landed 12-08 (854657c41)**: own native speech cleaner replaces FFmpegKit's broken arnndn. Note 9: rain gap 8.9 → 32.7 dB (same as PC), undo, cache, late trim, cancel pass; cloud studio suite 175/0 | done (agent) | Owner listens to a real noisy recording on the Note 20; switch-away, 5.1 and low storage checked 12-08 | 12-08 |
| [AVA-1](jobs/AVA-1_avatar_studio_redesign.md) | Avatar Studio redesign: one room to rig a whole character or a face (layered file, sheet or one drawing in; pins guessed; drag and talk to perform; drops into Studio). Web pilot first, then the phone | 🔨 web pilot through round 21 (characters; scenes inside Perform; export sheet), checked on the Note 9 in Chrome. **Ships in Joy Creator (owner, 11-22: "Avatar Studio will ship in Joy Creator"); no longer hidden for launch.** **The phone room is built and landed on `joy-creator` (slices 1, 2, 2b, 3), about 168 of 197 points ([PROGRESS](avatar/PROGRESS.md)); 12-05 Note 9: 🔴 the lobby's Open on a scene shows Android's "Open with" instead of the room. 12-05 the Avatar solid pass made it solid on the cloud emulator (Studio faults, scenes into Studio with the camera, haze and wind and a real video file, room parity, the look measured by `LookSweep`, and a dialog kit bug that made every pop-up list untappable); today's work is NOT yet tried on a phone (an agent tried the 11-28 room on the Note 9, [record](screens/AVA-PHONE_20261128/README.md)); the Note 9 run and the owner's look are owed.** Phone spec written 11-23 ([tasks/avatar/AVA_PHONE_SPEC.md](avatar/AVA_PHONE_SPEC.md): screens, ONE shared character and scene file with the owner's landmark model and its round-trip tests, port map, Video Studio reuse, slices) | open (the 12-05 "Avatar solid" lead is gone; claim released 12-06) | 43 of 43 on the Note 9 (12-06); next: the owner's Note 20 hands-on pass; parity leftovers ([PARITY](avatar/PARITY.md)) and the audit items still open on the card | 12-06 |
| [FACE-1](jobs/FACE-1_face_capture.md) | Face capture: your face drives the character (a wink, one raised brow, a half smile, the jaw apart from the lips, lean), one tap for a neutral face, a small private preview, recorded in passes. Part of Avatar Studio | 🔨 engine proven with the owner's face on the Note 9 bench and pilot (11-22). In the phone room since 11-27 (face row, Walk with your face, Puff, face pins, mask); room checked by cloud emulator, camera start only on the Note 9 (agent, 11-28) | open (with AVA-1; old claim released 12-06) | Live face in the phone room on the Note 9; one-sided smile from mouth points; From video and Studio Record onto the new engine and passes; rest on the card | 12-05 |
| [FACE-2](jobs/FACE-2_face_mask_and_poses.md) | A face mask and expression poses: put a mask on each drawing of a head once (mostly guessed for you), pose a few expressions yourself, and your face drives any creature at every angle and in between. Part of Avatar Studio, after FACE-1 | 🟡 all four stages in the web pilot (`84fe631bb`, timed on the Note 9 in Chrome); phone room plays the mask from your face (`04fa621b6`, matched to the pilot, no phone proof). Making and posing a mask is pilot only. Head-turn fault he reported fixed 11-27 | open (with AVA-1) | Owner's verdict; format addition agreed and written into AVA_FORMAT; mask making and posing on the phone | 12-05 |
| [SHRUG-1](jobs/SHRUG-1_shoulder_shrugs.md) | Shoulder shrugs from the camera: shrug and the character shrugs with you, one side or both (the owner's ask, 11-22). Part of Avatar Studio, beside FACE-1 | 🟡 web pilot approved by the owner on the Note 9 in Chrome ("That looks good", 11-22). Phone room version landed 11-27 (`a5a1337fc`, sensitivity slider); Note 9 agent 12-05: the Shrug section and its Try slider work; never a real shrug in the app | open | A real shrug in the phone room on the Note 9 with the body model's cost; drift after a one-sided shrug and half shrug from a head tilt | 12-05 |
| [ANI-1](jobs/ANI-1_puppets_and_sprites.md) | Puppets, sprites, SpriteLab and Avatar: prove puppeteering on a phone, close the finish ledger, give sprites their missing doors | 🟡 on devices (agent): pins, keyed pin, live take, the collapse fix (Note 9, 11-28); dangle swing and grab bar (tablet). 12-05 Note 9: sheets from other projects, names on the tape, pin follows voice and the flipped-sprite bend fix pass; 🔴 **a lone Dangle pin with one other pin turns the whole figure sideways** 12-05: SpriteLab opens on Grid and slicing, number pills drag in all four directions without losing the finger, wallpaper behind the sheet (cloud emulator and Note 9: real drags in all four directions, one undo per drag). | open | Lone Dangle fixed and landed (12-06, upright on the Note 9); next: a live swing take, tape drags, bone tap, replay of a moved keyed pin, grab bar; finish ledger C5/C6; owner's S11 | 12-06 |
| [BOT-1](jobs/BOT-1_joybot_owed.md) | Joybot: finish and prove what is built (JoyBrush room's wrong buttons, the owed phone checks, STATE rows, honest "can't do that") | 🟡 JoyBrush buttons, all six audit checks, chat colours and list_items agent-proven on the Note 9 (10-28); STATE rows and honest "I can't" built. add_marker switched on 11-10, its undo not phone-checked. Remaining phone checks need an AI key | open | With a key (S14): free-model fallback, borrowed eyes, add_media, relink, ducking, add_marker undo; offline wording; owner voice and OpenAI checks (S16) | 12-05 |
| [BOT-2](jobs/BOT-2_joybot_everywhere.md) | Joybot everywhere and findable: help for every STATE feature, ideas in every room, hover labels, empty-state copy | 🟡 help for the wings, Capture and Settings, "Did you know?" tips (68), "What can I do here?", room ideas that read the drawing: built, harness-tested; help asked in app on the Note 9 11-16 (agent). 12-05: 56 new and 23 corrected topics for the help-pending STATE rows, cloud-tested, not asked on a phone **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** five help answers right with no AI; Joybot opens in six rooms; VisLab/TextLab wording fixed on a branch; the Library has no Joybot button. | open | Ask the new answers on a phone; send the AI only the help that fits the question; check each room's idea buttons on a phone; Avatar room Joybot button; Capture has no Joybot button; mouse/S Pen hover look | 12-08 |
| [BOT-3](jobs/BOT-3_joybot_trust.md) | Joybot you can trust: "done" checked against real changes, resumable VisLab/JoyBrush jobs, live free-model benchmark, edits against a revision | 🟡 honest-by-change ledger, resume in VisLab/JoyBrush, Director review, size budget, Studio "project changed, re-reading" guard, and the owner's sprite-animation refusal fix (12-05): cloud/harness tested, bench 71/71; 12-05 Note 9: the sprite animation and the "yes" follow-up pass with a free model; the rest not phone-checked | open | Live free-model benchmark (S14); phone checks with a live model; revision guard for VisLab/JoyBrush; read the request-size log | 12-05 |
| [BOT-4](jobs/BOT-4_joybot_reach.md) | Joybot's new reach: naming layers, Capture, deeper JoyBrush/SpriteLab, cross-wing jobs, pictures, recipe triggers, per-step model routing | 🟡 naming (drawers, bars, chips), camera and screen recording, Remote/Detect routes, cell tags and sprite options, recipe offers, per-step models, B-roll index, before/after cards: built and tested off the phone; Remote/Detect routes agent-checked on a tablet | open | Phone checks; deeper JoyBrush; cross-wing jobs; placed/free pictures; sprite background bake and export; Avatar items; rest of naming on the card | 12-05 |
| [BOT-5](jobs/BOT-5_joybot_character.md) | Joybot's character (the owner's sprite sheet) and Joybot as the first-run guide | 🟡 sheet animations, arrival flight, touch, tricks and hover landed 11-15 (agent-seen on Note 9 and tablet; owner OK'd clips). 12-04 calm rest, tumble, notes and flight into pop-ups landed, cloud emulator only. First-run guide is now the owner's own job | open (12-04 claim released 12-06; next sheet v6) | Owner phone look (flick, rest, pencil per key, options, pop-up flight, ring heat); sheet v6; idle fix not seen on a device; fly-to-corner; replace FadCam avatar toggle | 12-05 |
| [BOT-6](jobs/BOT-6_bring_your_own_ai.md) | Bring your own AI: pair Claude Code, Codex, OpenCode or Hermes with the phone over Wi-Fi or USB (a stylish Joybot QR + code); they get every Joybot tool and can be talked to from Joybot. Nothing runs on our side | 🟡 tools half built 10-28 (pairing screen, QR, MCP door, connect-an-AI chat; PC tests and Note 9 over USB, agent). 11-13: a bridged session leaves a trail and review card (bench only). 12-05: talk half built inside Joybot's chat for OpenCode and Hermes ("talk to OpenCode"; bench with pretend agents over the real door 18/18); Claude Code and Codex told plainly why not yet | open | Talk half seen working on the Note 9 with a pretend OpenCode (12-06); a real Claude Code/Codex/OpenCode/Hermes run (owner's own login); door half on the phone; Claude Code talk waits on S17, Codex on written terms; pairing design page | 12-06 |
| [BOT-7](jobs/BOT-7_lobby_wizard_and_room_colours.md) | Joybot in the lobby is your guide: checks before he promises, asks before touching a project you can't see, Create something lands you in the right room set up, colours say where it happens; jokes (first run and tours: the owner's own job) | 🟡 landed 11-15, first pass agent-checked on Note 9 and test Fold; 11-27/28 emulator: 11 of 12 create bubbles land. ICON-1 pictures, six typed tricks and the Tile landing pass on the Note 9 (12-05); the model-picked trick not seen | open | Owner look and OK of Joybot's colours; "Sprite (edit one)" landing; model-picked trick; connected-AI checks | 12-05 |
| [FX-1](jobs/FX-1_joybot_carries_it_between_rooms.md) | Joybot carries your work from one room to the next: sending a board from JoyBrush to Studio or SpriteLab is a show with four moves, skippable, and the real room is live the moment the item lands | 🟡 landed 11-16: four moves from JoyBrush (animation and image boards, whole drawing) and to SpriteLab; agent-seen on Note 9 and Fold. Settings switch landed 11-20 | open | Owner look; tablet, landscape, unfolded Fold; VisLab and TextLab routes need his say on what they show | 12-05 |
| [TEXT-1](jobs/TEXT-1_textlab.md) | **TextLab** (name pending), a new wing: title text that looks like a film poster (chrome, gold, steel, neon, fire), with its own lab; its looks become one-tap styles on any text in Studio, VisLab and JoyBrush | 🟡 room, lobby door, Joybot, Studio titles with look sliders, export, Library, packs and VisLab words built 11-12/13, agent-checked on Note 9; Codex audit fixes 11-15 built. 12-05 Note 9 agent: new look, Save, video export and the Studio round trip pass; two small faults (Library label and thumbnail, Studio's Look row stays on the old look). Owner has not tried it. [Wing roadmap](TEXTLAB_ROADMAP.md) 12-05 finish pass: unsaved work, Joybot pick and pack opening fixed and Note 9 checked; wrong-name-on-Save fixed (phone recheck owed) | open | 12-08 landed after a Note 9 agent pass: lobby card says TEXTLAB LOOK and plays its sheet, Studio's Look row follows a look picked in the room, pack count "1 title look", name-on-Save fix rechecked, the room's checks run in the cloud. Left: owner's look verdicts, name and phone try; Library card's own Export and Rename on the phone; look quality (Fable look specialist); fonts (needs his yes); VisLab emitter, JoyBrush text, hand-drawn ink | 12-08 |
| [PACK-1](jobs/PACK-1_joypacks.md) | **Joy packs**: one `.joypack` file brings looks (and later brushes, papers, fonts, VisLab pieces and more) into the app, from us or from anyone; releases in waves; selling later | 🟡 format, built-in packs, install, VisLab/Studio readers (agent-checked on Note 9 11-13 with test packs), folder contract (11-24); pack manager and JoyBrush pack brushes built 12-03/04. 12-05 Note 9: 🔴 **opening any .joypack crashes the app**; manager list, Remove and Put back pass. Crash fixed later on 12-05; install, update, again and older pass on the Note 9 **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** a pack installs and can be removed and put back; "1 brushes" wording fixed on a branch. | open | Pack brushes on the phone; owner's first try; JoyBrush papers/palettes; VisLab element packs; help mapping; signing and shop (owner) | 12-08 |
| [UI-DIALOGS](jobs/UI-DIALOGS_joybot_dialogs.md) | One look for every pop-up, with Joybot built in: frosted graffiti card with a slanted title tab, slanted buttons (no grey), Joybot never over words, his pose and arrival by kind, every screen shape | 🟡 kit, lists, menus, toasts, sheets, JoyBrush bridge, flight and the no-keyline/chip rulings on joy-creator. 12-08: typing works in pop-ups (it never opened the keyboard), pop-ups and sheets sit above it, banner Joybot whole (Note 9 + cloud emulator). Owner's Note 9 look owed | open | Explicit kinds and before/after shots per screen; heat shimmer; glass look on Android 12+; 12-08 real-route pass: all 122 text boxes tried, table on the card; 12-08 later: the five leftover boxes done on the Note 9 (row 14 dead tap fixed, keyboard now leaves with a closed pop-up); owner Note 9 look | 12-08 |
| [TAB-1](jobs/TAB-1_every_screen_size.md) | Every screen size: tablets, landscape and wide screens; Studio drawers become side panels when there is room (owner 11-13) | 🟡 the owner's wide-screen picks built 11-15 (tablet-checked, agent); Joybot's chat beside the work in every room 12-04/05; VisLab's editor on wide windows never shrinks the look, desk / tall column 12-05 (cloud emulator, look held still; no real device or model). [Design page](design/UI-TAB1-wide-screens.html) | open | VisLab (moving look) on a real tablet or the Note 9; two bottom panels on an upright tablet; floating layer column; four-size screenshot list and STATE sizes per wing; cloud-job 12-03 layout fixes on a phone; owner's lobby rethink | 12-05 |
| [UI-1](jobs/UI-1_app_ui_leftovers.md) | App UI leftovers from the two retired UI sessions (sidebars, fullscreen preview, What's New, update sheets, five legacy-themed screens, watermark text) | 🟡 text, sidebar, theme restyles done; watermark proven on phone and tablet; landscape Home and fullscreen preview restyled (11-15, test Fold); Remote ring colours built; 12-04 old names and overlay switch fix; 12-08 mode popup and update sheets already in the house look (code), fullscreen preview mascot replaced by Joybot; 12-09 fullscreen preview Note 9-proved and its hold fixed (a leftover zoom made every hold do nothing) | open | Phone looks: revoked-overlay switch, translated screen; owner: Camera label, detection chip colours; JoybotSwitch | 12-09 |
| [ICON-1](jobs/ICON-1_icons_rooms_tools_boards.md) | Icons for every room, every thing you can make, and JoyBrush's tools and boards | 🟡 owner picked 12-04 and the seven redraws 12-05; 31 drawables on joy-creator, worn by the lobby, JoyBrush Tools and Joybot's make list; cloud emulator saw the lobby; no phone proof **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** room screenshot pass, nothing broken seen. | open | Wire remaining screens; draw icons still missing (Setup, Remote, Detect, Space, Recently deleted); owner look on a phone | 12-08 |
| [STYLE-1](jobs/STYLE-1_tickbox_and_palette.md) | Tick boxes for on/off settings; cyan and pink from the shared palette (owner rules 11-21, 11-22) | 🟡 four switch sites converted and accents moved to the palette, host check, cloud build (11-23); not looked at on a phone | open | Owner's call on the Joybot-thumb switch (legacy settings pages); JoyBrush board and selection colours; Avatar leftovers; Note 9 look | 12-05 |
| [HOVER-1](jobs/HOVER-1_hover_labels.md) | Every button gets a hover label (owner rule) | 🟡 app-wide install and sheet coverage on joy-creator (11-23/24); code-built click views: 0 unlabelled by `tools/check_hover_code.py` (12-05, Studio tests 136 pass on the batch); one long-press label seen on the Note 9 (agent) **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** long-press labels show in every room sampled. | open | Note 9 long-press sample in each room (phone unplugged 12-05); plain pop-up windows, custom-drawn canvas controls, Avatar; real mouse or S Pen hover on a phone | 12-08 |
| [PREVIEW-1](jobs/PREVIEW-1_part_previews_everywhere.md) | A tiny preview beside every part, wherever one is listed or picked | 🟡 most pickers built 11-23/24 (sprites, text styles, transitions, grades, avatar lists), VisLab layer and part colour strips 12-04; host check; cloud builds; not looked at on a phone | open | VisLab look strip pictures, text lanes, Unibrush tips, Avatar room tabs (check after 12-05 look work); one phone look per room | 12-05 |
| [SAFE-1](jobs/SAFE-1_work_loss.md) | No way to lose work: every save, delete, move and restart in every wing hunted for loss ([report](audits/work_loss_20261110.md)) | 🟡 passes 11-10/11, 11-12, 11-23 and 11-28 fixed what a PC can prove (kept-copy restore screen and TextLab Save as included); some checks agent-passed on the Note 9 11-12; 12-05 agent Note 9: bring back an earlier copy, same-name export kept, project-from-video survives a kill. SpriteLab, TextLab, VisLab and damaged-drawing phone checks owed **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** "Bring back an earlier copy" works; TextLab folder-away save could not run there. | open | One phone sitting from the report's owed lists; J6 (JoyBrush engine saves); parked: VL3, SP5 reload, X1 | 12-08 |
| [FILE-1](jobs/FILE-1_folder_leftovers.md) | Joy Creator folder and storage leftovers (undo after a Move, Space's "Move unused to Trash", large share-ins, the JoyBrush half) | 🟡 undo after Move (test Fold), large share-in and unused-to-Trash (Note 9) passed; 12-05 Note 9: live export pill passes; 12-07 Note 9: big share-in progress line shows (3.1 GB, counts up), fixed bc800f476; 11-27 Space batch fixes not tried on a phone **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** both real-use checks pass. | open | Two real-use checks; JoyBrush half; later: presets in folder, version history; test leftovers | 12-08 |

#### Stranded cloud-job work from 12-03 (landed on `joy-creator` 12-04, `c4dc3ae23`)

Seventeen `cloud-job/*` runs that had been built but never merged are on `joy-creator`, landed as one squashed commit
after review; the temporary branch `integrate/stranded-20261203` is gone from GitHub. They compiled and their host tests
passed on the integration branch (the Joybot revision guard has no host test of its own); **phone check owed** for every
row. Two further branches were duplicates and were dropped: LumaKey (`47181074616`, the landed STU-G7 version is newer)
and MarkNames (`47239968202`, `MarkStep` already says "3 of 7, Verse (start)"). Merge log and proof list:
[20-integration-20261203](cloud-jobs/results/20-integration-20261203.md). STATE rows are in the 12-03 section of
[STATE.md](STATE.md).

| Run | What the user gets | Belongs to |
|---|---|---|
| `47245909617` | Launcher and shortcut icon pickers offer only the app's own art, not FadCam's joke icons | ICON-1 |
| `47247426330` | Avatar: a picture on every stance button, and "A new stance" creates one (PARITY 25) | AVA-1 |
| `47036521129` | Top/bottom bars keep the right inset when the phone is rotated or folded (job 19) | TAB-1 |
| `47245080622` | Studio object drawer moves into the column on a wide window instead of covering the picture | TAB-1 |
| `47190667556` | JoyBrush exports layers as a Photoshop `.psd` (JBX-19) | JoyBrush roadmap |
| `47244480322` | Studio: trim several selected objects at the playhead at once, one Undo (STU-F4) | STU-1 |
| `47245324580` | Low-bandwidth export asks for H.264 Baseline so old players open it | STU-1 |
| `47246898264` | Puppet column opens short in landscape so it does not cover the picture | TAB-1 |
| `47243940307` | Joybot stops and re-reads when the project changed under it (BOT-3) | BOT-3 |
| `47245440438` | Avatar Perform: "Turn right round" slider and finer turn pads (PARITY 36) | AVA-1 |
| `47246415752` | Avatar Perform: Show-off loop with a voice meter (PARITY 35) | AVA-1 |
| `47239981611` | One live pill in every room for a running recording or export (SHELL-20) | FILE-1 |
| `47241152686` | Brush import says plainly that a picture is not a brush file | JoyBrush roadmap |
| `47178348122` | SpriteLab key eyedropper samples the pixel actually under the finger after reorder/nudge | ANI-1 |
| `47179100287` | Library: a sprite clip loops its frames on its card | ANI-1 |
| `47167592379` | JoyBrush: moving the symmetry line is one Undo step (JBX-04) | JoyBrush roadmap |
| `47164196223` | Joybot: a model for each kind of step (BOT-4) | BOT-4 |

### M2 One front door: the lobby and first run (the owner's biggest worry)

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| [DOOR-1](jobs/DOOR-1_feature_map_audit.md) | Map every feature to the path a user takes to reach it; find the dead ends, the hidden pockets and the FadCam-shaped routes | ✅ report done 10-28 (a code read, not a phone check; the job is the report). Parts are now out of date (new Avatar room, TextLab, 12-03 reach sweep) | none | Nothing here; findings live in DOOR-2, DOOR-4 and FREE-1. [Report](audits/feature_reach_20261028.md) | 12-05 |
| [DOOR-2](jobs/DOOR-2_lobby_landing.md) | The lobby: clear at a glance whether you are here to draw, edit, visualise, animate or record; every room and button honest | 🟡 pieces landed: floor words honest and moving heroes (Note 9, 11-13), sheet and character recents (11-10), two columns on wide screens (11-15), room icons (12-04, emulator). The redesign itself is not started: waits on S18 | open | Owner's S18 picks; room reels (his 11-14 idea); New row (no drawing or music visual); recents cap; see a VisLab look card; tablet landscape faults; STATE §7.5 | 12-05 |
| [DOOR-3](jobs/DOOR-3_first_run.md) | First run: intro, permissions asked where they are used, folder step, a demo project | 🟡 built and agent-checked (Fold, Note 9): permissions asked where used, plain promises instead of the "human" screen, folder step straight after the intro, a demo project (11-15) | open | Owner's intro copy (S5); onboarding and What's New in the Joy Creator theme; a fresh-install pass; STATE §8 | 12-05 |
| [DOOR-4](jobs/DOOR-4_interwoven.md) | Wings that hand work to each other (JoyBrush to an existing Studio project, VisLab and Studio, SpriteLab, the Library showing everything) | 🟡 partly built: JoyBrush to Studio (new or existing project, cloud emulator 11-28), VisLab and Studio, sheets across projects (12-04), characters in Studio and Library. **Studio to JoyBrush and back landed 12-05** (Add image › Paint on this frame in JoyBrush; Back to Studio into the same project; cloud emulator end to end) | open; owner try of send-to-existing and of Paint on this frame | Paint on this frame: round trip opens and returns on the Note 9 (12-06), painted layer needs a pen try; same board sent twice; owner's tries; share-in for drawings and looks; video-less project preview vs export size; rest on the card | 12-06 |
| [HERO-1](jobs/HERO-1_sharp_lobby_hero_clips.md) | Sharp, smooth lobby hero pictures for every wing (owner, 12-05: the 256x144 sheets looked grainy): card-size 30 fps clips, SpriteLab's real sheet live, JoyBrush's sharp still, Studio's own export in moments; old behaviour kept as Settings > Lobby pictures | 🟡 landed 12-05: VisLab, TextLab, Studio (a, d), SpriteLab, Avatar, JoyBrush, setting; cloud tests green; Note 9 agent-checked (clips play, Avatar clip not black, open time and memory unchanged) | none (Hero clips session done) | Owner look on the Note 20 with the Avatar install; phone check of the evening fixes, frame sequences and the idle-lobby fix (12-05 night: sequences play live; idle lobby 608 -> 54 frames per 10 s on the Note 9; evening fixes phone-checked; cloud green); Studio tiers b/c stay designed fallbacks (later job) | 12-05 |

### M3 Free of FadCam

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| [FREE-1](jobs/FREE-1_fadcam_inventory.md) | Inventory every FadCam-derived part and decide for each: rebuild clean, replace, or cut | 🟡 inventory done and refreshed 11-23 (31.6% of app lines still the fork's). Cloud and promo parts cut; no-loss gaps built, several seen on the Note 9 (agent); visible FadCam words and credits further removed 12-03/04. 12-05: What's New and the update prompt rebuilt clean (emulator-checked), unused FadCam pictures cut; 27.4% of app lines still the fork's. 12-08: Joybot replaces FadCam's camera mascot (owner), classic doors audited (only the "Classic" rows reach the old screens), Library Save to gallery re-passed on the emulator. 12-09: landed after a Note 9 agent pass (Joybot sleeps, a tap wakes him, a hold opens the camera, fullscreen too; Library sheet Save to gallery and Open in Studio pass) | open | Owner: his look at the camera Joybot; restyle or retire the classic compare copies (POINTS FR1-h); S10 removals (list refreshed 12-08 on the card). Worker: a job card per rebuild/replace verdict | 12-09 |
| [FREE-2](jobs/FREE-2_names_and_ids.md) | Names: app ID, package names, folder names on the phone ("FadCam" folders), watermark, translations | 🟡 new writes use Joy Creator names (11-14) and an old-folder mover is built, proven on the Note 9 in test mode (11-15). Final app ID waits on S1 | open | Owner's S1; remaining recording-fallback names; move to the Play app proof; watermark and package-name decisions | 12-05 |
| [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) | Fold FadCam's features in under Joy Creator names: Remote Studio, multi-camera, Smart Detection, auto-markers, Story Board, Annotation | 🟡 Remote Studio restyled and locked (agent, test Fold, 11-15). **Smart Detection restyle pass 2 landed 12-05** (cloud emulator; not on a phone). Note 9 12-05: record on sound waits, starts, and at sensitivity 30 pauses and resumes; at the default 80 it never paused (that room was louder than the pause line). Phone proof still owed: record on motion, Detect and loud moments as timeline marks, front and back as two files **12-08 cloud emulator (Note 9 unreachable, not a phone pass):** On motion records; Two files made no second file, fixed on a branch, not landed; loud and Detect marks work (Detect rows seeded, detector itself not proven). | open | The owed Note 9 checks: motion-started take, timeline marks, front and back as two files (need a moving subject); whether On sound needs its own sensitivity; design pages for Story Board and multi-camera; Annotation; dual-stream finish | 12-08 |

### M4 Show it

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| [SHOW-1](jobs/SHOW-1_play_build.md) | Play build: remove the disguise icons, the accessibility screenshot service, all-files storage access, cloud and streaming | 🟡 play flavour landed; candidate signed bundle smoke-tested on the Note 9 (agent, 11-14). 12-05: the Smart Detection library switch is on `joy-creator`; the Play bundle check passes in the cloud (21 of 21 libraries aligned) and the detector works on the Note 9 | open | Play smoke test of today's build; sign the upload bundle (upload-key password not set up for the tool); owner: S1 app ID, key backup, Play account; live person, speech and face tracking still untried | 12-05 |
| [SHOW-2](jobs/SHOW-2_store_and_legal.md) | Store and legal: privacy policy hosted, README, listing, closed test | ⛔ S4, S6. Drafts ready: privacy page and tester page in `docs/`, store text, data-safety and rating answers, [owner's clicks](store/OWNER_CLICKS.md) (11-14); 12-06 store text refreshed (Avatar added, "Free." out of the short line) | owner + lead | Owner: contact email, Pages switch, Play account, 12 testers; then submit. History scrub right before public release | 12-06 |
| [SHOW-3](jobs/SHOW-3_website_and_demos.md) | Website, screenshots, demo video, recordings of building things | 🟡 website first draft in `docs/` (11-23, checked in a narrow browser only); sizzle storyboard, shot list, store pictures and room reel plans written (11-15). Nothing filmed. 12-06: site text and store-picture plan refreshed (Avatar page, which shots the cloud emulator can take) | open | Owner's look; screenshots, sizzle video, Play link, contact email; filming | 12-06 |

---

## After launch (ordered by current thinking; reorder freely)

Carried from the 10-15 roadmap ([archive](archive/ROADMAP_20261015.md)); not jobs yet.

- [WATER-CARRY](jobs/WATER-CARRY_brush_water_between_strokes.md): brush water that carries between strokes. **Parked 12-04**: the owner's refill-on-lift water gauge (UI-JBRAND) is the default; reopen only if he misses the run-down feel
- Video generation (prompt, background job, cost confirm, lands on the timeline)
- Sprite read-back: saved animations as chips, cell names on chips, a sheet library across projects (STATE §9 #11–13)
- Semantic cells in the AI toolkit
- Pack manager, theme packs, template gallery
- Automatic lip sync; live-performance polish; bend on sprites
- Lecture mode; multi-camera (composed-frame vision was built 10-24: Joybot's `look`, 95c7cd868)
- Supporter tier via Play Billing; F-Droid
- **Joybot the brush maker** (owner, 2026-11-11): Joybot builds new JoyBrush brushes and edits yours "like a pro",
  through an AI skill of his own (he knows every brush setting and what it does to a mark, and tries the brush before
  he hands it over). **Only after** the base brushes are perfected and there is a whole library of them to start from.
  Not a job yet; when it becomes one it joins the Joybot lane (BOT-4's JoyBrush reach).
- **Restored 10-28** (dropped from the list when the roadmap was rewritten 10-27; checked in code 10-28):
  project sizes in the project list (not built); luma key (spec only, STATE §2; chroma key exists);
  community pack index (not built); automated tests for the Studio app module (none; JoyBrush and the
  JVM harness have them); mesh warp shown to users (built and device-verified 09-10; whether it is still
  hidden is unchecked); Remote is a **launch** feature (owner 10-17), folded in as Remote Studio: job FOLD-1;
  AI proposal tools for audio clips (built for video; audio is refused with a reason).
  **Small ones may move before launch** if they fit a job already open (project sizes → FILE-1; mesh warp → STU-1).

**Parked on purpose:** on-device LLM, hosted AI credits, native plugins, music generation, iOS,
any subscription, any advert, any export paywall, any watermark.

---

## From the plans ledger: the top 25, given homes (10-28)

The full list (106 plans and ideas, 94 rulings) is in [`FUTURE_PLANS.md`](FUTURE_PLANS.md). These are the ones most at risk:

| # | Plan | Home |
|---|---|---|
| 1 | Remote and Smart Detection are launch features (owner 10-17) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md); S20 corrected |
| 2 | Play's 200 MB app-size limit: measure what the app bundles | [SHOW-1](jobs/SHOW-1_play_build.md) |
| 3 | Story Board (the forensics evidence board, reskinned: sequence clips, hand a rough cut to Studio) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) |
| 4 | Auto-markers from motion/noise on long recordings (timeline marks now exist to receive them) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) |
| 5 | Re-run the 41-check device sweep (14 features never looked at) | [STU-1](jobs/STU-1_studio_phone_backlog.md), [HYG-5](jobs/HYG-5_state_sync.md) |
| 6 | The 09-22 nav spec: search palette, live strip, hold-to-fan floor ([`NAV_SPEC.md`](NAV_SPEC.md), [`NAV_PLAN.md`](NAV_PLAN.md)) | [DOOR-2](jobs/DOOR-2_lobby_landing.md) |
| 7 | Pack folder contract (before launch; the pack manager comes after): **done 11-24**, [contract](jobs/PACK-1_joypacks.md) and `PackFolders` helpers with tests | [FILE-1](jobs/FILE-1_folder_leftovers.md) |
| 8 | Sprites get a row in Add asset | [ANI-1](jobs/ANI-1_puppets_and_sprites.md) |
| 9 | App-wide hover-label sweep | [UI-1](jobs/UI-1_app_ui_leftovers.md) |
| 10 | A remote phone as a second camera (multicam) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) |
| 11 | JoyBrush puppet and character boards (JB-7.01–7.04) | JoyBrush roadmap (message to the JoyBrush lane) |
| 12 | Studio primitives: path object, text on a path, per-letter channels, motion paths | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |
| 13 | One authority for timeline time to source time (four copies disagree) | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |
| 14 | One snapping authority, app-wide | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |
| 15 | Business: letter to the FadCam author, our own donation links, trademark search, store listing still says FadCam | [SHOW-2](jobs/SHOW-2_store_and_legal.md) |
| 16 | 24 owner decisions owed beyond S1–S20 | [`FUTURE_PLANS.md` §2.12](FUTURE_PLANS.md); the lead brings them to the owner a few at a time |
| 17 | Hide unproven 🟡 features from the launch UI | [SHOW-1](jobs/SHOW-1_play_build.md) |
| 18 | Dual-stream recording finish (the webcam file never rolls over on long recordings) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) |
| 19 | ~~A video row's own audio sub-drawer~~ already built (07-11, `a91b01921`; owner 10-28) | done |
| 20 | Tablet layouts | [UI-1](jobs/UI-1_app_ui_leftovers.md) |
| 21 | VisLab element packs from other people | VisLab roadmap |
| 22 | Joybot inbox extras (skins, launch buttons, prompt packing, notices, per-project log) | Joybot lane (BOT-4) |
| 23 | Paste a picture from the clipboard (the third "way in") | [FILE-1](jobs/FILE-1_folder_leftovers.md) |
| 24 | Annotation becomes a JoyBrush layer | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md); JoyBrush roadmap |
| 25 | Export speed: the one-pass GPU stage, "one tap, fast" | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |

---

## Keeping this true (every agent, every harness)

1. **Update as you go, not at the end.** Every milestone in your job (a spec written, a build passing, a
   phone test, a merge) updates your job card, and the job's row here if its state changed. The detail
   goes in the card and its handoff; this page gets one line.
2. **A job is not done until STATE.md says so.** Your last step is always the STATE row: what the user
   gets, where they find it, its proof level, and its help mapping. No STATE row means not done.
3. **Edit rows, never whole files.** Never paste an older copy of this page over a newer one. If your
   push conflicts here, keep both changes.
4. **Check before you claim.** Before you call something open, missing or broken, check the date of
   your source and the current code. Old lists (todo.md, INBOX.md, LANES.md, old handoffs) are history,
   not a queue.
5. **Contradictions get fixed, not followed.** If two documents disagree, the code and git win; fix
   the document that is wrong, and say so in your report.
6. **New ideas go to [INBOX.md](INBOX.md)**, not into new spec files or new rows. The lead promotes them.
7. **A new job gets a card** from [`jobs/_TEMPLATE.md`](jobs/_TEMPLATE.md) and a row here. Specs and
   handoffs hang off the card, never off this page.
8. **A plan never just disappears.** Before removing, cutting or parking anything, search [`FUTURE_PLANS.md`](FUTURE_PLANS.md),
   the OWNER DECISIONS sections and `DESIGN_JOY_CREATOR.md` for it and quote what was ruled. When a plan leaves this page,
   its row moves to `FUTURE_PLANS.md` with the reason.

## Suite performance and stability review

| Job | State | Evidence |
|---|---|---|
| PERF-4 | 🟡 checked 12-05: of 20 findings 12 fixes landed (some Note 9 measured), 3 not worth doing, AUD-BAKE held until after launch; AUD-RAIN and AUD-LAYOUT wait; AV-SAVE and AV-IDLE unconfirmed | [Audit card](jobs/PERF-4_suite_audit.md) · [verdicts](audits/codex/ROUTING_ROUND4_20261120.md) |
