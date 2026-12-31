# A pad for any program: what its page needs

How the pad page works, from a playable page with pretend data. It is not in `portal/ui` yet: that waits for the commands and for
the owner's opinion of the page. The format on the wire is the one in `CONTRACT.md` ("Pads"). Names below that are not there yet
are proposals; the engine's names win, and the page will follow them.

## The parts

Every part has `x y w h` (0 to 1) and `label`. The label is saved only when he named the part himself; otherwise the page makes it
from the steps ("Ctrl Z" is Undo). A list of steps is always the engine's own `[{"keys":"ctrl+j"}, ...]`.

| Part | In the playable page | Proposed for the engine |
|---|---|---|
| Button | `t:'btn'`, `s` | `kind:"key"`, `steps`: what a tap does |
| | `hold` | `onHold`: steps for a long press |
| | `dbl` | `onDouble`: steps for a double tap |
| | `rep` | `repeat`: 2 to 20, that many times a second while it is held |
| | `latch: 1` | `stays: true`: its keys stay down until the next tap |
| | `s2`, `l2` | `shifted: {steps, label}`: what it is while Shift is held |
| Slider, dial | `t:'bar'`, `'hbar'`, `'dial'`, `up`, `down` | `kind:"slider"`, `look:"tall"`, `"wide"` or `"dial"`, `up` and `down`: steps, sent once for each 4% of the way |
| Stick, keys | `t:'stick'`, `up down left right` | `kind:"stick"`, `up down left right`: steps |
| Stick, mouse | `mouse: 1` | `kind:"stick"`, `mouse:true` |
| Ring | `t:'ring'`, `items` | `kind:"ring"`, `items`: at most six `{steps, label}`, from the top, clockwise; a place may be empty. A quick tap on a picture is that tool; held, the wheel opens and the finger slides to it |
| Shift | `t:'shift'` | `kind:"shift"`, no steps of its own |
| Turning a model | `t:'ball'` | `kind:"turn"`, `button:"right"` or `"middle"` (ZBrush right, Blender middle) |
| Joybot is not sure | `guess: 1` | `guess:true`; the page hides its mark once `tried` is true or the steps are taught anew |

`onHold`, `repeat` and `stays` exclude each other; `repeat` and `stays` also exclude `onDouble`. The page never writes more than
four steps for one thing; the engine's 16 may stay. Sliders for sound need media steps for louder and quieter.

## How they behave

- **Tap** goes out when the finger lands, unless the button also has a long press or a double tap. Then it goes out on letting go:
  the long press after 380 ms, the double tap within 260 ms.
- **Repeat** sends once at once, then after 420 ms at its speed.
- **Shift** is on only while the finger holds it. A short tap keeps it for the next button only, for 4 seconds at most. There is no
  layer to get lost in. A button without a second meaning keeps its first one.
- **Ring:** it opens under the thumb, sliding to a place and letting go does it, letting go in the middle does nothing.
- **Mouse stick:** slow up to 62% of the way, fast beyond it.
- **Every key is let go** when the phone goes away, the program in front changes or the link breaks. The page lets go too, but it may
  be the page that is gone.

## Listening for one press

Teaching a button means pressing its keys once on the computer. It is the only part of the pads that listens to the keyboard.

- It starts only by his tap on "Press the keys", never by choosing a button or a place in the ring.
- It ends with the first press (keys held together count as one), after 15 seconds, when the phone cancels, or when the link breaks.
  The page cancels as soon as he touches anything else on it.
- The computer shows that it listens. Nothing before or after that press is taken, and mouse clicks never are.
- Only Portal's own window listens: it comes forward with "Press the keys for ..." and a Cancel, and afterwards the program that was in
  front comes back to the front. Chords Windows keeps for itself come from a list.
- Mostly it is not needed: the page has a whole keyboard of its own, and one tap on it is enough.
- There is no command for it yet. The page needs: start, cancel, and the answer (`{"keys":"ctrl+j"}`, or that nothing came).

## Controls: the home and the pad that runs

`portal/ui/controls.js` draws them, in the drawer above the page's own touchpad or over the whole screen. There is no touchpad page any
more: the touchpad below is always the real one, and a touchpad in a pad is a part like any other, with the same speed.

- **The home** is a honeycomb: Add (dotted), AutoX, then his pads, each with its program's icon and a gradient of its own. Two rows in the
  drawer, going on to the right; more only when he pulls the drawer much taller. On the whole screen the full names stand below.
- **A tap** runs a pad and it stays until he leaves it, whatever comes in front on the computer. **AutoX** runs the first pad in his order
  that fits the program in front and changes with it, never while a finger is down anywhere on the page.
- **Hold:** Rename, Customize, Delete (with Undo). **Hold and move:** the pad takes the nearest place and the others make room.
- **One level up, exactly one:** a question or the three things of a held pad, then the pad that runs, then the whole screen, then the
  room. The phone's Back does that, and so does the name of a pad.
- The sign with two arrows, lower right, makes it the whole screen and small again; so does pulling the grip further than the drawer goes.
- The order, the gradients and the drawer's height for a pad are kept on the phone (`portalPadOrder`, `portalPadHues`, `portalPadTall`).
- A part without steps shows only while the pad is being changed.

**The program on the computer.** The page hears the open windows the way the key bar does (`bar_watch` with `by: "pads"`, KEYBAR.md), only
while Controls is on the screen. An older computer does not tell them: then its list of open programs says what is open, and nothing can be
brought forward or opened from here.

- The icon beside the name is lit when the program is in front and dim when it is behind; a tap on it brings it forward, the window he used
  last. Of a website only a window's title tells, so where none is known the icon claims nothing.
- A tap on a pad whose program can do nothing behind another brings it forward at once. Players (`PLAYERS` in `padbook.js`) and pads with
  only the keyboard's sound keys stay behind; a second quick tap brings them forward.
- Not open: the pad says so and offers Open. The computer starts only what was pinned there, so the page pins a pad's program when it sees
  it open; one it never saw must be opened once by hand.
- AutoX brings nothing forward.
- "Comes up with", while a pad is changed, is its list of programs: at most eight, and the first is the one Open starts.

## In the real app (2026-12-26)

`portal/ui/padbook.js` holds the ready pads and turns a pad of the page into the engine's form and back; `padroom.js` is the screen and the
one editor, drawn with the theme editor's own parts.

- A ready pad is written nowhere until he presses something on it. Its keys were not checked in the programs: each part stays marked until it
  ran once. More than three such parts are said in one sentence, not with a mark on each.
- What must be allowed is asked at the first press, with the engine's own words for the steps.
- Every leaving sends `letgo`: another program, another pad, the editor, another screen, the app going away.
- In the drawer and held sideways a pad opens like a book: what is above lies under the left thumb, what is below under the right one (`sideways` in `padbook.js`,
  cut where no part lies across). Nothing of that is saved.
- A stick holds its keys with `input` as long as it leans; one that must be allowed first runs through the engine.
- A slider or dial says no value, because the program's own is not known. It goes back to its middle when let go.
- A color or style on a slider: `look` is `{color, style, shape}` with `tall`, `wide` or `dial` as the shape.
- More times, the next tap and "If" stand under "More" of a button, each shown only once it is used. The page counts: a second tap, another
  pad or leaving ends a run. Conditions are the open tab and the program in front; `switch` is what a switch already does, `mode` waits
  for an add-on. A list in `shifted` is carried through unchanged.

The keys can also be pressed on the computer (`key_listen`): the phone says it is waiting, the PC window shows what it hears. While the 3D
handle scrubs, `iflost` is on: a computer that loses the phone in the middle gives the change up with Escape.

## Controllers, on the PC

The tab "Controls" of the PC window shows the controllers plugged in and the pads for the phone. It opens the phone's own editor:
`portal/windows/ui/hub.html` loads the files of `portal/ui` as they are, and `hub.js` adds two things only a PC has, a controller whose
presses put its parts on the canvas and a real keyboard to teach with. `hubbridge.js` sends its commands through the window (`app.js`).

- A set is a pad for the program `joyportal.controller` (none is called that, so it follows nothing) and the engine's `controller_map`. The
  phone leaves such pads out of its list. What must be allowed is asked once, for all buttons together, when the set is saved.
- One at a time: the button comes to its place and opens; the next press waits until it is closed. All at once: they fall in anywhere.
- A press never chooses anything, it only adds a part or lights the one that is there. Keys are pressed on the keyboard or picked.
- A trigger is a leaf, a shoulder a pill, the four a squircle. They are names of places: `a` is the lowest one, whatever is printed on it.
- The tab is only there when `controllers` answers and `/pad/art/bot.png` is served.

Served by the window's program (`page.rs`): `/pad/hub.html`, `/pad/hub.js`, `/pad/hubbridge.js`, `/pad/hub.css` from `portal/windows/ui`;
every other `/pad/<name>` from `portal/ui` (`mixer.css home.css padroom.css colour.js icons.js kit.js screens.js screens2.js app.js padbook.js
padplugs.js padhandle.js padroom.js` and `art/`).

Wanted from the engine: `apps` without `to` for this very PC, so that a pad can be started here for a program that is open; nothing run for
a controller while Portal's own window is in front, or a button that is being taught also presses its old keys; sticks (`mouse`, or four
directions held while it leans); hold and double tap.

## Joybot on both pages: what the pages wait for

The pages are ready and stay as they were until these exist. None of them is in CONTRACT.md yet; the names are a proposal.

**Phone.** His button (upper right) asks the app `joybot {from:[left, top, width, height]}`, the place of the button in page pixels. The app
opens Joy Creator's own chat (`RoomChat.open`) out of that place and answers `{open:true}`. Refused, or anything else: the list of settings
opens, as today. The chat's own settings button should send the page the event `joybot_settings`, which opens that list. The three new
cards on the phone (a file on its way, the steps of a control, a starting pad) belong in the chat itself, from its own parts.

**PC.** The window has a copy of that chat. It draws what it is told and decides nothing.

| Command or event | What |
|---|---|
| `joybot {}` | `{lines, ideas, busy, model}`; refused: his button opens the settings |
| `joybot_say {text}`, `joybot_stop {}` | what the person wrote; stop |
| `joybot_do {id}` | an idea or a card's button was pressed |
| event `joybot` | any of `line` (new, or in the place of the one with its `id`), `ideas`, `busy` (what he is doing, empty when done), `model` |

A line is `{id, who:"me"/"bot"/"tool", text}` or `{id, card:{title, details?, job?, steps?, parts?, buttons:[{id, label, hint, best?}]}, old?}`:
`job` draws the line between the two devices, `steps` are words, `parts` a small picture of a pad. `old` switches its buttons off.

**"Watch me."** Event `keys_watch {on, left, to?}` on both devices, `left` in seconds: a red sign "Joybot is watching your keys" with the
time and Stop, over every page. Stop is `keys_watch_stop {to?}`. The signs do not end by themselves when the time is over: only the event
takes them away, so that a sign never goes while the keys are still watched. The PC's sign is inside its window: **while that window is
closed or behind another, a sign on top of everything is still needed** before the switch is turned on.

## The 3D handle: one element for every program

`kind:"handle"`, no steps. It is the handle itself and never puts a program into a mode: arrows move, boxes scale, quarter rings turn on
X, Y and Z, the outer ring turns about the screen. It knows nothing of any program. Each program has a plug, a small file that carries out
what the handle says. The two are kept apart below; neither borrows a field from the other.

### The element's own fields

On the pad: `kind`, place and size, `look`, `tab`, like any part. Nothing about a program, no keys.

What it says, and all it says: `{"handle":"move"|"scale"|"turn", "axis":"x"|"y"|"z"|"view", "by":number, "phase":"start"|"go"|"keep"|"undo"}`.

- `by` is always the whole change since `start`, never a step, so a lost message does no harm: units for move, a factor for scale, degrees
  for turn. `view` goes with turn only.
- `keep` on letting go. `undo` when he lets go on the cross, the link breaks, or the phone goes away: the thing goes back as it was. While
  the finger is on the cross but still down, `by` is 0 (1 for scale).
- `snap` stays on the phone and rounds `by`: 0.25 units, 0.1, 15 degrees.
- The finger may leave the element. The touched part lights up, the others step back, the amount is shown.

What it is told: which way is up in the program, and which parts the plug has: `{"up":"z", "move":"xyz", "scale":"xyz", "turn":"xyzv"}`
(`v` is the screen). It names and colors its axes for that itself, so with Z up the arrow that points away is Y, and `axis` is always the
program's own letter. A part that is missing is not drawn. A program without a plug is offered it on the phone, to be taught.

### The plug's fields (proposal: a file for each program, filled in without code)

| Field | Meaning |
|---|---|
| `program`, `up` (`y` or `z`) | which program, and which way is up there; `up` is passed on to the handle |
| `move`, `scale`, `turn`, each with `x y z` (`turn` also `v`) | one entry for each part the program can do; the list the handle is told is read from these |
| in an entry: `way` (`pointer`, `value` or `addon`) | how the scrub is carried: keys and pointer movement, typing a value, or an add-on that sets values |
| in an entry: `start`, `keep`, `undo` | steps, as on a pad |
| in an entry: `per`, `flip` | how much pointer movement, or how large a value, one unit of `by` is; and whether it runs the other way |
| `snap` | steps to put the program's own snapping on or off, if it needs that |

A plug from elsewhere is data: what it types or presses asks first, by the same rules as a pad.

In the real app: `padhandle.js` is the handle, `padplugs.js` holds the plugs and the one function that reads them. The first plug is
Blender's, with `way: "value"`: it presses G, S or R and the axis, types the amount again as it changes (each amount as one message, the next
after its answer, only the digits that differ), then Enter or Esc. All of it goes through `input`; it asks once for each computer. **Not tried in Blender yet.** To
check there: that the mouse must rest over the 3D view, that the minus key turns the sign over, and which way a turn about the screen goes
(`flip`). ZBrush has no plug yet, so its Model tab has Move, Scale and Rotate buttons. The playable page still shows a stand-in cube there.

**Teaching it a program** (2026-12-26): the handle can be added to any program's pad on the phone. Its sheet asks "How do you move along X
in …?"; the keys come from the keyboard sheet or are pressed on the computer; "G, X" for X fills in Y and Z as a guess. Then whether the
amount is typed or the mouse moved, and "Try it": a small change on the computer that waits there for "Yes", "The other way", "Nothing
happened" (and "Too little", "Too far" with the mouse), and is then given up again. What he taught comes before a plug that came with
Portal and has `taught: 1`. It is kept in the phone's page (`portalTaught`), so **the other devices do not have it yet**: that needs a
place in the engine, a file for each program beside the pads. Programs where the pointer must drag a handle of their own cannot be taught.

## The editor, as the owner described it (2026-12-26)

In the playable page now:

- A small pencil beside the program's icon makes the pad live. Then there are only undo, add and a tick.
- Add, Button, a key: done. An empty button opens the keyboard by itself.
- Each part has one panel with two words, **Does** and **Looks**. Chosen over a hand and an eye on every part, which would put two more
  signs on each of them.
- Looks: color, shape and style, for this part, this pad or all pads. The real page takes them from the theme editor.
- The keyboard shows one group at a time: letters, F keys, arrows, numbers, media, rare (F13 to F24, Menu, Pause and so on). Left and
  right Ctrl, Shift, Alt and Win are always there, apart from each other.
- Tabs for modes. A part is on one tab or on every tab; an empty tab goes away by itself.
- A switch changes what other buttons do, while it is held or until it is tapped again. While it is set up, a line is drawn to each button
  it changes; he taps a button and picks what it becomes. Changing the tab or the program always ends it.

Engine fields for these (proposals):

| Field | Meaning |
|---|---|
| `tabs: ["Sculpt", "Model"]` on the pad, `parts[].tab` | at most 8 names; the part's place in that list, left out when it is on every tab |
| `kind:"shift"`, `stays:true` | a switch that stays on until it is tapped again |
| `parts[].id`, `shifted: [{by, steps, label}]` | for more than one switch on a tab: `by` is the id of the switch. The page has one a tab so far |
| `parts[].look`, `look` on the pad: `{color, shape, style}` | names from the theme editor, unknown ones ignored |
| Key names | `rctrl rshift ralt rwin win`, `f13` to `f24`, `menu pause print capslock numlock scrolllock`, the number pad apart from the digits, media louder, quieter and stop, web back, forward and reload |

In the page since 2026-12-26, apart from the last and the drawn line of "If":

- **Steps and a limit:** a sequence that runs once for each tap, a set number of times, or until he lets go. `steps`, `times` (1 to 50),
  and one `every` (ms) for the time between them, never a list of time slots.
- **First this, then that:** each tap does the next thing and comes round again, shown as small dots on the button.
  `turns: [{steps, label}]`, at most 6, and `turnsBack: true` when the program in front changes.
- **If, then:** only for what is truly known: which program or site is in front, which tab is open, whether a switch is on, and later what a
  program's own add-on tells (its tool or mode). `when: [{is:"switch"|"tab"|"program"|"mode", value, steps, label}]`, at most 4, the first that
  is true wins, and `steps` is what happens otherwise. Drawn as a line from the thing it depends on, like a switch.
- **A tab that follows the program's own mode,** once an add-on can tell it: `tabs: [{name, mode}]`.

## Not drawn yet

A button with `ask` that is not `allowed`: the page should show its steps in words with "Allow" at the first press.

## Directions of the 3D handle, and the touchpad as a part (2026-12-26)

- `PadPlugs.axes(plug, called)` gives, for right, up and toward him, `{send, sign, name, turn}`. `send` and `sign` are the program's own and
  the only thing a key comes from; `name` and `turn` are his and touch the picture and its number only (tested for every set of names).
  His choice is kept for each program in `portalAxes`: `{called: "z"|"near"|"far", view: "fixed"|"world"|"own"}`.
- **What the arrows follow.** Nothing. The view: they turn as far as the view was turned with OUR ball (`orbit.per` degrees for one pointer
  step; 0.4 is Blender's own setting, from memory and not measured), and drift once he turns it with the mouse; "Line up, from the front"
  presses the plug's `line` keys and sets both to the front. The object: the axis letter pressed twice (`own: "twice"`); how the object is
  turned cannot be shown and the page says so. True tracking needs a helper in the program.
- **Touchpad:** kind `stick`, `mouse: true`, look.shape `touch`; full trackpad fingers. **Mouse button:** kind `turn`, look.shape `mouse`,
  `button`. A pad for no program and no site with a touchpad in it is the one shown when nothing else fits; he may change it like any other.
- **Number:** kind `label`, look.shape `number`. It tells how far the ring or slider under it stands (else the nearest), 0 to 100, as this page
  counts it and not as the program does. It takes no touch, so the ring under it still turns.
