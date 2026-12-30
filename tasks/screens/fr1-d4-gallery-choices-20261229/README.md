# Detect's photo wall: four ways it could look (FR1-d4)

For the owner to choose from. Nothing here is decided, and nothing new was built for it.
Open `index.html` to see all of them on one page, each at a phone's and a tablet's true size.

The pictures inside the cards are drawn stand-ins (a person, a car, a dog or a cat in a garden), sixteen of them over four
days. They are the same in every direction, so only the layout differs.

## The four

**A. The classic gallery (real, photographed in the app).** What opens today. Cards two side by side, each with a number,
"Detected: person", how long ago, how sure, and the size of the file. Filters are the row of slanted chips; three small
buttons beside them change the order and the size. Long-press a card to select; the title turns into a count.

**B. The wall as built (real, photographed in the app).** Already written and in the app as a trial ("New photo wall" in
Detect's menu). Cards two side by side on a phone and six on a tablet, with a short caption (what, when, how sure) and a
coloured corner for the kind of thing. Days as headings. The same chips for filters; the look (cards, pictures only or
pinboard; one to five side by side; days or months) is in the menu. Long-press to select; every card and every day then
has a circle to tick, and a bar appears with Save, Board, Studio and Trash.

**C. Days in rows (drawn, not built).** Every day is one row of large pictures that slides sideways, like shelves. Few
pictures on screen, but each is big enough to see what happened without opening it. Filters stay as chips at the top.
Long-press to select; "Choose the day" takes a whole row; Save to phone, Share and Delete take the place of the bottom bar.
Best when there are a few moments a day. With fifty a day, sliding sideways gets long.

**D. Tight grid (drawn, not built).** Pictures only, edge to edge, three side by side on a phone and eight on a tablet,
like a phone's own photo app. No captions; only the coloured corner says what kind. Filters move out of sight into one
button that opens a sheet (what, when, how sure, which order). Every picture and every day has a small circle to tick;
save, share and delete sit at the top. Shows the most at once; says the least about each picture.

## What differs, side by side

| | A classic | B wall as built | C days in rows | D tight grid |
|---|---|---|---|---|
| Pictures on a phone screen | 6 | 6 (1 to 5 side by side can be set) | 3 to 4 large | about 12 |
| Words under a picture | many | a few | a few | none |
| Filters | chips, always there | chips, always there | chips, always there | one button, a sheet |
| Selecting | long-press, a box on each card | long-press, circles, or a whole day | long-press, or a whole day | tick circles, or a whole day |
| Save and delete | one round button, bottom left | a bar: Save, Board, Studio, Trash | a bar: Save to phone, Share, Delete | signs at the top |
| On a tablet | two wide cards; the pictures are cut off top and bottom | six side by side | more of each row | eight side by side |
| Exists today | yes, it is what opens | yes, as a trial | no | no |

## Files

- `index.html`: the one page.
- `a_*` and `b_*`: real screenshots from the emulator (`tools/cloud/emulator/scripts/detect_choice.sh`), phone and tablet.
  `b_wall_tablet_selecting.png` and `b_wall_tablet_handle.png` came later, from `detect_save.sh`. The handle is seen
  standing at the right edge, not being pulled: the emulator's finger did not take it.
- `c_*` and `d_*`: drawn by `draw_choices.py` in this folder, phone 1080 x 2160 and tablet 2560 x 1800, the emulator's sizes.
