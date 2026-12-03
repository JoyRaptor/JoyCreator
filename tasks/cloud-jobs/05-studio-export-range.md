# Job 05: Studio export a range: from the playhead to the end, or typed times (owner, 12-02)

**His words:** "When I hit the export button and I wanted to type in a range or have it go where I could say from where my playhead is
to the end, it wouldn't do that. I had to go and export straight from dropping the bookmarks."

**Where:** the Studio export sheet (`app/src/main/java/com/fadcam/ui/faditor/export/`, `ExportSheetParts`), and the existing region
export from timeline marks (STU-3, b3c2b23b0).

**Build, reusing the region export path that already works (no second exporter):**
- A "Range" row in the export sheet with choices:
  - Whole project (default)
  - From the playhead to the end
  - From the start to the playhead
  - A marked region (when regions exist)
  - Custom: From and To fields that accept m:ss.mmm or seconds, prefilled from the playhead
- Show the resulting length live, and reject To ≤ From with a plain message.
- Pure range logic in its own class with host tests: clamping, the playhead at 0 or at the end, typed formats, and a region picked.
- Follow the house look (flat pills, cyan for chosen; see `tasks/AGENT_START.md` and existing sheet parts). Every control gets a
  hover label. Compile the app and run the Studio suites.

**Phone check owed:** export "playhead to end" from the middle of a project. The exported length should match.
