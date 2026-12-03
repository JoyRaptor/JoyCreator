Picked: Help answers for the STATE features still marked "Help: pending" (Joybot help, audit Joybot table row 8, second slice; queue position 53, slot 3)

Why this one: slot 3 of the open list. Nearly every ranked item and most table rows were built or taken by other branches, and the
audit is stale on several (Show me around, the trick action, the Sprite sources rail, the drawer-beside-the-picture layout all exist).
Row 8 was genuinely open: 11 STATE rows still said "Help: pending", and the earlier slice's STATE edits had been lost in a merge, so
10 more rows said pending although their topics existed.

## What was wrong
Joybot could not answer a question about ten features that landed this week: the top bar in the play row, "What is this?" on an Avatar
part, Fade selected, Sprite "Name from clips", the AI apps buttons, Joybot's flick/lift/scoot play, his idle animations, Loud moments,
Chapters from bookmarks, and Paste picture.

## What changed
- `app/.../ai/joybot/HelpBook.java`: ten new topics (`top_bar_play_row`, `avatar_what_is_this`, `fade_selected`,
  `sprite_name_from_clips`, `ai_apps`, `joybot_play`, `joybot_idle`, `loud_moments`, `chapters_from_bookmarks`, `paste_picture`).
  Each answer names the labels that exist in the feature's STATE row.
- `tools/jvm-harness/IdeaEngineTest.java`: 23 questions that must reach the right topic.
- `tasks/STATE.md`: those rows (and the ten from the first slice, whose mapping a merge had reverted) now name their topic.
- `tasks/audits/UNBUILT_ASKS_20261202.md`: row 8 updated.

## Test
Failing first: `bash tools/jvm-harness/run-ideas.sh` on today's code: 1466 passed, 23 failed (`20-help-gaps2-fail-first.txt`).
After: 1509 passed, 0 failed (`20-help-gaps2-pass.txt`).
App compile: see the last line below.

## Needs the real phone (Note 9)
Nothing visible changes except Joybot's answers: ask him a few of the questions in the chat and read the answers against the screens.

## Not done
Still no Help topic for the Capture-profiles hide-list row (nothing visible to ask about until the owner lists it), MediaPipe face
tracking, and the older Avatar web-pilot rows. Other audit items need his decisions or a phone.
App compile: :app:compileDefaultDebugJavaWithJavac succeeded (exit 0).
