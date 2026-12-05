# FREE-1 clean-room spec: "What's New" and the update prompt

Behaviour only, no old code. The writer of the new classes **must not open, search inside or diff** these
old files (that is what makes the rewrite clean):

`com/fadcam/ui/WhatsNewActivity.java`, `com/fadcam/utils/ChangelogParser.java`,
`com/fadcam/ui/UpdateAvailableBottomSheet.java`, `com/fadcam/ui/BetaUpdateBottomSheet.java`,
`com/fadcam/ui/UpdateRainView.java`, `com/fadcam/services/UpdateCheckService.java`,
`res/layout/activity_whats_new.xml`, `res/layout/bottomsheet_update_available.xml`,
`res/layout/bottomsheet_beta_update.xml`.

New code: package `cc.joycreator.updates` in `app/src/main/java/cc/joycreator/updates/`, small single-purpose
Java classes. Views are built in code (no new layout XML) in the Joy Creator house style (`com.fadcam.ui.faditor.Studio`
colours, `com.fadcam.ui.type.Type` fonts, `com.fadcam.ui.faditor.SheetKit`, `com.fadcam.ui.dialogkit.KitSheet.skin`
for bottom sheets, `com.fadcam.ui.size.ContentColumn.keep(root)` for wide windows). Dp values modest and dense.
Every tappable view has a content description (it becomes its hover label). Logging: `com.fadcam.FLog`.

## A. Release check (pure parts must compile with only a JDK, no Android imports)

- Feed: `https://github.com/JoyRaptor/JoyCreator/releases.atom`.
- Each Atom entry has an `<id>` whose last path segment is the git tag. Only tags starting with `v` count.
  Version = tag without the `v`. A version containing `beta` is a beta, otherwise stable. The feed is newest
  first: take the first of each kind. Release page: `https://github.com/JoyRaptor/JoyCreator/releases/tag/<tag>`.
  The feed-level `<id>` (not a release) must not be mistaken for a release.
- Version order: numeric major.minor.patch. `x.y.z-betaN` (case-insensitive) is beta N; `x.y.z-beta` is beta 1;
  anything else starting `x.y.z` counts as the final release. A final release is newer than any beta of the same
  numbers; a higher beta number is newer. Text that does not start `x.y.z` counts as 0.0.0. A null on either side:
  "not newer". The running version looks like `4.0.0` or `4.0.0-beta10`.
- Answer object: stable version + url, beta version + url (null when none), `hasStable` / `hasBeta` (only when newer
  than the running version), `failed` (the feed could not be read: network error or HTTP status other than 200),
  `hasAnyUpdate()`. A readable feed with no releases is NOT a failure.
- Checker: blocking call `check(currentVersion)` for a worker thread, 10 s connect/read timeouts. Remember the last
  non-failed answer in memory (`lastAnswer()`, may be null). **In the Play build (`com.fadcam.BuildConfig.PLAY_BUILD`)
  it must never touch the network, offers nothing and is not a failure.** Make the network fetch injectable
  (a tiny interface) so the checker's logic is tested without a network or Android; keep BuildConfig out of the
  tested class (pass a boolean).

## B. Release notes

- Source of truth is a small Markdown subset: HTML comments (possibly multi-line) are hidden; `# `, `## `, `### `
  headings; `- ` bullets; a line `---` is a divider; `![alt](file)` is a picture shipped in `assets/changelog/`;
  `[text](http…)` is a link; `**bold**`; blank lines separate paragraphs; anything else is a paragraph. Emoji pass
  through. Nothing in the text may ever be interpreted as HTML or script (no WebView).
- Parse into a plain list of blocks (pure Java, tested). Rendering to Android views is a separate class. Links open
  in the browser (only http/https). A missing picture file is simply skipped.
- Offline notes: asset `changelog/main.md`. Online notes (update prompt only):
  `https://raw.githubusercontent.com/JoyRaptor/JoyCreator/joy-creator/CHANGELOG.md`. If it cannot be fetched or is
  not HTTP 200, show no notes at all. Never fetched in the Play build. Load off the main thread; ignore answers that
  arrive after the screen is gone.

## C. "What's New" screen: `cc.joycreator.updates.WhatsNewScreen extends AppCompatActivity`

- Full screen, ground colour `Studio.GROUND`, status and navigation bars the same; content clear of system bars.
- Top: title `R.string.legacyv2_whatsnew_title`, intro `R.string.legacyv2_whatsnew_intro`, a close (X) button
  (`R.string.desc_close`). Middle: the offline notes, scrolling, with a thin bar showing how far they have been read
  (content description `R.string.legacyv2_whatsnew_progress_desc`). Bottom: the line
  `R.string.legacyv2_whatsnew_reenable` and a primary button `R.string.legacyv2_whatsnew_got_it`.
- The button works at once (no countdown, no forced wait).
- Leaving by X, Got it or system Back: first `SharedPreferencesManager.getInstance(this).setShowOnboarding(false)`.
  Then, if the screen is NOT the root of its task, just finish (the person lands where they were). If it IS the
  task root (opened after an app update, the main screen closed itself), start `com.fadcam.MainActivity` with
  NEW_TASK | CLEAR_TASK and finish.

## D. Update prompt: `cc.joycreator.updates.UpdateSheet extends BottomSheetDialogFragment`

Two static factories, state in fragment arguments (survives recreation).

- `UpdateSheet.stable(version, pageUrl)`: heading `R.string.update_available_title`; a version line
  "v<running>  →  v<new>" using `R.string.legacyv2_update_versions` with the old part faded (`Studio.INK_FAINT`) and the
  new part `Studio.GO` (accessibility text `R.string.legacyv2_update_versions_desc`); the online notes under a small
  `R.string.changelog_label` header when they arrive (nothing otherwise), scrollable if long; one primary button
  `R.string.visit_github` opening pageUrl in the browser (default `https://github.com/JoyRaptor/JoyCreator/releases/latest`);
  a close button (`R.string.desc_close`).
- `UpdateSheet.beta(version, pageUrl)`: heading `R.string.update_beta_title`, the same version line, body
  `R.string.update_beta_desc`, primary `R.string.update_get_beta` (open page, close the sheet), secondary
  `R.string.update_maybe_later` (close).
- No animation libraries, no rain/confetti views.
- The running version comes from the package manager (`versionName`).
- Opening a link on a phone with no browser must not crash.

## E. Public surface the rest of the app calls (names fixed)

```
cc.joycreator.updates.ReleaseVersion      static boolean isNewer(String current, String candidate)
cc.joycreator.updates.UpdateAnswer        public final fields: stableVersion, stableUrl, betaVersion, betaUrl,
                                          hasStable, hasBeta, failed; boolean hasAnyUpdate()
cc.joycreator.updates.Updates             static UpdateAnswer check(String currentVersion)   (blocking)
                                          static UpdateAnswer lastAnswer()                   (nullable)
cc.joycreator.updates.UpdateSheet         static UpdateSheet stable(String version, String url)
                                          static UpdateSheet beta(String version, String url)
cc.joycreator.updates.WhatsNewScreen      the activity
```

## F. Tests

A JDK-only harness test `tools/jvm-harness/UpdatesTest.java` with `tools/jvm-harness/run-updates.sh` (copy the shape of
`run-itemlabel.sh`), covering version order, feed parsing (including the feed-level id, non-v tags, betas), failed
fetch vs empty feed, Play build never fetching, and the notes parser (comments, headings, bullets, divider, picture,
link, bold, hostile `<script>` text staying plain text, and the real `app/src/main/assets/changelog/main.md`). Add
`updates` to `STUDIO_SUITES` in `tools/jvm-harness/run-studio-all.sh`. **Failing first:** write the test and
compile-only stubs, run it and keep the failing output, then implement.
