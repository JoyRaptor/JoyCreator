Picked: Library font tiles show a real sample line (audit Table 1 row 3, job 14 step 3.1) (Library; queue position 1)

Ranked items 1-15 each already have a result note, a branch or a landing. The VisLab "unreadable look" row (VL-01) is already
fixed on joy-creator (`StudioVis.cannotDraw`, commit 27059ab1a); the audit row is stale.

**What was wrong:** a font tile in the Library drew the font's name and just "Aa". A symbol or capitals-only font could show
boxes, and a good font told you little about itself.

**What changed**
- New `app/src/main/java/com/fadcam/ui/library/LibraryFontSample.java` (pure Java): picks the longest sample line the font can
  fully draw ("The quick brown fox 123", then shorter or capitals-only versions, down to "Aa"), or none.
- `LibraryThumbs.bind` uses it (asks the font with `Paint.hasGlyph`). If the font draws none of it, the tile keeps the kind's
  glyph instead of boxes. Removed the now-unused `library_font_sample` string.
- Test `tools/jvm-harness/LibraryFontSampleTest.java`, runner `run-libraryfontsample.sh`.
- Audit row marked "built by cloud job 20 run 47239917161, phone check owed".

**Test:** failed first because the class did not exist (`20-fontsample-fail-first.txt`: javac "file not found"); then 5/5 pass
(`20-fontsample-pass.txt`). `:app:compileDefaultDebugJavaWithJavac` compiles; `run-libraryclassifier.sh` has 0 failures.

**Needs the Note 9:** look at Library with a few fonts (a script font, a capitals-only font, a symbol font): the tile text may
be too long for a small tile (it wraps; not checked on a screen).

**Not done:** no animated or cached font previews (job 14 decisions); `tasks/STATE.md` not changed (small tile detail).
