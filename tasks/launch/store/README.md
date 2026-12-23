# Store and legal drafts (SHOW-2), 2026-12-18

Everything Google Play needs in words, drafted for the owner to approve in one sitting. **Nothing here is published,
submitted, posted or sent.** Read against `joy-creator` at `df73aef74`; each claim cites the code it rests on.

| File | What it is |
|---|---|
| [privacy-policy.md](privacy-policy.md) | The privacy policy, plain English. Becomes `PRIVACY.md` and `docs/privacy.html` once approved |
| [data-safety.md](data-safety.md) | Play's Data safety form, question by question, with code evidence |
| [what-the-app-sends.md](what-the-app-sends.md) | Everything the app sends, what is encrypted, and what must change before we may say Yes |
| [store-listing.md](store-listing.md) | Title, short and full description, what's new, category, tags, pictures needed |
| [permissions.md](permissions.md) | Why each sensitive permission and foreground service; what the Play build removes |
| [release-checklist.md](release-checklist.md) | Signing, size, target SDK, Play Console forms, content rating, closed test, going public |
| [owner-questions.md](owner-questions.md) | Fourteen short questions only the owner can answer (14 new 12-23; 15 to 17 decided and built) |

These supersede the 11-14 drafts in `tasks/store/` and `tasks/SHOW2_play_declarations.md` (kept as history). Counted
in `tasks/POINTS.md` section "Store and legal" (rows SH2-a to SH2-n).

**Read again 12-23 at `83db4419b`** (Remote rebuilt, several phones, sharing a drawing, earlier versions, voice
clean-up): privacy policy, data safety, permissions, questions 14 to 17 (only 14 is open). Each file says at its top what changed.

**Corrections to the 11-14 drafts found while re-reading the code:**
- The old privacy policy says "no crash reporting": there is now an opt-in crash report (CRASH-1, share sheet only).
- Remote is in the Play build again (pairing-code lock, 11-15); the update check and online release notes are not.
- What's New no longer loads an icon file from cdnjs; Remote's page loads nothing from the internet (12-22 rebuild).
- `HIGH_SAMPLING_RATE_SENSORS` was declared but unused; the Play build drops it since 12-22 (SH2-d).
