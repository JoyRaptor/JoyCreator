# Job 06: Studio bookmarks and regions you can see and set (owner, 12-02)

**His words:** "I could drop a bookmark with the start flag, but then when I tried to scrub to drop a bookmark for the end, to set
the end region, I couldn't access it. It would close if I tapped outside of it ... I couldn't see the bookmarks. I could only see it
highlighted when I was on a bookmark. It would change colours, but I couldn't see the bookmarks."

**Where:** STU-3 timeline marks (b3c2b23b0; card `tasks/jobs/STU-3_timeline_marks.md`), the editor's timeline ruler and the marks
sheet in `app/src/main/java/com/fadcam/ui/faditor/`.

**Fix:**
1. **Marks are always visible:** every bookmark draws as a small flag on the ruler (named ones show their name on hover or long
   press), and regions draw as a tinted band between their start and end. Today a mark shows only when the playhead sits on it.
2. **Setting a region end while scrubbing:** after "Start region here", the marks control must stay reachable while you scrub. For
   example, a small floating "End region here" chip stays on screen until you tap it or cancel. Tapping outside must not lose the
   half-made region. One undo step for the finished region.
3. **Jump to marks:** the previous and next mark buttons, or tap a flag to jump there.

Use pure logic with host tests (region start/end pairing, ordering, undo as one step). Follow the house look, and give every new
control a hover label. Compile the app and run the Studio suites.

**Phone check owed:** drop a start, scrub, tap End region; the band shows; export the region.
