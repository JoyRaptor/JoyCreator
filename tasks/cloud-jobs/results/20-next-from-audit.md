Picked: "Done" checked per item, not just per tool (Joybot table row 11, BOT-3) (Joybot)

# Job 20 result (third run)

## Why this pick
Ranked 1-10 are built or taken. #11 is large. #12 and #15 were sliced by earlier runs of this job. #13/#14 need the owner's picks or a phone.
The audit's "trick action" row is stale: STATE already has `do_trick` and `joybot_tricks`.

## What was wrong
Joybot's honesty check kept failed steps by tool name only. If "rename clip A" failed and "rename clip B" worked, the failure was wiped
and a reply "both clips renamed" was shown with no warning.

## What changed
- `HonestClaim.java`: `Ledger.ran` has a form that takes the item id. A failure is made good only by a success on the same item (or a
  success with no id, the old rule). The note names the item ("rename clip c-a didn't work").
- `JoybotAgent.java`: passes the call's item id (`targetOf`: id, clip_id, item_id, element_id, target).
- `IdeaEngineTest.java`: three new checks.

## Tests
- Failing first: `20c-fail-first.txt` (new Ledger form did not exist, test would not compile). After: `20c-pass.txt`, `run-ideas.sh` 1422 pass, 0 fail.
- App compile (`:app:compileDefaultDebugJavaWithJavac`) was started; see below for its result if recorded.

## Needs the real phone
A live model with a two-clip rename where one id is wrong: the reply should carry the "didn't work" note.

## Not done
Matching item names the reply mentions against changed ids; audit row not marked (the audit has no row text for this slice).
