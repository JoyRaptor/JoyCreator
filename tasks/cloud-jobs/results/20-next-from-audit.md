Picked: nothing buildable was left for slot 6 (queue position 36). Every open item was built, taken by another branch, waiting on the owner, or needs a phone to prove. I corrected three stale audit rows instead. (Audit tidy-up, all rooms)

# Result: Job 20, no open item found for this slot

## What I checked (against today's code and the 40-plus open `cloud-job/20-*` branches)
- Ranked items 1-15: each has a landed fix, a result note, or an open branch (capture rotation and consent, export range and bookmarks landed in job 04-06 merges; the rest are taken).
- **Joybot "ask before acting in a project you can't see" (row 2):** already built. `CarriedAsk` is saved and offered once from `ChatAssistantActivity`.
- **Joybot "Show me around" (row 4):** already built (`LobbyGuide.tour`, `asksTour`, `whatButtons`). The audit said no tour class existed.
- **Tricks tool (row 7):** already built (`do_trick`); a previous run corrected it.
- **Sprite "three missing doors" (SpriteLab row 6):** chips and cell names on chips are built. What is left is the cross-project sheet library, and the ANI-1 card says to ask the owner first.
- **VisLab look strip and Studio VisLab style chips (PREVIEW-1 owed list):** need a real picture of each look from `StudioVis.previewFrame`, which is a GPU render. This runner has no GPU, so I could not prove it, and I did not ship an unproven change.
- **Avatar eye-colour setting retirement:** not dead code (Home preview and Settings still read it); the owner's call.
- Everything else open is large, needs the phone, or waits on the owner (front door, app ID, intro text, icon picks, sprite sheet, hide list).

## What changed
- `tasks/audits/UNBUILT_ASKS_20261202.md`: three rows corrected (Joybot rows 2 and 4, SpriteLab row 6), checked 12-04.

## Test
No code changed, so no failing-first test and no suites run. `python -B tools/check_part_previews.py` still passes (6 done, 7 owed).

## Needs the Note 9
Lobby "make a transition" asking first; "Show me around"; nothing new from this run.

## Not done
No feature built. Best next candidates when a GPU or phone is available: VisLab look-strip previews (PREVIEW-1 owed rows 1-2). Suggest the next audit refresh re-grep the Joybot and SpriteLab tables, since many "not-built" rows are stale, before more runs are queued.
