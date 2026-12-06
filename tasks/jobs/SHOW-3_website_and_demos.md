# SHOW-3: Website, screenshots, demo video, recordings

**Milestone:** M4, after M2  ·  **State:** ⬜  ·  **Owner:** open  ·  **Checked:** 2026-10-27

## Why it matters
The owner plans to record himself building things and use snippets on the website. It is visually heavy,
so the app's look (M2) has to be settled first, or every recording goes stale.

## Done when
- [ ] A website (GitHub Pages is enough) with the owner's recordings, built from STATE's 🟢 features.
- [ ] Store screenshots, the feature graphic and icon, and a 60–120 second demo video.

## Where it stands
- Design record (now in git): `tasks/design/Zai-potential-website-landing-page-desighn.html`.
- Icons in the repo root: `JoyCreator-icon-director-512.png`, `JoyCreator-icon-expanse-512.png`; branding assets
  in the main folder's untracked `JoyCreator new branding assets/` (the owner's; not in git).

## Plan (L29 prep, 2026-11-15)
Sizzle storyboard, shot list, Play store pictures and lobby room reels are planned in `tasks/show/`:
[SIZZLE_STORYBOARD](../show/SIZZLE_STORYBOARD.md), [SHOT_LIST](../show/SHOT_LIST.md), [STORE_SHOTS](../show/STORE_SHOTS.md), [REEL_PER_ROOM](../show/REEL_PER_ROOM.md).
Nothing filmed yet; filming is week 3.

## What is left
- [ ] Wait for M2's front door.
- [ ] A shot list from STATE's best 🟢 features; the owner records; agents cut snippets and build pages.

## 11-23: website first draft (build queue job 3)
- Built in `docs/` (where GitHub Pages is pointed, per OWNER_CLICKS): home, JoyBrush, Studio, VisLab, TextLab, SpriteLab,
  Avatar Studio, Library, Joybot, contact, plus the existing privacy, tester and names pages. Text lives in
  `tools/site_pages.py`; rebuild with `python -B tools/make_site.py`. System fonts, no outside scripts or trackers, no prices.
- Checked at 360 px wide in the browser pane: no sideways scroll. Not seen by the owner.
- Placeholders (the page shows a Draft banner while any remain): sizzle video, a screenshot per room, Play Store link,
  contact email (studio@joycreator.cc stand-in).
- Owner decides: room colours (taken from the palette; JoyBrush magenta, Studio green, VisLab indigo, TextLab orange,
  SpriteLab yellow, Avatar purple, Library blue, Joybot cyan), whether Avatar Studio gets a page before it ships, the email.

## 12-06: website text and screenshot plan refreshed (thread "Refresh feature list and store assets", no phone)
- Website: Avatar Studio page now says what the room does (it ships, owner ruling 11-28); JoyBrush note says in-betweens are built and being checked; the home page mentions characters you perform. TextLab's name is one constant in `tools/site_pages.py` (`TEXTLAB_NAME`) and its page carries a placeholder until the owner picks the final name, so the Draft banner stays. Rebuilt with `python -B tools/make_site.py`. Not looked at in a browser this time (text-only changes).
- Store pictures: [STORE_SHOTS](../show/STORE_SHOTS.md) has a 12-06 section: Google's rule is now 2.3 : 1 (still use 9:16 canvases to count for recommendation), each picture's status from STATE, Avatar as P9 after the owner's Note 20 pass, and which shots the cloud emulator can take versus the Note 9.
- Next without the phone: an emulator script for P1, P6, P9, the lobby and the tablet shots.
