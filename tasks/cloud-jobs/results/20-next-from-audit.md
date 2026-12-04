Picked: nothing buildable was left for slot 2 (queue position 52). I checked each candidate; every one was already built, taken by one of the 56 open `cloud-job/20-*` branches, waiting on the owner, or needs the phone to prove. I corrected one stale audit row.

# Result: Job 20, queue position 52 (no new feature built)

## What I checked
- **Key-colour picker samples the wrong pixel after a reorder** (audit SpriteLab row 13): already fixed in `8bb9a6b8c`
  (`SpritePick.artPoint`, used by `SpriteGridEditorView.handleTap`). `tools/jvm-harness/run-sprite-pick.sh` passes (8 checks).
  The audit row said "unconfirmed, no fix commit"; I corrected it.
- **Hover labels on Avatar buttons** (Studio table row): the Avatar room builds every icon view with a tooltip and a content
  description (`PartsView`, `SceneUi`, `LayersView` eye); `tools/check_hover_labels.py` is ok; the old scanner skips Avatar only
  by choice. Nothing missing in code; a phone hover check is all that is owed.
- **Fit by hand Mirror** (Avatar row 23): built by job 11 (commit `9b9eb97e6`).
- **Joybot lobby ask-first** (BOT-7): built (`Preflight.lobbyAsk`, tested in `IdeaEngineTest`).
- **Previous/next mark buttons**: built; the names half is on branch `cloud-job/20-next-from-audit-47239968202`.
- **About footer "Based on FadCam by FadSec Lab"**: a deliberate GPL credit, not a leftover.
- Waiting on the owner: Recents cap, AvatarToggle retirement, intro text, icon picks, length-change picks, Joybot skins.
- Phone-only to prove or tune: sprite warp net, puppet drawer on tablet, corner pin, transitions, many "owner has tried it" boxes.

## What changed
- `tasks/audits/UNBUILT_ASKS_20261202.md`: key-colour picker row corrected.
- No code changed, so there was no failing-first test and no compile run (nothing to compile).

## Needs the Note 9
Nothing new from this job.

## Not done
The queue is saturated with duplicates (about 20 branches built the same SpriteLab shortcut or Help topics). A fresh ranked list
would help more than more runs of this job.
