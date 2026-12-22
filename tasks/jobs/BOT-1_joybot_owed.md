# BOT-1: Joybot, finish and prove what is built

**Milestone:** M1  ·  **State:** 🔨  ·  **Owner:** "JoyBot UX vision and capabilities" (Claude, account C)  ·  **Checked:** 2026-10-28 against `fbfa50ce4`

Joybot's whole list is split into five cards, in this order:
**BOT-1 finish and prove** → [BOT-2 everywhere and findable](BOT-2_joybot_everywhere.md) →
[BOT-3 trust](BOT-3_joybot_trust.md) → [BOT-4 new reach](BOT-4_joybot_reach.md) →
[BOT-5 his character and the guide](BOT-5_joybot_character.md).

## Why it matters (for the user)
Joybot is how a newcomer finds and uses everything ("Siri, but in tune with the whole studio"). Everything
he can already do has to work every time on the phone before he is promoted at the front door (M2).

## Done when
- [ ] Every item below is phone-proven (agent or owner, said which) or explicitly parked by the owner.
- [ ] STATE §6 has a row for every Joybot feature, with its proof level and help mapping.

## Where it stands (verified 10-28)
Built and agent-phone-tested on the Note 9, 10-14 to 10-24: idea buttons and the breathing glow, one undo
per request, the slide wizard, pictures, the help book with "Show me how", typed actions across Studio, the
app (rooms, Library, Trash), VisLab and JoyBrush, Director mode (plan → Go ahead → Review), recipes, Carry on
after the app is killed, model fallback, locked items, `look` on the finished frame, multi-provider accounts,
the audit fixes (5 of 6 checks). A 53-task bench passes 53/53 with the fake model
([BENCHMARK](../joybot/BENCHMARK_2026-10-24.md)). Long jobs already survive closing the chat (AIJobService).
Ledger: [plan B6](../joybot/JOYBOT_PLAN_20261014.md), [audit fixes](../audits/2026-10-18/joybot_fixes.md).

## What is left
- [x] **JoyBrush room shows the wrong idea buttons.** Fixed 10-28: four JoyBrush buttons (a layer to colour
      on, start an animation, next frame from this one, what's in this drawing), only things the joybrush
      tools really do. **Phone ✅ 10-28 (agent, Note 9):** the buttons show in JoyBrush; "A layer to colour on"
      made a second layer in one step and one JoyBrush Undo removed it.
- [x] **Phone: the VisLab check** ✅ 10-28 (agent, Note 9): Record Hop's Bloom 0.60 → Joybot "set the bloom to
      1.5" → 1.50 on the same look, reply named the look → one VisLab Undo → 0.60. All six audit checks done.
- [x] **Phone: Joybot in JoyBrush after the button-face change** (`147c19c00`) ✅ 10-28: the face button opens
      Joybot; the layer request above ran through the joybrush tools.
- [x] **Offline honesty** (found 10-28: with no internet Joybot waited a minute and blamed "the AI service"):
      `NetCheck` says "Your phone isn't online" at once, or "isn't reaching the internet" after a failure. Bench
      53/53; installed on the Note 9 10-28, but the offline wording itself is not phone-tested (an agent may not
      switch the phone's Wi-Fi off).
- [x] **Chat colours** (owner, 10-28): your own words in the quiet grey, Joybot's replies in the aqua-to-lime
      colour ✅ on the Note 9 10-28 (`tasks/joybot/evidence/chat_colours_20261028.png`). Answer cards with buttons
      (help, plans, results) stay grey for now: owner's call.
- [x] **Proven without a key** (12-22, bench tasks `owed-*` in `joybot-bench/tasks/owed.json`, cloud run 51056958131, bench
      82/82): the free-model fallback (and none off OpenRouter), borrowed-eyes routing (and none when the model sees),
      `relink_missing`, `set_ducking`, the "isn't online" wording with no request sent. Fail-first run 51049598546 for
      fallback, eyes and offline; relink and ducking are new coverage of working code. Not covered: the "isn't reaching
      the internet" wording, the `look` tool's own frame.
- [x] **`add_media`** (BOT1-f, 12-22, cloud emulator 51068584713, `bot1f_add_media.sh` 4/4): a picture in Assets, called
      over the computer bridge, lands on top in its own lane; one Undo takes it off. Not on a physical phone; a video or
      sound file was not tried.
- [ ] **Phone, never tried:** the free-model fallback and borrowed eyes (F9); `relink_missing`;
      ducking on a music + voice project; the hands-free voice loop (needs the owner's voice: owner check).
      `list_items` ✅ 10-28 (agent, Note 9, free model): "list everything on the timeline of my last project"
      ran the tool and answered by kind in plain words ([evidence](../joybot/evidence/list_items_live_20261028.png)).
- [x] **STATE rows** HYG-5 asked for: Director mode, recipes, hands-free, Carry on; stale §6 rows refreshed
      (10-28: 63 typed actions + 61 older tools counted; JoyBrush hands row updated).
- [x] **"Draw a moustache"** (impossible requests). Fixed 10-28: an honest "I can't" is passed on in one step
      (`HelpBook.saysItCant`), never pushed or blamed on the model; a false "done" is still caught. Bench 53/53
      on the working copy (the task now takes 1 step, was 2). Not phone-tested (no tool path changed).
- [ ] `add_marker` stays off until timeline marks land with undo ([STU-3](STU-3_timeline_marks.md)); then switch
      it on and phone-test.
- [ ] OpenAI as a provider: untested (owner's account had no API credit). Owner action.

## Specs, handoffs and evidence
- [Handoff](../joybot/JOYBOT_HANDOFF_20261015.md) (10-17), [plan](../joybot/JOYBOT_PLAN_20261014.md),
  [feature gaps](../joybot/FEATURE_GAPS_20261015.md), [audit](../audits/2026-10-18/joybot.md) and
  [fixes](../audits/2026-10-18/joybot_fixes.md), [benchmark](../joybot/BENCHMARK_2026-10-24.md).

## Files and traps
- Owned paths: `app/.../ui/faditor/ai/**`, `ui/lobby/JoybotView`, `JoybotFilm`; small hooks only into
  `FaditorEditorActivity`, `LobbyFragment`, `VisLabActivity`, `JoyBrushActivity` (the last two belong to their leads).
- Never screenshot the chat settings with a key showing. Never type a real key yourself.
- Phone: claim the lock; never chain an install after a refused claim; the owner's watcher reinstalls on every
  save in the main folder, which closes whatever room is open mid-test.

## 11-15 device check (test Fold; [report](../audits/device_checks_20261115.md))
- BOT-A1 / BOT-A12 **waits on a key (S14: the owner gives the PC an AI key); skip until then**. Blocked, not failed: with no AI key Joybot is the offline helper (how-to text for 'drop a marker here', no crash); Settings asks for an API key (model pre-filled openrouter/free), so marker undo, cut, free-model fallback, add_media, relink and ducking need an owner-supplied key. The first message says 'Connect an AI (there is a free one)' but a keyless tester cannot get an AI answer: owner decision (keyless free path, or reword).
- The offline helper's large-file Copy / Move / Leave card works (see FILE-1).

## 12-17 closeout (Joybot closeout session)
- Live checks now run on the Note 9 through the app's own OpenRouter connection (free models), never a key in a file:
  `tools/phone-checks/joybot/live_checks.template.ps1` (made into a queue entry by `make_entries.py`). The PC bench with a
  key: `tools/phone-checks/joybot/run-live-when-key.ps1` (reads `OPENROUTER_API_KEY` from the window only; exits 2 without it).
- [x] **BOT1-d (new, +3; closed 12-17): add_marker is refused on a phone held upright.** Queue 1111: Studio's Joybot chat is its own screen on a
- [x] **BOT1-e (closed 12-22): a read-only request showed Changed + Undo.** Cause: `ProjectStorage`'s loader restores the canvas shape and the pinned folder through setters that call `touch()`, so every read came back stamped "now" and `DirectRunner`'s before/after JSON differed by `lastModified` alone (bench probe: 0 Joybot writes, file untouched, two reads 1 ms apart). Fix: the loader puts the file's save time back (`FaditorProject.restoreLastModified`); this also makes the concurrent-save guard's sync point the real file time. `MarkerUndoE2E` 17/17 (checks "reports no change", "parks no undo step", "a read keeps the file's save time" fail first); Studio 406/406; run 51047294452.
  phone, `FaditorEditorActivity.onPause` clears the live editor, so `OrganiseActions.addMarker`'s `JoybotStorage.isLive` gate
  always answers "Open this project in the Studio first". The Studio's own Undo handles a marker that arrives through the file
  (swapInProject, 11-10), but the chat's Undo (`DirectRunner.undo`) restores project.json only and would leave the marker in
  bookmarks.json. Fix: the step remembers the marks before the request, the chat's Undo writes them back, then the gate goes.
  Fail-first: add_marker with no live editor, chat Undo, bookmarks.json empty again.
  **Done 12-17:** `ai/joybot/ChatMarks` puts the marker times into each chat snapshot (key `com.fadcam.joybot.chat.bookmarks.v1`,
  ignored by `fromJson`). DirectRunner and JoybotAgent compare and park snapshots with them, so a marker-only request is a step;
  `DirectRunner.undo` and Review's `revertTo` write bookmarks.json back when no editor holds the project; the Studio turns each
  taken-over step's times into its own undo marks (`withChatMarks`), so undoing the second of two requests keeps the first's marker.
  The gate and its help line are gone. Fail-first `MarkerUndoE2E` (`run-joybot-bench.sh --markerundo`, in the cloud joybot suite):
  7 of 13 failed on the code before (the refusal), all pass after. Emulator `bot1d_marker_upright`: Studio upright, the bridge screen
  over it, add_marker, back in the Studio the mark is on the ruler ("1 mark"), one Undo empties bookmarks.json: 4/4 (run 50216798013).
  Owed: one look on the Note 9 with a live model (part of BOT1-a's "add_marker undo").
