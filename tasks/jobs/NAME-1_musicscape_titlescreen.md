# NAME-1: VisLab becomes MusicScape, TextLab becomes TitleScreen

**Milestone:** M4  ·  **State:** 🔨  ·  **Owner:** name-rename (Claude Opus 5.5, side session of the sizzle-song session)  ·  **Checked:** 2026-12-18 against `46de418a0`

## Why it matters (for the user)
The owner's launch song (`tasks/sizzle/LYRICS_DRAFTS.md`, written in the sizzle-song session; not on `joy-creator` yet) already sings the new room names: **MusicScape** for the
music visualiser lab and **TitleScreen** for the film-poster lettering lab. The app has to say the same words
at launch, everywhere a person reads a room name: the lobby, the rooms, hover labels, Joybot's help and tips,
the "make something" tree, the Library and Studio.

## Done when
- [ ] The name check is written down (web, Play Store, USPTO; not legal advice) and shows no serious clash.
- [ ] Every user-visible "VisLab", "Viz Lab", "TextLab", "Text Lab" (and capitals) reads MusicScape / TitleScreen:
      Android strings in every language, the lobby, room titles, hover labels, Joybot help (HelpBook +
      `assets/joybot/help/*.json`), tips (TipBook + `assets/joybot/words/*.json`), the create tree, the lobby guide,
      share-in, export notes, JoyBrush's text tool.
- [ ] Joybot understands the new names when a person types them (help search, tool router, create tree, room colours),
      and still understands the old ones.
- [ ] Nothing that loads saved work changed: internal ids (`vislab`, `textlab`, `VISLAB`, `TEXTLAB`), packages,
      class names, `.vis.json` / `.text.json`, pack ids and kinds, asset folders, prefs keys, folder names on disk.
- [ ] Builds; the unit tests the change touches pass; cloud emulator screenshots of the lobby and both rooms show the new names.
- [ ] STATE.md rows, help mappings, the roadmap row updated; `python -B tools/check_joybrush_docs.py` passes.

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
Started 2026-12-18 on `claude/laughing-swanson-07b1ad`.

## What is left
- [ ] Rename strings (all languages), Java/Kotlin user text, help and tips JSON.
- [ ] New names in Joybot's matchers (help search, tool router, create tree, room colours).
- [ ] Update tests and emulator scripts that look for the old words on screen.
- [ ] Build, unit tests, cloud emulator shots (lobby, MusicScape, TitleScreen).
- [ ] STATE, roadmap row, S24 answered, POINTS.

## Specs, handoffs and evidence
- Lyrics: `tasks/sizzle/LYRICS_DRAFTS.md` (the sizzle-song session's branch).

## Files and traps
- Kept on purpose (saved work, packs, Joybot tool names): ids `vislab` / `textlab`, enum values `VISLAB` / `TEXTLAB`,
  tool names `vislab_*` / `textlab_*`, `.vis.json` / `.text.json`, asset folders `vislab/` and `textlab/`, the
  `TextLab exports` folder in the app's own storage (only used when there is no Joy Creator folder), log tags,
  resource names (`lobby_room_viz`, `s_room_textlab`, `ic_room_vislab`), wing roadmap file names.
- Translations write the room names in Latin letters ("VisLab", "Viz Lab", "TextLab"), so the rename is the same
  word swap in every language.
