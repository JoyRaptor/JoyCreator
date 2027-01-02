# How Joy Portal looks, on the phone and on the computer

One app, two sizes. A person who knows one side should recognise the other without learning it.

## The rules

0. **Never plain black** (the owner, his design philosophy). The graffiti is the signature that ties the rooms together, it advertises our mascot and what the app can do, and it says that a dark place is on purpose: plain black looks like a fault, a page that does not load, or being off the page. So it also stands on waiting, empty and error pages and around pictures. Under single keys a dark backing is his to set, clear to solid black.

1. **Quiet first.** Every element costs attention. Before adding one, ask what it replaces. Empty space is a part of the design.
2. **Say it once.** If the title names the computer, nothing else on the screen names it again.
3. **Devices are pictures, never list rows.** Each shows its own wallpaper and its own colour. The one in use is large and in
   the middle, those that are here stand next to it, asleep and away ones are small and dim at the edges. Nobody disappears.
4. **A line means a link.** Whole: straight to it. Dashed: through a relay. No line: not here. What moves shows as white on
   that same line, from where to where, with how far it has come. No line is decoration.
   **The strip:** the same small row of all devices is on every page that is about them (Omniclip, Files, Just now, the
   drawers). The lit one is who the page is about, a tap changes it, holding one opens what can be done with it, and a file on
   its way travels between them. Do not write a device's name where its picture can stand.
5. **Colour means a device.** Its name, its line, its clips and its small dots wear its colour. The app's own colours (pink,
   violet, blue) are for the open tab and the one main action. **A file: its shape says what it is, its colour which device it is
   from** (the owner, 2026-12-28). The shapes are in `ui/colour.js`, for every page; the line it travels has the sender's colour too. Amber is only for "look at this": a low battery, a warning.
6. **A frame is for what you touch without looking.** The trackpad has one, because the finger must know where it ends; so do
   Left, Right and the one main action. A drawer, a picture and a row have none: they lie on a quiet ground.
7. **An icon where everybody knows it, a word where they would guess.** Pin, bin, close, back, add: icon alone, with a spoken
   label. Trackpad, relay, "not mine": icon with a word, or the word. The same icon always means the same thing.
   A thing in a list carries no icons at all. Hold it to choose it, tap more, and the signs come up at the bottom, once.
8. **The things come first, the settings last.** Clips before switches, files before explanations. Settings and rarely used
   deeds sit with Joybot, who opens with what belongs to the page he is called on (the owner, 2026-12-28: no settings icon, on any page).
   Each deed lives in one place: sending with the files, adding as the empty place after the last device. What is seldom done
   (whose device it is, forgetting it, the settings) is Joybot's, who offers it for what is on the screen.
9. **Only what is not visible gets a sentence.** Short, plain, and only when it helps: "Asleep. Files wait for it."
   **A tap on his own computer always means "take me there"** (the owner, 2026-12-30: here it opened the screen, away it opened the
   file chooser). Away, it is looked for, its edge runs round, and its screen opens when it answers. Files are sent from Files.
   The same goes for his other phone or tablet while it is here: a tap on it in the middle opens its screen.
10. **Movement explains.** A device glides to the middle, a file travels its line. Nothing moves just to move, and everything
    stands still when the system asks for less motion.
11. **Nothing empty without a reason** (the owner, 2026-12-27). A tab, page or line that is always there always has something in it.
    What only sometimes has something is there only while it does, then goes. The one thing that may be empty is a place that
    asks to be filled, and it says how: "Add a folder", "Hook up a computer". No page that says that there is nothing.
12. **A question can wait** (the owner, 2026-12-27). Before anything is deleted he may look first, without choosing. It then waits as
    an amber number on the thing itself and an amber dot on its tab, does not ask again by itself, and is gone when answered.
13. **Folders that are the same everywhere** hang on the wires of the devices that keep them, and wear their newest pictures. A
    row says one thing: what needs him, else what happens, else how many files. "Safe" is only said when the engine knows it.
    What needs him is on top of the folder itself, with "Let me look" as large as the answer. One file for phone and PC: `ui/folders.js`.
    **Earlier** is what happened there: a row a sitting ("12 deleted, 38 changed, 5 new. From Laptop at 14:53"), with its newest pictures. A row
    opens its files with **Before** and **After**: the whole sheet flips, and Before is exactly what "Put it all back" brings. One kind can be
    ticked ("Put the 12 deleted back"); a file opens large, a note shows its changed lines. Nothing newer is ever overwritten and it says so.
    No room is a normal event: said on the device it is about, in calm words, without a button and without a yellow number.

14. **A thing with buttons is drawn, and its buttons answer** (the pen, `ui/penpage.js`, 2026-12-30). A line goes from each real button to what it does;
    a tap on either changes it, and pressing the button itself chooses it here. Only what this one was seen to have is there. The way in is
    with Joybot, and only once a pen was used.

## Both sides share

| Thing | How |
|---|---|
| Ground | Near black, the drawn wall very faint behind it |
| Type | Archivo, wide; big black capitals for the title only |
| Power | Left of the name: a plug, or a battery as full as it is; amber with its number at 20 or less; nothing when away. In a tight row on the PC it stands on the line below the name; a charge is never cut |
| Asleep, away | A moon and dimmed; dimmer still with a dashed edge |
| Clips, as a list | A thin faint wire from each small device down the left, a dot where it has the clip; the time at the right |
| Clips, as squares | Columns of one width, each clip as tall as what is in it, at most ten lines; fewer clips than columns share the whole width, one alone goes all the way across; a picture is only the picture, never wider than 16:9 |
| A colour in a copy | A small round drop of that colour before its code |
| Rows or squares | One gray icon in the corner |
| Touch | At least 44 high on the phone |

## Every screen must hold up with

Nothing paired. All away. One device. Five. Seven on a small phone. A very long name. A very long clip and a picture clip.
A file on its way. The phone on its side.

## Where the phone had drifted, worst first

| Screen | What had happened | State |
|---|---|---|
| Computers | A list with tiny pictures; every row framed twice; a wide Add button | Done: the lineup |
| Bottom strip | Named the computer a third time | Done: Type and Screen only |
| Omniclip | Settings and an explanation before the first clip; four words under each clip | Done: clips first, icons, settings behind one sign |
| Files, Just now | A frame around every row; two buttons for one folder | Done: the row is the button, one sign gets it |
| Nothing paired | Words and buttons, no picture of what will happen | Done: two devices and the line to come |
| Joybot's menu | A stack of outlined buttons in another style | Done, its look only |
| Trackpad | The computer's picture is cropped to a square | Done |
| Controls | Five framed buttons inside a frame | Done: signs with words |

## The live screen's bar (drawn by Android, for the builder)

The picture is the whole screen; the bar lies over it and is not there most of the time.

- **One line, 48 high, along the top edge:** no box and no frames, only a ground that fades from 80% black at the edge to
  nothing. Under a camera cut-out it starts below it.
- **Left:** `back`, then the computer's name in Archivo, one line, cut with "…", in its own colour. No "Live": the moving
  picture says so. Only what is wrong gets a word after the name ("Slow link", "Paused"), in the dim colour.
- **Right, as signs without words, 48 by 48:** `keys` (Type), `frame` (Full screen), `more`. Each keeps its spoken label.
- **More** opens a plain list below its sign, right-aligned, like Joybot's: near-black ground, corners of 24, rows of 50, a
  thin line between. Actions first (Rotate, See the whole screen, which screen), then the switches (Mini map, Black out its monitor, Lock it when I leave; was Hide their screen, Lock it when
  done) with On and Off at the right. It closes on a choice, on a tap outside, and on Back.
- **It hides by itself** 3 seconds after the last touch of the bar, and at once when the screen is touched to work on it. It
  stays while the list is open, while something is wrong, and always when a screen reader is on.
- **It comes back** with a tap on the black around the picture, and another tap there hides it. Only a short tap that starts and
  ends on the black, at least 16 away from the picture: a near miss at its edge does nothing, and none of it reaches the
  computer. Where the picture fills the screen, a pull down that starts just below the status bar brings it (one from the very
  edge is Android's). Back leaves at once (the lead, 2026-12-26: into a computer and out again is one movement).
- The first two times it hides, one dim line says how to get it back: "Tap the black for the bar", or "Pull down from the top for
  the bar" where there is no black. There is no floating Menu button.
- Fades take 160 ms, or none when the system asks for less motion. The bar never moves or shrinks the picture.
- The bar stays along the top, upright too (owner, 2026-12-30: moved down it "floats" between the picture and the omnibar).
- Volume lies across, through the ear: the end of the light is exactly under the finger and shows how loud it is before it moves, then follows one to one. Right is louder, left quieter; a slide begun upward or downward counts too. The number stands inside the line, at the end the finger is farther from, so neither hand hides it. The bar's other signs fade away meanwhile: a slim tube, no slab. What is seen is what is held: until it has faded, the ear at the end of the light can be taken again. A tap on the ear stays on and off; holding it only shows how loud it is. Slid to silent is off, and the ear is crossed out wherever nothing is heard.

## Handing over the keys

"Is NAME yours?" after pairing, and again whenever "my own device" is switched on. One question, nothing else on the page. The key is
slid across by hand; what it opens lights up on its way, and let go early it goes home. Files are lit from the start: a device that is
not his may send those too. Only what this device really gives is named: a PC its screen, keyboard, sound and copies, a phone its copies
and messages. The amber lines about a caller are never folded away. "Not mine", Back and Esc give nothing. The words and the drawing are
one block, the same in `ui/home.js` and `windows/ui/app.js` (a test compares them).

## Mini map (live screen)

Judged from the code of a0eade158b, not yet from a real picture. The rounded corners, the computer's color and the glow are right and stay.
It is the picture from the chooser, small; what differs is that it can be held.

| Part | As it should be | Now |
|---|---|---|
| Size and place | 132 dp wide, corner 9 dp, 12 dp from the right, 12 dp above the typing strip or keyboard, never under them | 132 dp, 9 dp |
| Edge | 1.8 dp, the computer's color at 95 %, as in the chooser | 2 dp, 100 % |
| Glow | three lines of 20, 12 and 6 dp at 5, 8 and 12 %, outside only; under it a soft shadow, black 45 %, 14 dp, 4 dp down, so that it stands off a bright wallpaper | 18, 12, 6 dp at 8 % |
| Frame of what is in sight | white, 2 dp, corner 4 dp, with a 1 dp line of #05030F at 60 % just outside it, or it is lost on a white page; never smaller than 16 x 12 dp, however far he is zoomed in | 1.5 dp, no dark line, no least size |
| The rest | #05030F at 45 %: he looks at the map to find what he does *not* see, so it must stay readable | 60 % |
| Coming | from 5 % zoom on: 0 to 100 % and 92 to 100 % in size, out of its lower right corner, 160 ms, slowing down | at once |
| Going | 400 ms after the whole picture is back, then 120 ms; so it does not blink while he pinches | at once |
| Resting | 3 s after the last move it steps back to 60 %; any move brings it back in 80 ms | always full |
| Finger on it | grows to 125 % out of its lower right corner in 120 ms, for the finger covers it; edge 2.4 dp, glow half as strong again, the rest only 25 % dark; back 250 ms after he lets go | nothing |
| Holding the frame | a touch inside the frame carries it from where he took it, with no jump; a touch outside glides there in 160 ms, and can then be dragged | always jumps to the finger |

The touch reaches 8 dp past the edge. Where Android's own "remove animations" is on, all of it changes at once.

**The ear** stays: gray and crossed out, or lit with the pink wave. The PC shows the same ear while it is heard. The note in the drawers is
something else, what is playing, and keeps its own sign.

## Pads, after the first design review (2026-12-26)

- Nothing lies over the graffiti; see "Backing" below.
- With no pad for the program in front, the pads themselves lie there as tiles (56 dp), the first free place is "For NAME", and the
  touchpad fills the rest. The small opener at the top is there only on a pad, with a chevron.
- A program shows its own picture where the computer sent one, else a sign for what it is for in its colors, never two letters. Its name
  is never the file's name; Portal's own window is "Pads" and gets no offer.

## The 3D handle, keys and touchpad (owner, 2026-12-26, evening)

- **Backing: nothing covers the graffiti unless the owner says so** (his words, 2026-12-26: "if I want to cover a part of canvas I will say
  so"). Keys, corners, sliders, dials, the ball, the inside of the handle, drawers, tiles and cards are clear and show their edges only. The
  slider "Backing" with its color starts at clear; what he sets there himself stays. Only what opens on top (menus, sheets, dialogs, the
  wheel of a ring) has a ground. Our old default, black at 60 %, turns to clear when a look is read.
- **A key is found before it is read.** Each has a sign, with its word under it. Keys of one family share a shape and a color: soft and
  pink to blue for making and growing, cut corners and orange for cutting, a hexagon and sea colors for choosing, a pill and green for
  looking. A pad of nine equal boxes with nine words is wrong.
- **The handle learns how far he wants to go** (owner, 2026-12-26): a long drag makes the next one count for more, short ones make it count
  for less and less, with one more decimal, so that he can zero in. Coming back the other way counts as overshot. Within a drag nothing
  changes, and after 15 seconds of rest it is as at first. Moving, scaling and turning learn apart. Moving and scaling also
  ramp up a little toward the end of a drag, at most to double, never a runaway. Not yet tuned by his hand.
- **Corner buttons** fill the corners that a round part leaves (`look.shape: "corner"`). They follow the corner style of the general looks.
- **The handle** wears the buttons' own finish: glass with a lit edge and glow, or solid with "Full color" and "Flat"; Edges and Glow count
  for it too. Its colors are Joy Creator's: Capture #FA3D5D to #FF008C, Studio #35F6BF to #97FE8B, picture layers #4397FD to #55E0F9. What
  is held fills up and moves: an arrow streams along its line, a box stretches along its own, an arc and the ring turn; the rest steps back
  to 14 %. Only transform and opacity move.
- **The handle's outer ring is one of our rings** ("Ring" in the general looks, as on the orbit page): its light runs to the finger and goes
  round with it, and that says that it turns. No arrows on it and no gray band. A new style of ring must beat the ones there are.
- **A pad wears its program's colors** (Blender orange to blue, ZBrush, Photoshop, Krita, YouTube), wallpaper included, unless he gave it others.
  The wallpaper has the gradient on every page; a gray one is a mistake, unless he turned "Wall color" down himself.
- **The wall has two levels** (owner, 2027-01-02): "Graffiti wall" (`wall`) is how bright it is and "Wall color" (`wallc`) how much of the
  gradient it has, full when nothing was set. The live screen's wall reads the same two.
- **No bar across the whole width without a very good reason** (owner, 2027-01-02): "It can either be breathable space or it can be used to
  make something bigger." Held sideways, the touchpad and its buttons have the right side from top to foot; the tabs, the drawer and under
  it Type and Screen the left. Nothing of the phone is stretched sideways.
- **A tablet is no large phone** (owner, 2027-01-02): it has room for a keyboard with the program's own keys, a good touchpad and the
  drawers at once, each in the size a hand needs. Scaling the phone up is a mistake.
- **A ring is a control with a free middle.** A number in it is a part of its own, laid there ("Number" in Add), and so may a key be.
- **A ball has no poles** (a geosphere with twelve lit points), for it shows rolling and not a direction. Directions are the handle's.
- **Handing over the keys** says one thing: "If somebody asked you to do this, it isn't yours."
## A lost link (owner, 2026-12-26)

- After 1.5 seconds, never before, the page dims (to about a third, `#030208a6`: the graffiti stays to be seen; owner, 2026-12-26) and a
  Joybot of 38 % of the width wrestles with the plug between this device and the lost one, with a new
  line every few seconds; when it is back he bounces and goes. Phone (`ui/gag.js`) and PC say the same words. Nothing on the page jumps to
  another computer for a blink. A tap goes on without the lost one. In the PC's main window, where he stands on
  top of words, the strip behind him is a little darker (`#030208cc`).
- **A file on its way** flies over the row in an arc, on the phone as on the PC: from the device it is on to the one it goes to, which is
  why this phone stands in the row for as long. Color for what has gone, gray for what is left, slow pulses only while bytes really come,
  two bars in its head while it waits, a number for several at once.

## Crossing to another PC (PC, 2026-12-26)

- The notice shows both computers as they stand on the desk and the arrow flying across a light to the one that has the mouse; the edge
  that was crossed lights up at the same moment, half a second in all. Home again, it flies back. The other computer wears its own color.
## Sound and Omniplay (PC, 2026-12-26)

- What plays now: its title in the color of the device, and a line that moves on by itself.
- **Omniplay** is the history from all of his devices, in the rows or squares of Omniclip and with the same one button. The line along the
  bottom is how far he got, in the color of the device it was on. A press carries on. One that cannot go on is no button. It shows only
  when the engine has a list; the page never invents one.

## A lost link, faster (2026-12-26)

- The engine says how long a device has been silent (`quiet_ms`); that comes off the 1.5 seconds, so in use Joybot is there at once.
- In use is the computer he has in front on the phone. It rests with the app away, under another page, and two minutes after the last touch.
- A removed device says by name who went with it, on every device, and the words stay until he presses OK.

## What Joybot can set (2026-12-29)

The owner, 2026-12-27, about a list with "Talk to Joybot" at its end: "that is not integration! That's slapping a menu with the front door."
So a tap on him opens his chat, and what this page can set is his first answer in it. (The design of his chat is `portal/JOYBOT.md` on the branch
`claude/joybot-portal-design`; the part about the list under his button is over.)

- **One card, the same in all rooms** (`RoomCard` in Joy Creator). On top his sentence, which says what is true here; then only what belongs to this page;
  last a quiet row, "All settings", which turns this same card into everything, folded.
- A page with nothing of its own gets everything at once: "What would you like to change?", and no such row.
- **A change happens in its place.** No new line for a switch: it shows by itself. He speaks only when something did not work.
- A card always says what is true now, also when it stands further up. Called again, he moves his card down and does not repeat it.
- What cannot be taken back asks in the card, by name, with "Keep it" beside it.
- Something that is a page (handing over the keys, Look and design, a picture, a permission of Android's) closes the chat first. If that goes wrong, the page says it.
- **He comes down from his button, as in Studio** (the owner, 2026-12-29: "tapping on it brings it down ... It would blur what's behind it. It wouldn't take
  up the whole window, it would just take up a chat width"). 400 px at the right, full height, the X where his button was. Ground `#09090c` at 55 %
  over a blur of 14, no frame. The page beside it stays as it is, in sight and in reach; his card follows when another page or device is chosen.
- **His arrival is the original one**, moved from his first page (`tasks/design/UI-Joybot-chat-arrival-options.html`) with the owner's picks and what
  the app added since: the curtain, one of the owner's seven flight paths and never the same twice running, rocket, plop or skim, two bounces, up to his
  hover on the lit seat. While he is out his button is empty; closed, he swoops home into it, and a press anywhere skips that. The chat can be used from the
  first moment: nothing waits for him. He always moves, also when the system asks for less motion (the owner's ruling for Joy Creator).
- On his seat he shows what is going on: thinks while he works, takes notes while you type, talks when he answers. The pictures are `windows/ui/joybot.webp`
  (six acts of his real sheet, 170 px a cell, asked for as `/joybot.webp`); without that file he keeps his home pose and still hovers.
- **The phone's AI** (1.19): for a computer that is your own, the phone's card has one more switch, "Joybot on Studio PC may use this phone's AI",
  with "Your key stays on this phone. What you ask there goes through it to OpenRouter." It is off until turned on there.
- The cards are not kept, not sent to the other device, and no AI gets them. Words that a file, copy or screen holds can never touch them.

| Page | He says | In the card, in this order |
|---|---|---|
| Phone: the room | "Laptop is connected." (the one in the middle; or asleep, or not reachable right now) | Laptop is my own device; Forget Laptop; Stay connected |
| Phone: a device held | the same | See screen, Type, Send files (what it can now); its own device; Forget |
| Phone: Omniclip | "Copies marked secret are never read. The rest goes where you say." | What I copy goes to my devices (three ways, open); what is still missing, with its one button; Pinned clips (folded: four limits) |
| Phone: Files | "Files can come in while Joy Portal is closed, if I stay connected." | Stay connected |
| Phone: everything | "Here is everything." | Stay connected; What I copy; Pinned clips; every device, the middle one first, folded; Look and design; Messages on your computer; Choose this phone's picture; Use the phone's own wallpaper |
| PC: Files | "These are the folders your own devices may look into." | the folders, Stop sharing, Share another folder |
| PC: Omniclip | "Pins stay when older copies go. This is how much I keep." | the four limits |
| PC: a device | "Studio PC is one of your own." or "Is Studio PC yours?" | My own device; Forget Studio PC |
| PC: everything | "Here is everything." | Color and wall; How it opens; Cross to another PC; Pinned clips; This PC; Your devices; Folders |

**The PC** draws the cards itself (`Joy.offer` in `windows/ui/app.js`). Its tab and page "Settings" and the gear in the chat are gone. Without the engine's
`joybot` the chat opens too, with only these cards and no line to write on. The engine answers `joybot {page}` with `{lines, ideas, busy, model}` as before
and says nothing about settings.

**The phone.** The words live in one place, `options()` in `ui/home.js`; the app draws the lines with the chat's own parts and knows none of them by name.
- Page to app: `joybot {page, from, say, rows, all: {say, rows} or null}`, answered `{open: true}`. Later `joybot_rows {say, rows, all, wrong?}`: the same
  again, for the cards that stand there. `wrong` is a sentence in amber over the rows, until the next one.
- App to page: event `joybot_set {id, value}` for a touch, `joybot_closed {}` when the chat has gone. For `go` and `fix`: closed first, then set.
- The same setting has the same name everywhere: "My own device", on the phone and the PC. On a tablet the words say tablet.
- A row is `{id, kind, words, note?}` and, by its `kind`:

| `kind` | More | Looks like | `value` sent |
|---|---|---|---|
| `switch` | `on` | words, a switch; `note` small under it | `true` or `false` |
| `choice` | `now`, `all: [[value, words]]`, `open` | words and what it is now; a tap shows the choices as buttons under it, and choosing folds it. `open`: they stand there at once | the value |
| `group` | `now`, `rows` | words and what it is now; a tap unfolds its rows. One open at a time, starting at its own name | none, it stays in the app |
| `go` | | words with an arrow. The chat closes first | none |
| `do` | | words, done in its place | none |
| `ask` | `sure`, `yes`, `no`; may have `other`, `asks` and `ticks: [[id, name]]` | words, quiet; a tap shows the question and both buttons in its place | `"yes"`; `no` sends nothing; `other` sends `"other"`; with `ticks` also `keep: [ids still ticked]` |
| `fix` | `yes` | a sentence, and one button if `yes` has words. It leads to a page of Android's, so the chat closes first | none |

A kind the app does not know is left out. The switch waits for `joybot_rows` before it says something else than what was touched: after 3 seconds
without one it goes back.

## The far screen's window (2026-12-29)

- The graffiti stands clear all around the picture, behind the title and the buttons too, in the color and strength chosen in the main window. A lost
  picture is dimmed itself; nothing is laid over the wall.
- A phone has a thin ring in its own color, as in the strip, and 8 px of air.
- Back, Home and Recent are quiet whenever a tap could do nothing: no picture yet, link lost, or "Only look" on the phone. What to do about it stands
  directly under them, and a click on the picture says it too.
- The page needs the event `hands {to, on}` from the engine: once when a picture starts, and at each change while it runs. Until it comes, the page claims
  nothing: the buttons work and the hint says "If clicks do nothing".

## Which devices know each other, and the map of folders

- **Two pictures, one choice** (`know.js`, phone and PC): his real devices in their own colors, once with a line between any two, once with lines only from this one. The chosen one glows. With fewer than four devices dotted ones fill the picture. On the phone it is its own page, reached from Joybot's "All settings"; on the PC it stands first under "Your devices". Without the engine's `introduce` neither is there.
- **A friend's device**: one line in a device's long-press settings, one sentence that says what it loses, one more press. Back is one press. Offered only where the answer of `introduce` says `demote: true`, so that the sentence is never untrue.
- **What another device did is said, never asked**: one short note at the top left (`PortalKnow.note`), its own light in the device's color, gone after twelve seconds. Several of one kind join into one line. It never covers Joybot.
- **The map of folders** (`map.js`): folders left, devices right, a line where a folder is. A line is as full as the folder is there, runs while something moves, ends in an open ring where it waits for room, and has an arrow for a safe copy. A tap on one side and then on the other joins or takes off. The last line of a folder stays. It opens from "What is where" under the folder list, on phone and PC, once the engine answers `folder_map`.
- **A folder lands by itself**: the same short note, "Joy Creator is now here too", with "Move it" and "Not on this one"; several at once are one note without buttons. The page that asks is left for an offer that says `why` it could not land.

## Where he changes the keys of Type and Screen

- **Look and design has a page "Type and Screen"** (`SC.keys`, 2026-12-31). It shows what the phone's typing and live screens draw natively: the touchpad, the row of keys, Enter with the sign over it. They wear the room's look, so nothing is set twice; what is changed here is only for these two screens.
- **A tap on a part, then "Just this one"**: the touchpad, all keys of the row together, or Enter. Shape, finish, roundness and colors can differ. The light under the finger is one for the whole screen.
- `lookOut` sends it as `parts: {pad, row, enter}`; `PortalLook.part(name)` hands it to `PortalSkin.Pad` and to each `Cap`. A new part needs its name in both, `one-look.test.js` watches that.
- **One sign, one meaning.** The computer with its keyboard says that typing goes straight to the computer, and stands only over Enter. The way back from the writing box to the keys is three small keys.
