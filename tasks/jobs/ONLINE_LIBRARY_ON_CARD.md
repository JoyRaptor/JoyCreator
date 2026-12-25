# My online library: a way in on the card itself

A proposal. No app code is written; the Studio session decides, because it touches their editor file. Line numbers are at
`e877cb3b0e`.

## 1. The proposal

### What a person sees today with a full-screen card selected

- The card shows live in the preview. The tool row has only the general video tools (Split, Volume, Crop and so on), and
  none of them is about the card. No drawer opens.
- A double tap on the card, in the preview or on the timeline, opens "Slide code". Nothing on screen says so.

### The one place: a small pill on the card in the preview, at its top left

- Words: **"Style, picture, font"**. Hover label, also read out by a screen reader: "Pick a style, picture or font for this
  card from my online library".
- A tap opens the "My online library" sheet straight over the card, with no code in between. Picking works as it does now:
  one Undo step, "Edit slide code".
- Double tap and the button in Slide code stay as they are.
- Why not the tool row: its tools are never hidden, so the button would stand there for every ordinary video too, and it
  would need more shared lines (tool registry, ids, click binding).

### It doesn't hide the card's words

**It fades away after 3 seconds, and one tap on the card brings it back for 3 more.** It shows when a card comes into the
preview. While it is away, a tap where it was only brings it back. With a screen reader on, it stays.

This is the simplest that works. Outside the card's edge there is often no room: a card in the film's own shape can fill
the preview.

### Its touch area is 48 dp, and it takes no double tap and no drag

The pill never takes a touch itself. Touches go through it to what is under it, as if it weren't there. Its helper listens
on the card (a touch listener that always answers "not mine"), and only a finished single tap inside the pill's area, at
least 48 dp high and wide, opens the library.

- A double tap that starts on it reaches the card and opens Slide code, as today.
- A drag that starts on it goes where it goes today.
- An object, caption or handle lying over that corner still gets its touches first.
- The price: the library opens about a third of a second after the tap, because it waits to see that no second tap comes.

### When it shows

- Only for full-screen cards. It goes with the live card's own view, which no other clip and no card on top of the video
  uses.
- Not while the film plays: the live card is hidden then, and `showSlidePreview` stops the player before it shows one.
- Never in the film: the film is drawn from the card's own page, not from the screen.

### The editor file: one line and one small method, nothing existing changed

In `makeSlidePreview()`, right after line 15653 (`slidePreview.setOnDoubleTapListener(...)`):

```java
cc.joycreator.library.CardWayIn.on(slidePreview, this::showOnlineLibraryForCurrentSlide);
```

After `showSlideCodeSheetForCurrentSlide()` (ends at line 59358):

```java
/** "Style, picture, font" on the card in the preview: My online library, without the code. */
private void showOnlineLibraryForCurrentSlide() {
    final Clip clip = findClipById(loadedSlideClipId);
    if (clip == null || !clip.isGeneratedSlide()) return;
    java.io.File f = slideHtmlFile(clip.getGeneratedSource().htmlUri);
    final String html = f == null ? null : com.fadcam.ui.faditor.slides.SlideHtmlReader.read(f);
    if (html == null) {
        JoyToast.error(this, R.string.studio_toast_slide_code_not_found, Toast.LENGTH_SHORT).show();
        return;
    }
    cc.joycreator.library.OnlineLibrarySheet.over(html,
            com.fadcam.ui.faditor.slides.SlideFiles.slidesDir(projectStorage.projectDir(project.getId())),
            picked -> applySlideCodeEdit(clip, html, picked, false)).show(getSupportFragmentManager(), "onlineLibrary");
}
```

These lines are not compiled yet; the signatures are read from the code. Everything else is in the library's own files: a
new `cc/joycreator/library/CardWayIn.java` (the pill, its place, its fading, its touches), two strings in
`strings_online_library.xml`, and the walk in `StudioOnlineLibraryTest`.

### What the test will show before this lands

On phone and tablet: the pill comes, fades and comes back; its area is at least 48 dp; a tap opens the library; a double tap
that starts on it opens Slide code; a drag that starts on it doesn't open anything; it is gone for a video clip and while
playing; it has its hover label. The touch rules above are read from the code, not tried yet.

### For the Studio session to say yes or no to

1. The pill would be a child of `player_container` at elevation 7 dp: above `missingOverlayView` (6), below
   `previewHandlesOverlay` (8). It sets its own elevation, so `PREVIEW_STACK_DP` needs no new line. If you want it in that
   list, that is one more line in each of the two arrays.
2. Why top left: captions usually sit at the bottom, and pictures from the emulator show a "Bend" pill at the top right when
   something on top is selected. Where that one is made was not found. On a narrow preview the two could meet; the first
   pictures will show it.
3. The known `selectSegment` fault (a card put in front of the selected first clip) hides the live card, and so the pill,
   until it is mended.
4. The branch starts from `joy-creator`. `claude/free1-studio` changes the same file.

## 2. Cards on top of the video: a job of its own, later (P124)

The sheet can be used as it is. The edit behind it cannot: `applySlideCodeEdit` works on full-screen clips only. A card on
top (`TextOverlayItem`) needs:

- the same checks, with the new page written under a **new file name** so Undo can go back;
- a fresh `GeneratedSource` with its rendered frames cleared, and one Undo step that swaps old and new;
- the view on screen made anew: `TextOverlayLayer.setData` keeps its views when the items are the same, so an explicit
  `rebuild()` is needed;
- save, and the render in the background (`renderSlidesInBackground()` already covers these cards);
- its own way in: a double tap there opens the type editor today.

Reckoned at 40 to 60 lines in the editor plus tests. Joybot's `set_slide` (`ai/actions/SlideActions.java`) already changes
both kinds with one Undo and is the model. Because of that, our words "A card on top of the video can't be changed once it
is added" are not strictly true today: Joybot can. They should change in that job.
