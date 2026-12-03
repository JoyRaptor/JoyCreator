Picked: Launch buttons for AI apps and "notices, not interviews" (Joybot table row 20; FUTURE_PLANS B-2, B-4)

# Job 20 result (run 47164218072, queue position 9)

(The earlier note on this branch, about the Capture column, is in git history; that work is already landed.)

## Why this pick
Slot 9 lands past the ranked list's open items, so I took from the Joybot table. Row 7 (tricks tool) turned out to be built
already (`do_trick`, `TrickWords`, STATE row), so the audit was wrong there. Row 20 was truly unbuilt (providers only).

## What was missing
Joybot had no way to jump out to ChatGPT, Gemini, Claude, OpenArt or Copilot, and no way of noticing which of them you use.

## What changed
- `ai/joybot/AiApps.java` (new, pure Java): the five services, a kept-buttons list, "add your own" (a web address only;
  `javascript:`, `intent:` and other schemes refused), the notice rule, and prompt packing (your words + size, shape, "No watermark").
- `AiAppStore.java`, `AiLaunch.java` (new): remembers kept/declined on the phone; opens the installed app, else the browser.
- `ChatAssistantActivity`: new header button "AI apps" (hover label) opens a list of your buttons, "Add your own…", "Remove a button…".
  Tapping a button copies the packed prompt (typed words + this project's canvas size) and opens the app. Changes nothing in the project, so no Undo step needed.
- `ShareInActivity`: after a save, if it came from one of those apps and you haven't kept or declined it, offers
  "Keep a <App> button in Joybot" / "No thanks, don't ask again". Nothing is kept unless you tap.
- `AndroidManifest.xml`: `<queries>` for the five packages so installed apps can be found.
- `tasks/STATE.md` row added; audit row marked "built by cloud job 20 (run 47164218072), phone check owed".

## Test
`tools/jvm-harness/run-aiapps.sh` (`AiAppsTest`). Failing first: the class didn't exist, so it stopped with
`error: file not found: .../AiApps.java` (kept in `20-fail-first.txt`). After: `29 passed, 0 failed`.
`run-actions.sh` 43 pass, `run-ideas.sh` 1419 pass, `:app:compileDefaultDebugJavaWithJavac` compiles.

## Needs the real phone (Note 9)
- The header "AI apps" button sits properly beside Settings and the dialog looks right.
- Share a picture from ChatGPT (or Gemini etc.) to Joy Creator: the offer shows; keeping it makes the button appear.
- Tapping a button opens the installed app (the package names are best guesses; a wrong one falls back to the browser) and the clipboard holds the packed prompt.
- Not installed: browser opens.

## Not done
- Icons for the buttons (text rows only), a Help topic (pending), and putting the buttons elsewhere (lobby). No off switch added, by house rule.
