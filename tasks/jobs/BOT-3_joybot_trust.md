# BOT-3: Joybot you can trust: never claims what it didn't do, never loses work

**Milestone:** M1  ·  **State:** 🔨  ·  **Owner:** Joybot lane (Claude Opus 5.5, 11-13)  ·  **Checked:** 2026-11-15 on `joy-creator` (BOT-A39: ideas 1,239, bench 65/65, flights 88, bridge 33, actions 43, prompt budget 50, item names 28; all pass)

## Why it matters (for the user)
With free AI models, the weak point is honesty and safety: saying "done" when nothing changed, or a long job
colliding with your own edits. The 12 audit defects are fixed; these are the deeper guarantees the audit
recommended, plus measuring how well free models really do.

## Done when
- [ ] Joybot's "done" is checked against what actually changed, not against words in the reply.
- [ ] A job killed mid-way in VisLab or JoyBrush can carry on like a Studio job, without repeating an edit.
- [ ] The free-model success rate is measured and published (per model), not guessed.

## Where it stands (verified 10-28)
Audit J1–J12 fixed (b6248fd69) plus 4 phone finds (c473b0171, 9304277c2). Honesty is keyword-based
(`claimsAChange`): "The first clip is called Intro now" after a failed rename slips through (bench 10-24).
Job checkpoints (`JobFile`) only exist for Studio projects (`if (ask.projectId == null) return`), so VisLab
and JoyBrush requests are not resumable. The bench runs 53 tasks with a fake model; live free models never run
(no key on the PC). Per-request size ~19,000 characters.

## What is left
- [x] **Honest by measurement** (11-13, audit BOT-A2): `joybot/HonestClaim` keeps a ledger of the request's changing
      steps (worked + changed the work, or failed; a retry that works clears the failure; reads are left out). Mixed
      result + a reply claiming all of it: the reply gets "Not all of that happened: “rename clip” didn't work (why). The
      other change did go through." The "nothing changed" check now also knows claims like "is called Intro now". The
      wider claim words are used only after a failure, never for the "make the change now" nudge (an honest description
      such as "the clip is called Beach" must not be pushed into a change). Bench 55/55 with `studio-rename-fails` and
      `studio-partial-fail` (both FAIL on the old code: positive control); `IdeaEngineTest` 10 honesty checks. Not on a
      phone with a live model. Left: touched-id comparison per claim (which item the reply names) stays a later step.
- [ ] **Live benchmark on free models** (`run-joybot-bench.sh --live`): needs an OpenRouter key on the PC
      (owner) or ~$10 credit for four models. Publish the table in `tasks/joybot/`.
- [x] **Resume for VisLab and JoyBrush jobs** (11-13, audit BOT-A16): `JobFile` checkpoints by conversation
      (`joybot/JobKey`: a Studio project, or the VisLab / JoyBrush / TextLab room; a lobby question is not kept). The
      Carry on card shows in the room the job ran in and tells the model to read the look / describe the drawing first
      so nothing is done twice (Studio's words unchanged). A request that ends clears only its own job, so a VisLab
      question can't wipe a killed Studio job. Older job files (project id only) still open. Proof: `run-joybot-bench.sh
      --resume` 15/15 on the real JobFile and restore; ideas 968/968; bench 58/58; bridge 19/19. **Found on the way:**
      the bench's Android shim had no `AtomicFile`, so on the PC every job checkpoint (Studio's too) and the Studio's
      timeline-marks file silently never wrote; a shim now does (`shim/android/util/AtomicFile.java`). Not killed and
      resumed on a phone (the Note 9 has no AI connection).
- [~] **Edits against a revision** (Studio built by cloud job 20, 12-04, phone check owed: `RevisionGuard`, bench tasks `host-moved-*`, `host-resave-not-a-move`; VisLab and JoyBrush built 12-09 by the Joybot lane: `joybot/RoomShape`
      digests the drawing's layers, boards, frames and line count or the look's layers, settled after Joybot's own steps;
      VisLab driven by bench `owed-vislab-look-moved-held` / `-reread` 12-22, which found that a room's own read counted as a change, so after one hold `vislab_describe` was refused too; fixed in `AgentTools.isRead`; JoyBrush driven 12-22 on a cloud emulator with a pretend AI service (`bot3c_jb_guard.sh`, run 51073868607, 9/9; with its guard off, run 51074626088, the step went in and 3 failed). The re-read fault did not show in JoyBrush: the build before that fix passes too, run 51072480793. No live model in either room): long jobs commit only if the document hasn't moved, else a clear conflict
      (audit recommendation 2: document id + revision + operation id). Start with Studio.
- [~] **Model-aware size budget**: built 11-04, harness-tested (`bash tools/jvm-harness/run-promptbudget.sh`, 50 pass),
      not compiled by Gradle, not tried on the phone with a live model. `PromptBudget` gives a model with a window under
      64k tokens (or an unknown `:free` / `openrouter/free`, assumed 32k) a tool and project-summary budget: the tools of
      the families the request named are never dropped; the older core tools are shortened, then dropped, least relevant
      first; one line tells the model what was left out. Big or unknown paid models get exactly the old request.
      Left: read the `request size` log on the Note 9 with a free model; the window comes from OpenRouter's list.
- [x] **Director review for VisLab and JoyBrush** (11-13, audit BOT-A18; TextLab too): a Director run there lists each
      change on the Review card; with no project there is no per-change snapshot, so the card says "One Undo in VisLab
      takes all of these back" (the room's own undo holds the whole request as one step; the bench checks undoSteps 1).
      Bench gains `"director": true` and `"reviewRows"`: `vislab-director-review` (FAILS on the old code: 0 rows) and
      `studio-director-review` (Studio unchanged); bench 60/60. Not seen on a phone (needs an AI connection).

## 12-05 Note 9 ("Phone sweep" session, cloud build of `c5048bb75`): the sprite-animation fix works with a live free model
`openrouter/free`, throwaway project, a Starguy sheet brought into it. Screens in `tasks/screens/phone-sweep-20261205/`.
- ✅ "make an animation from frames 0 1 2 3 of the Starguy sheet": "Author sprite animation" ran, `Starguy_anim` made, an Undo card shown (`39_`).
- ✅ "yes" to his offer: "Put a sprite on the video" ran and the animation is on the timeline as claimed (`40_`, `41_`).
- ✅ One press of the timeline Undo removed the placed sprite and nothing else.
- Not tried: the idea button itself (the open project offered other buttons: Transcribe, captions, title card), the
  "project changed" guard, resume in VisLab/JoyBrush, the request-size log, one run only.

## Specs, handoffs and evidence
- [Audit](../audits/2026-10-18/joybot.md) (recommendations 1–6), [fixes](../audits/2026-10-18/joybot_fixes.md),
  [benchmark](../joybot/BENCHMARK_2026-10-24.md), `tools/jvm-harness/joybot-bench/README.md`.

## Files and traps
- `ai/joybot/JoybotAgent.java`, `JobFile.java`, `JoybotStorage.java`, `ai/actions/*`. Keep the bench green
  after every change (`bash tools/jvm-harness/run-joybot-bench.sh`). Live runs: free models only, never paid
  without the owner's yes; never print a key.

## 11-24 look at "Edits against a revision" (website lane, no phone; nothing built)
- **How it works today:** each mutating tool loads the project from storage, changes it and saves (`AIToolExecutor`, `JoybotStorage`), and a tool that names an id that no
  longer exists refuses it (the bench's `deleteItem` / `userEdit` events already prove that). So a user edit made *between* two of Joybot's steps is not overwritten; what is
  missing is the model *knowing* the project moved, so it can keep acting on positions and times it read earlier.
- **Smallest design:** in `JoybotAgent.Run`, after every tool (read or write) remember a digest of the project as the agent last saw or left it; before the next changing tool
  compare it with the project now; if it differs, refuse that one step with one plain sentence ("The project changed while I was working, so I stopped before changing
  it. Reading it again.") and have the model read it again (`get_project_state`) before going on. Director runs already keep `lastAfter` for the Review card, which is the
  same idea for Studio.
- **Why it is not built:** while the editor is on screen it re-saves the file itself (the "editor came back on screen" case in that loop), so a digest taken from the file can
  differ from what the agent left even when the person changed nothing. That would make the agent stop and re-read for no reason, and only a phone with a live model shows how
  often. The check must compare structure the agent cares about (items, times, ids), not raw JSON, and needs a bench task where the editor re-saves unchanged (it fails on a
  raw-JSON digest) beside the existing `userEdit` task (it must refuse). Do both before shipping it; Studio only, VisLab and JoyBrush later.

## 12-05: the owner's 12-03 sprite refusal (Note 20, build 86b0f1802), fixed
- **What he saw:** in Studio he tapped Joybot's own sprite button ("Make an animation"); Joybot said `author_sprite_animation`
  "won't accept a short four-cell frame list for this sheet, so it keeps refusing", offered to put the whole sheet on the video,
  then said it had no tool to place a sprite sheet and offered Sprite Lab. Nothing happened.
- **Already fixed on `joy-creator` before this?** No. None of the three causes had been touched since his build.
- **Cause 1 (the refusal):** the tool went to the model with open arguments, so models guessed the frame list's shape (one string
  "0,1,2,3", names, a range); only a real number array was read, every other shape got the same refusal, and the model retried
  the same shape. Image sequences were also counted as a new sheet's 3x3 grid. Fix: `SpriteFrameArgs` reads every honest shape and
  counts `cellCount()`; the sheet may be named by its name; the refusal lists the cells and names there are; the tool now has an
  exact schema (`AgentTools.authorSpriteAnimationJson`, frames = whole numbers).
- **Cause 2 (a suggestion that dead-ends):** the button's words do bring the sprite tools; it failed only because of cause 1.
  Guard added: every sheet idea in Studio and Sprite Lab must route to the sprites family (`IdeaEngineTest`).
- **Cause 3 (the contradiction):** tools are chosen per message from its words, and "yes" names none, so the answer to his yes
  went without `place_sprite` (Studio has had it since 10-16). Fix: `ToolRouter.followUp` + `JoybotAgent` keep the previous
  request's own families (words + more_tools; never what it carried, so a long chat doesn't grow); not in VisLab/JoyBrush/TextLab.
  "Take me there" to Sprite Lab already works (`open_room` is a core tool, `ChatPane.route("spritelab")`).
- **Proof:** `run-spriteframes.sh` 23 (failed 14 first), `run-ideas.sh` 1,632 (failed 5 first), bench tasks
  `sprite-animate-frames-as-text`, `sprite-animate-by-name`, `sprite-animate-off-sheet`; cloud Studio 141/141 and Joybot suites
  (run 47491499154); bench 71/71 in the cloud (run 47494613031). **Found on the way:** the cloud bench had crashed on every
  task at start (a child run's Windows class path on the Linux runner) while the suite still said PASS; fixed in
  `JoybotBench.childCpFile`, and the suite's line now shows the grade and lists failing tasks. Both scripts join the cloud joybot suite (the cloud reads `tools/cloud` from `joy-creator`, so they run from
  the next test run after landing). Not tried with a live model or on a phone.


- [x] 2026-12-17 **CJ-8** (Studio guard, live free model on the Note 9, queue 1111): the TEST project was retimed on disk after
  his first tool line; add_marker stopped with "The project changed while I was working". **BOT3-d** request sizes read
  (live): 42,364 to 48,488 characters a request, the tool list about 33,600 of them (33,945 with clips+text+audio, a little
  over the 33,484 budget), system about 10,300; the conversation grows by about 500 characters a turn.

## After the restart (2026-12-24, Joybot hunt)

- **Done and landed:** the hunt (`dc2d15e8e6` on `joy-creator`): no untrue "Done!" (polite orders, typing slips, rooms with
  nothing open, 22 languages), a clip name that fits two is asked about, both of two orders, his Undo keeps what the person did
  between his steps. Proof: `HuntE2E` 255/0 (143 red before), cloud `joybot,studio` run 51618452243 green, `undonames` 6/6,
  the landed version builds.
- **Half done:** nothing. No work in progress, no branch of its own left, no cloud run to read, no phone entry waiting.
- **Next step:** what he still can't do, room by room with points: [REACH_PER_ROOM_20261224](../joybot/REACH_PER_ROOM_20261224.md).
- **Open ends, closed later the same day:** a character or a TitleScreen look whose name fits two is asked about (`HuntShelves`, 5 red
  before); the 22 languages were read a second time and 97 wrong or missing readings put right (`HonestTongueCases` in `run-ideas.sh`).
  Still owed, not doable without them: a native reader, a phone, a live model.
- BOT3-a and BOT6-d untouched.
