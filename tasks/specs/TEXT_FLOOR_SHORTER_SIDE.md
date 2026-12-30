# The smallest text, measured on the shorter side

A note, no code. Written 2026-12-29 against joy-creator 8210d515f5; every line number below is from that commit.

## Why this came up

The Wikipedia card's credit on a tall film (1080x2520) could not be set small enough to keep a web address on one line. The credit was already at Studio's smallest size, and on a tall film that smallest size is large: nearly as large as the card's points.

## What the floor is today

`TextOverlayItem.setSizeFraction` (`app/src/main/java/com/fadcam/ui/faditor/model/TextOverlayItem.java:883-885`) keeps a size between 0.02 and 10.

The size is a fraction of the film's **height**. The letters are drawn `fraction x height` pixels tall. So the smallest letters are 2 percent of the height, whatever the width is:

| Film | Smallest letters today |
|---|---|
| 1920x1080 (wide) | 21.6 px |
| 1080x1080 (square) | 21.6 px |
| 1080x1920 (tall) | 38.4 px |
| 1080x2520 (very tall) | 50.4 px |

On a tall film the smallest text is about twice as large as on a wide film of the same width, though the room across is the same 1080.

## What a floor on the shorter side would be

The smallest letters would be 2 percent of the **shorter side**. The fraction stays a fraction of the height (see "Existing films" for why it must); only the lowest fraction allowed becomes `0.02 x shorter side / height`.

| Film | Lowest fraction today | Lowest fraction after | Smallest letters today | Smallest letters after |
|---|---|---|---|---|
| 1920x1080 | 0.02 | 0.02 | 21.6 px | 21.6 px |
| 1080x1080 | 0.02 | 0.02 | 21.6 px | 21.6 px |
| 1080x1920 | 0.02 | 0.01125 | 38.4 px | 21.6 px |
| 1080x2520 | 0.02 | 0.00857 | 50.4 px | 21.6 px |

Wide and square films: nothing changes. Tall films: a person could set text down to the same 21.6 px a wide film already allows.

## Existing films

**A saved film keeps its sizes and no text in it would be drawn at a different size**, as long as the change is only to the lowest value allowed and the fraction still means "of the height".

Why that holds:

- A project is read back through the constructor, which takes the saved number as it is and does not pass it through the floor: `ProjectStorage.java:4276-4285` calls the constructor at `TextOverlayItem.java:624-634`. It is written at `ProjectStorage.java:3155`.
- Every drawing place multiplies the fraction by the frame's height (list below). None of them reads the floor.
- Lowering a floor cannot move a value that already sits above it. Every saved size is 0.02 or more today, and 0.02 stays allowed on every shape.

What must NOT be done: changing what the fraction means (making it a fraction of the shorter side). That would shrink every text in every saved tall film (to 56 percent on 1080x1920, to 43 percent on 1080x2520). The table above is only true if the meaning stays.

So the only thing that changes is the smallest size a person (or Joybot, or the card) can set from then on, and only on films taller than they are wide.

One thing to know: the same class also holds pictures laid over the film, and for a picture the size is its height as a fraction of the film's height. If the floor is lowered in the one shared place, the smallest picture on a tall film gets smaller too. That may be wanted or not; it is a choice (below).

## The hard part: the text does not know the film's shape

`setSizeFraction` receives a number and nothing else. It cannot tell a tall film from a wide one. A floor on the shorter side needs the film's width and height at every place that enforces the floor. Those places are:

| Where | File and line | What it does |
|---|---|---|
| The floor itself | `model/TextOverlayItem.java:884` | 0.02 to 10 |
| A size key on the timeline | `model/TextOverlayItem.java:2749-2750` | same bounds for a keyframe |
| Fitting the size track | `model/TextOverlayItem.java:1499`, `1517`, `1521`, `1523` | same bounds |
| Picture cover sizes | `model/TextOverlayItem.java:1610`, `1841`, `1845`, `1849`, `1858` | pictures only |
| The Scale row in the look sheet | `FaditorEditorActivity.java:36411` | row runs 0.02 to 10, shown as 2% to 1000% |
| The Scale row in the drawer | `FaditorEditorActivity.java:44593` (and X, Y at `44595`, `44597`) | same |
| The handles on the preview | `FaditorEditorActivity.java:34171`, kept in `transform/AffineTransformHost.java:100` | a drag cannot go below 0.02 |
| Writing the Scale row's value | `FaditorEditorActivity.java:41222` | through the setter |
| Handle drag, size | `FaditorEditorActivity.java:35705` | through the setter |
| Two-finger pinch on the text | `overlay/TextOverlayLayer.java:2057` | through the setter |
| Joybot, size of a text | `ai/actions/TransformActions.java:50`, `172-173` | 0.02 to 10, told to the person |
| Joybot, text look | `ai/actions/TextLookActions.java:137` | through the setter |
| Older chat tools | `ai/AIToolExecutor.java:4418`, `4426` | 0.02 to 0.6 |
| Edit scripts | `ai/EditScriptApplier.java:288` | refuses below 0.02 |
| The Wikipedia card | `cc/joycreator/wiki/ExplainerCard.java:34` (`SMALLEST`), used at `94`, `130`, `131`, `165`, `195` | its own copy of 0.02 |

(All `FaditorEditorActivity`, `model`, `overlay`, `ai`, `transform` paths are under `app/src/main/java/com/fadcam/ui/faditor/`.)

Not touched by this: captions have their own size and their own bounds (0.02 to 0.6, `model/Clip.java:347`, `model/AudioClip.java:244`, `FaditorEditorActivity.java:31166`, `31186`, `50762`); stickers have their own floor of 0.01 (`sprite/SpriteOverlayItem.java:302`).

## Every place that reads the size to draw or measure

All multiply by the frame's height; none would change.

| Where | File and line |
|---|---|
| Preview, plain text | `overlay/TextOverlayLayer.java:1317`, `1374` |
| Preview, pictures | `overlay/TextOverlayLayer.java:1430`, `1450-1451`, `1704-1714`, `1822-1827`, `1939-1949` |
| Preview, text with a look or motion | `overlay/TextOverlayLayer.java:1659`, `1945` |
| Export, plain text | `overlay/TextOverlayRenderer.java:37-38`, `55`, `66` |
| Export, text with a look | `export/TextFxRaster.java:85` |
| Live preview textures | `compositor/OverlayTextureCache.java:76`, `170`, `196`; `compositor/FxLivePreviewController.java:1993` |
| Sound-picture frames | `app/src/main/java/com/fadcam/vislab/studio/StudioPictures.java:153` |
| Links between objects | `links/ObjectLinks.java:140`, `193`, `198`; `model/LinkFollower.java:46` |
| Size at a moment | `model/TextOverlayItem.java:2536`, `2555-2558` |
| Saved and read | `project/ProjectStorage.java:3155`, `4283` |
| Joybot telling the size | `ai/actions/InspectActions.java:234` |
| The Wikipedia card | `cc/joycreator/wiki/ExplainerCard.java:103`, `133`, `216`, `277`, `281`, `295`; `cc/joycreator/wiki/WikiCardDoor.java:153`, `157` |

I found these by searching for the three names (`getSizeFraction`, `setSizeFraction`, `sizeFraction`) in `app/src/main`. I read the lines named in the first table and the drawing lines for text; I did not read every picture and link line in full.

## The Scale row a person sees

The row shows the size as a percentage of the film's height, from 2% to 1000%. With the new floor its lowest value on a tall film would read about 1.1% (1080x1920) or 0.9% (1080x2520). Whether the row shows a fraction of a percent was not checked; if it rounds to whole percents, the lowest steps on a tall film would all read "1%".

## Export against preview

Preview draws letters at `fraction x the preview's height`, never below 1 px (`TextOverlayLayer.java:1374`). Export draws plain text at `fraction x the export's height`, never below **8 px** (`TextOverlayRenderer.java:38`); text with a look uses 1 px (`TextFxRaster.java:85`).

Today the 8 px floor is only reached when the exported film is under 400 px high. With the new floor it would be reached when the exported film's **shorter side** is under 400 px. Then the smallest text would come out larger in the film than in the preview.

The export sheet offers Original, 1080p, 720p and 480p. I did not check how "480p" is worked out for a tall film. If it means 480 on the shorter side, the smallest letters are 9.6 px and all is well. If it means 480 high, a 1080x2520 film exports at about 206x480 and the smallest text would be 4 px in the preview's terms but 8 px in the film. That has to be looked at before building.

## The Wikipedia card's credit, as the example

Film 1080x2520, a card with a picture, the address `commons.wikimedia.org/?curid=123456789` (38 letters; on the emulator its width is 19.98 times the letter height).

| | Today | With the floor on the shorter side |
|---|---|---|
| Credit's letters | 50.4 px (cannot go lower) | 23.8 px to start, 21.6 px at the lowest |
| The address across | 1007 px of a 1080 px card | 475 px to start, 432 px at the lowest |
| Room left | fits only by setting the credit block in the middle, edge to edge | fits with more than half the width to spare, flush with the title |
| On 1080x2640 | address must be broken (1055 px with its box is too wide) | whole |

The card would need its own `SMALLEST` (line 34) changed in the same way; today it holds its own copy of 0.02 of the height.

## Pictures

None, on purpose. The harness cannot draw them truly: `tools/jvm-harness/WikiCardTest.java` and `WikiEdgeTest.java` measure text with a ruler (so many letter heights per letter) and draw no letters; there is no Android drawing on the PC. A picture made there would be made up. Real pictures need the emulator and the change itself. The numbers above stand in for them; the 19.98 figure is a measurement from emulator run 52659129506.

## Choices for the owner

1. **Do it, with the film's shape passed in.** The smallest text becomes 2 percent of the shorter side. Wide and square films: no change. Tall films: text can go smaller, down to what wide films already allow. Costs: every place in the first table has to learn the film's shape; a film whose shape is changed afterwards needs a rule (suggested: sizes already set are never moved).
2. **Do it the cheap way: one lower fixed floor** (for example 0.0085, which gives 21.6 px on 1080x2520). No shape needed, one line and the rows. But then a wide film could have letters of 9 px on 1080 high, smaller than today. Simple, but it changes wide films too.
3. **Only the Wikipedia card.** Let the card set its credit smaller than a person can by hand (the saved number is kept as it is when the film is opened). Smallest change, cures the card. But the person then holds a text they cannot set back to that size once they touch its Scale row, because the row would lift it to 2%.
4. **Leave it.** The card's credit is already whole on every shape up to about 1080x2590 after today's mend; it is only large.

With 1 or 2, also to decide: whether pictures laid over the film get the same lower floor (they share the place), or keep 0.02.

Before building any of 1 to 3: check how the Scale row shows values under 1%, and how 480p is worked out for a tall film (the 8 px export floor).
