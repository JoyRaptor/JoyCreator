# NAME-1: VisLab becomes MusicScape, TextLab becomes TitleScreen

**Milestone:** M4  ·  **State:** 🟡 landed on `joy-creator` 12-18, emulator-proven; the owner's phone look is owed (TX-e)  ·  **Owner:** done (was name-rename, Claude Opus 5.5)  ·  **Checked:** 2026-12-18 against `58686a150` (branch `claude/laughing-swanson-07b1ad`)

## Why it matters (for the user)
The owner's launch song (`tasks/sizzle/LYRICS_DRAFTS.md`, written in the sizzle-song session; not on `joy-creator` yet) already sings the new room names: **MusicScape** for the
music visualiser lab and **TitleScreen** for the film-poster lettering lab. The app has to say the same words
at launch, everywhere a person reads a room name: the lobby, the rooms, hover labels, Joybot's help and tips,
the "make something" tree, the Library and Studio.

## Done when
- [x] The name check is written down (web, Play Store, USPTO; not legal advice) and shows no serious clash.
- [x] Every user-visible "VisLab", "Viz Lab", "TextLab", "Text Lab" (and capitals) reads MusicScape / TitleScreen:
      Android strings in every language, the lobby, room titles, hover labels, Joybot help (HelpBook +
      `assets/joybot/help/*.json`), tips (TipBook + `assets/joybot/words/*.json`), the create tree, the lobby guide,
      share-in, export notes, JoyBrush's text tool.
- [x] Joybot understands the new names when a person types them (help search, tool router, create tree, room colours),
      and still understands the old ones.
- [x] Nothing that loads saved work changed: internal ids (`vislab`, `textlab`, `VISLAB`, `TEXTLAB`), packages,
      class names, `.vis.json` / `.text.json`, pack ids and kinds, asset folders, prefs keys, folder names on disk.
- [x] Builds; the unit tests the change touches pass; cloud emulator screenshots of the lobby and both rooms show the new names.
- [x] STATE.md rows, help mappings, the roadmap row updated; `python -B tools/check_joybrush_docs.py` passes.

## Name check (2026-12-18, agent web check, not legal advice)
- **MusicScape: minor.** One live US trademark, MUSICSCAPE (Reg. 2322687, serial 75178063), owned by
  Musicscape Ltd. of Tokyo, renewed 2020-04-28, class 9, goods now only "pre-recorded compact discs, all featuring
  music" (read on the USPTO case-status site). No MUSICSCAPE mark found in class 41/42; no Play Store app of that
  name (nearest: "Musiscape – Baby Sleep Music", different spelling and field); App Store nearest is "musicScope";
  small uses: a Spotify-history landscape web toy (musicscapes.herokuapp.com) and an old MIT Media Lab research
  project. Fine as a room name inside the app; it would be an obstacle only if Joy Creator tried to register
  MUSICSCAPE as its own software trademark.
- **TitleScreen: none.** No US mark for TITLE SCREEN / TITLESCREEN found; nothing on the Play Store; only generic uses
  (game "title screen" makers, templates). It is a common games/film term, so it is weak: nobody, including us, could
  own it.
- Not done: a full official USPTO search (tmsearch needs JavaScript), Justia/Trademarkia (refused), offices outside
  the US (EU, UK, Japan).

## Where it stands
Built 2026-12-18 on `claude/laughing-swanson-07b1ad` (commit `58686a150` and the docs commit after it), pushed, **not merged**.

What changed (user-visible text only):
- 258 string values in 13 languages (app and JoyBrush's text tool). Turkish and Estonian grammar endings were
  re-fitted to the new words (MusicScape'te, MusicScape'i ...).
- 162 Java/Kotlin literals: Joybot help (HelpBook), tips (TipBook), the create tree, the lobby guide, Joybot's
  action titles and replies, share-in "Open in MusicScape / TitleScreen", the "Look edited in TitleScreen" undo label,
  the MusicScape room's title (now read from `lobby_room_viz`, the room's one name), export notes.
- Joybot help and tips JSON in 12 languages; the website (from `tools/site_pages.py`), README, PRIVACY, TRADEMARK,
  the store's full description, the tester invite, the content-rating draft.
- Joybot understands the new names and still the old: `HelpBook.normalise` reads "music scape" as vislab and
  "title screen" as textlab; `ToolRouter`, `CreateTree` and `RoomColours` know them; Joybot's context says
  "opened from: vislab (MusicScape)"; open_room's description names both.
- Emulator scripts that read the old words on screen read the new ones (dr2c_vislab_look_card, how_tos_offline,
  room_send_joybot, rotate_sweep, share_in_files, textlab_card, vislab_pack_element). New script `name1_rooms`.

Proof:
- **Joybot name checks:** `bash tools/jvm-harness/run-ideas.sh` 2195 passed, 0 failed, with 8 new checks (help finds
  "what is MusicScape" and "Title Screen", the router wakes vislab/textlab tools, the create tree, room colours).
  The same 8 fail on the old matchers (2187 passed, 8 failed): they can fail.
- **Cloud emulator, new build** (run 50250075028, phone 1080x2220 and 10" tablet): `name1_rooms` 11 passed, 0 failed on
  both. Every lobby turn, the MusicScape room and the TitleScreen room have no old name in any text or screen-reader
  description; the MusicScape room's title says MusicScape. The emulator build itself is the compile proof.
- **Cloud emulator, old build** (run 50251821574, `joy-creator` 46de418a0, phone): the same script fails 10 of 11
  (lobby says VIZ LAB, TEXTLAB, "Viz Lab, nothing in it yet"; the room says VisLab): the check can fail.
- Pictures: [before lobby](../screens/name1-20261218/before_lobby_rail_phone.jpg),
  [after lobby](../screens/name1-20261218/after_lobby_rail_phone.jpg),
  [every lobby turn after](../screens/name1-20261218/after_lobby_turns_phone.jpg),
  [rooms before](../screens/name1-20261218/before_rooms_phone.jpg), [rooms after](../screens/name1-20261218/after_rooms_phone.jpg),
  [tablet after](../screens/name1-20261218/after_tablet.jpg).
- Cloud unit tests (studio, joybot, jb-android): cloud run 50250073967 on `58686a150`, every suite passed: Studio harness 400/0, all 21 Joybot suites (ideas 2195/0, bench 73/73, language 1199/0, landings 91/0 ...), JoyBrush Android 911/0.
- Not checked: a real phone (the Note 9 / Note 20); hover labels and Joybot's chat answers were not opened on screen
  (their text is the renamed strings and help); the TitleScreen room shows the look's name at the top, never its
  own name, so its new name shows there only in hover labels and Joybot.

## What is left
- [x] Rename strings (all languages), Java/Kotlin user text, help and tips JSON.
- [x] New names in Joybot's matchers (help search, tool router, create tree, room colours).
- [x] Update tests and emulator scripts that look for the old words on screen.
- [x] Build, unit tests, cloud emulator shots (lobby, MusicScape, TitleScreen).
- [x] STATE, roadmap row, S24 answered, POINTS (TX-d -1; NAME-1 +2 until it lands).
- [x] Land on `joy-creator`: owner's "Yes land it" relayed by the orchestrator 12-18; rebased over 16 commits (one POINTS conflict, totals recounted), cloud suites re-run green on the rebased tip `993bcbd19`, then `git pull --rebase` + plain push.
- [ ] The owner sees the names on his phone in his next hands-on pass (POINTS TX-e).
- [ ] Later, if wanted: a store-listing changelog for the next version (fastlane `changelogs/37.txt` is history and
      still says VisLab/TextLab); the Play Store listing text in the console once it exists.

## Specs, handoffs and evidence
- Lyrics: `tasks/sizzle/LYRICS_DRAFTS.md` (the sizzle-song session's branch).

## Files and traps
- Kept on purpose (saved work, packs, Joybot tool names): ids `vislab` / `textlab`, enum values `VISLAB` / `TEXTLAB`,
  tool names `vislab_*` / `textlab_*`, `.vis.json` / `.text.json`, asset folders `vislab/` and `textlab/`, the
  `TextLab exports` folder in the app's own storage (only used when there is no Joy Creator folder), log tags,
  resource names (`lobby_room_viz`, `s_room_textlab`, `ic_room_vislab`), wing roadmap file names.
- Translations write the room names in Latin letters ("VisLab", "Viz Lab", "TextLab"), so the rename is the same
  word swap in every language.
