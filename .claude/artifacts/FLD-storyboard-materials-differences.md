# Story Board in real materials (FLD-d3), round one: where today's board is poorer, and what the design does

Compared: the approved options page (`FLD-storyboard-options.html`, L1 with the pinboard look, H1), today's app
(emulator run 51778849240, `StoryBoard{CardView,Look,Strip,Adapter,Activity}.java`), and the new page
(`FLD-storyboard-materials.html`). Sizes are dp. "Phone" is the Note 9 as the owner uses it: 549 x 1127 dp. The options
page was drawn 412 dp wide, so on it everything is about a third larger to the eye than in the app.

| # | Prototype | Today | The design |
|---|---|---|---|
| 1 | Warm ground, light upper left, dark at the edges | One flat brown gradient, light hardly seen, no surface | Cork, made by code as one repeating tile; one light from the upper left; every shadow falls lower right |
| 2 | Two cards across (46% of the width each) | Three across (30% each): cards look like files again | Two across on an upright phone (45%), five on its side. One number in `fitColumns()` |
| 3 | Picture 62% of the card's height, 6 dp border | About the same share, but in a much smaller card | Picture about 73% of the card, 7 dp of photo paper round it |
| 4 | A real shadow under every card | 3 dp of system elevation, nearly unseen on the brown | A tight contact shadow and a long soft one under the corner that lifts |
| 5 | Tilt 1.4 degrees, three steps | The same three steps, so columns tilt alike with three across | Seven steps, 0.5 to 1.9 degrees, neighbours always differ |
| 6 | Tape over the card's edge, in front | Tape half hidden: only a stub shows above the card | Tape lies over the edge; see-through crepe, torn or zigzag ends, five pieces, no two alike beside each other |
| 7 | Red clip over the edge | Cut off behind the card: a red block | A folded steel binder clip with wire, glint and shadow, hanging from a pin. Some cards have a push pin instead |
| 8 | Notes: flat yellow, also taped | The same, taped | Sticky notes: glued top band, no tape, lower corner curls with its shadow, four paper colours, our own handwriting |
| 9 | Kind in a dark round badge on the picture | The same: looks like a button and covers the picture | Kind printed under the name with its small icon; the picture is free |
| 10 | Number in a flat cyan disc | The same | The same cyan and place, as a round paper sticker: stuck on, not pressable |
| 11 | Length beside the kind ("RECORDING · 4:12") | Kind only | Kind and length (`LibraryItem.durationMs` is already there) |
| 12 | Tag in small amber letters | The same | The tag under a stroke of highlighter |
| 13 | Full-width Send to Studio button | Only the small icon in the top bar | The wide button is back; the icon stays where the owner put it. Two ways to one thing: his call |
| 14 | Strip: loose rounded pictures | The same, on a dark band | One length of film: dark base, holes cut through along both edges, thin bars, amber edge numbers, a sheen; runs off both ends |
| 15 | A note in the strip: 2 dp dashed line | 3 dp dashed line: cannot be hit | A tape splice in the note's colour with its first words: 60 dp to tap, 54 of it tape |
| 16 | Strip total "ABOUT 7:40" | Pieces and notes, no length | Pieces, notes and length |
| 17 | Bottom fades into solid dark | A hard dark panel | A wooden ledge of the board's own frame; cards slide away behind it |
| 18 | Title chevron beside the title | Chevron far away at the right | Beside the title again; the same tap area |
| 19 | No empty board drawn | One line of text on brown | Bare cork, paler where cards hung, spare pins, a scrap of tape, one note that says how, unexposed film |
| 20 | Largest letters not drawn | Letters grow, card does not: picture shrinks to a band, names cut at one word | Card grows with the letters: name on two lines, picture keeps more than half |
| 21 | A pink pin badge on every pinned card | None | Left out too: everything on a board is pinned, so it says nothing and looks like a button |

## Letters on the notes
In the app today: Plex Sans, Plex Mono, Archivo, Ubuntu, Doto, the icon font, and in the text lab Pacifico, Bebas Neue,
Cinzel, Orbitron and Racing Sans One. None is handwriting one would write a note in (Pacifico is sign lettering). So the notes use letters of our own: single
pen strokes drawn by us, kept as short path strings (no font file, no licence).

- Drawn now: A to Z, a to z, 0 to 9 and common marks. English and Indonesian are covered.
- Still to draw, same method: accents for German, Spanish, Estonian, French, Italian and Turkish; Cyrillic; Greek.
- Arabic, Pashto, Chinese (and Hebrew, which people type): the phone's own letters in the same ink and size. A note is never
  mixed: if one letter is missing, the whole note uses the phone's letters.

## For the building
- Shared bitmaps, each made once: ground tile, wood tile, paper grain, tape pieces, clip, pin, card shadow (two sides),
  note body (four colours), film base with holes. A card then costs a few bitmap draws and its own picture; no blur, no
  filter and no layer per frame.
- Tape piece, note colour and clip belong to the card (from its id), so they do not change when it moves; if a neighbour
  has the same tape, the next piece is taken. In the page they are set by hand.
- Dragging: the card lifts to 1.05, the long shadow grows, the tape stays behind and fades; it settles in about 200 ms.
  With reduced motion: no scaling or settling, only the larger shadow while held.
- Right to left: layout, number, tag and film are mirrored; the light stays upper left.
- The house cards look is untouched.
- Not in the page: search, a filtered board, a missing file's card, three-digit numbers, a tablet.
