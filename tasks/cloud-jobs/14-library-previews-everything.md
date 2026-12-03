# Job 14: a premium Library: a good-looking, preferably animated preview for every kind of file (owner, 12-02)

**His words:** "There were a lot of file types that didn't have previews. Make sure there are nice-looking previews for every type of
file: Avatar, sprite, text, video, image ... brushes or anything. Do an audit of everything that can have a look and figure out how to
make it look nice in a way that doesn't spam a whole bunch of extra files in the directory ... preferably animated where we can, like
shimmering or rotating or parallax for the text, loops for the sprites and sprite clips. Fonts should be visible with a font preview.
Everything should be a premium browser experience on the phone."

**Background:** PREVIEW-1 (`tasks/jobs/PREVIEW-1_part_previews_everywhere.md`) built part previews in nine lists. TextLab has WebP
previews and PackShelf. The Library is in the app's library package (find `Library` fragment/adapter). File-home rules are in memory
and `tasks/AGENT_START.md`: one user-picked Joy Creator folder, readable names, hand-editable JSON, and no clutter.

**Step 1, audit:** write `tasks/audits/LIBRARY_PREVIEWS_20261202.md`, a table of every item kind the Library lists (projects per room:
Studio, JoyBrush, SpriteLab sheets and clips, VisLab looks, TextLab looks, Avatar characters and scenes, images, videos, audio, fonts,
brushes, papers, packs). For each: what it shows today (in the code), what it should show, still or animated, and where the preview
comes from.

**Step 2, design for no clutter:** previews are generated on demand and cached in the app's cache directory (or one hidden
`.joycreator/previews/` store keyed by file path + modified time), never as loose files beside the user's work. Evict old ones,
regenerate when the source changes, and keep a cheap placeholder while generating. Animation runs only for visible tiles; stop
off-screen; respect battery and reduced motion with a slower loop, but never a blank tile.

**Step 3, build in this order:**
1. Fonts: the font's name drawn in itself, plus a short sample.
2. Sprites and sprite clips: loop their frames.
3. Avatar characters: a gentle idle (breathing or blink), or their posed picture if motion isn't cheap.
4. TextLab and text: the look rendered, with a slow shimmer or parallax.
5. Video: poster plus a short muted scrub loop on focus.
6. Images: proper thumbnails.
7. Brushes and papers: a sample stroke on the paper.
8. Audio: a waveform.

Each kind gets a small preview-maker class with a host test where the logic allows (cache keys, invalidation, frame timing), all in
the house look (rounded tiles, quiet greys, no emoji). Compile the app and run the suites. If it's too big for one run, finish whole
kinds in that order and list the rest.

**Phone check owed:** scroll the Library with every kind present. It should be smooth, animated tiles should loop, and nothing new
should appear in the user's folders.
